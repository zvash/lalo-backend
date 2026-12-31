import exec from 'k6/execution';
import { sleep } from 'k6';
import { Counter, Trend } from 'k6/metrics';
import { target } from './lib/target.js';
import { localTokens } from './lib/tokens.js';
import { connect } from './lib/realtime.js';
import { request, receipt } from './lib/group.js';

const profile = __ENV.PROFILE || 'local';
if (!['local','staging'].includes(profile)) throw Error('Invalid profile');
const p = JSON.parse(open('./profiles/group-'+profile+'.json'));
const sizes = Array(p.repeat || 1).fill(p.groups).flat();
const connections = sizes.reduce((n,size)=>n+size,0)*p.devices;
const start = p.ramp+p.settle;
const duration = start+p.hold+p.drain;
const total = p.rate*p.hold;
const changes = p.hold/p.changeEvery;
const sent = new Counter('comms_sent');
const renamed = new Counter('comms_renames');
const closed = new Counter('comms_closed');
const renameTime = new Trend('comms_rename_http_ms', true);

function expected(count) {
  let copies = 0;
  for (let i=0; i<count; i++) copies += sizes[i%sizes.length]*p.devices;
  return copies;
}

export const options = {
  maxRedirects:0, setupTimeout:'20m', teardownTimeout:'20m',
  systemTags:['status','method','scenario','expected_response'],
  scenarios:{
    listeners:{executor:'per-vu-iterations',exec:'listen',vus:connections,iterations:1,maxDuration:(duration+15)+'s'},
    senders:{executor:'constant-arrival-rate',exec:'send',rate:p.rate,timeUnit:'1s',duration:p.hold+'s',
      startTime:start+'s',preAllocatedVUs:p.senderVus},
    changes:{executor:'constant-arrival-rate',exec:'change',rate:1,timeUnit:p.changeEvery+'s',
      duration:p.hold+'s',startTime:start+'s',preAllocatedVUs:1}
  },
  thresholds:{
    comms_delivery_ms:['p(95)<500'], ws_connecting:['p(95)<1000'], comms_connect_ms:['p(95)<1000'],
    http_req_failed:['rate<'+p.httpFailure], dropped_iterations:['count==0'],
    comms_wrong_recipient:['count==0'], comms_limited:['count==0'], comms_held:['count=='+connections],
    comms_sent:['count=='+total], comms_unique_copies:['count>'+expected(total)*p.receipt],
    comms_rename_http_ms:['p(95)<300'], comms_rename_frame_ms:['p(95)<500'],
    comms_rename_system:['count=='+expected(changes)], comms_rename_updates:['count=='+expected(changes)]
  }
};

export function setup() {
  const {api,issuer,local} = target(profile);
  const data = {api,run:crypto.randomUUID(),groups:[]};
  if (local) data.tokens = localTokens(issuer);
  data.workspaceId = local ? request(data,0,'GET','me/workspaces',null,200).json().find(x=>x.slug==='acme-design').workspaceId : __ENV.LOAD_ORG;
  data.base = 'workspaces/'+data.workspaceId+'/conversations/';
  let offset = 0;
  for (const size of sizes) {
    // Sara is the last local account. Staging assigns consecutive, disjoint slices.
    const users = Array.from({length:size},(_,i)=>offset+i);
    const creator = users.pop();
    const memberIds = users.map(user=>request(data,user,'GET','me',null,200).json('userId'));
    const id = request(data,creator,'POST',data.base+'groups',{name:'Load '+data.run,memberIds},201).json('id');
    data.groups.push({id,offset,size,creator});
    offset += size;
  }
  return data;
}

export function listen(data) {
  const i = exec.scenario.iterationInTest;
  const origin = exec.scenario.startTime;
  const user = Math.floor(i/p.devices);
  const group = data.groups.find(g=>user>=g.offset && user<g.offset+g.size);
  sleep(Math.max(0,(origin-Date.now())/1000+p.ramp*i/connections));
  connect(data,user,origin+start*1000,origin+duration*1000,total,receipt(data,group,total,changes));
}

export function send(data) {
  const i = exec.scenario.iterationInTest;
  if (i>=total) return;
  const g = data.groups[i%data.groups.length];
  const sender = g.offset+Math.floor(i/data.groups.length)%g.size;
  request(data,sender,'POST',data.base+g.id+'/messages',{
    clientMessageId:crypto.randomUUID(),text:['k6',data.run,i,Date.now()].join(' ')
  },201);
  sent.add(1);
}

export function change(data) {
  const i = exec.scenario.iterationInTest;
  if (i>=changes) return;
  const g = data.groups[i%data.groups.length];
  const name = ['k6',data.run,i,Date.now()].join(' ');
  const response = request(data,g.creator,'PATCH',data.base+g.id,{name},200);
  renameTime.add(response.timings.duration);
  renamed.add(1);
}

export function teardown(data) {
  for (const g of data.groups) {
    for (let user=g.offset; user<=g.creator; user++)
      request(data,user,'POST',data.base+g.id+'/leave',null,204);
    closed.add(1);
  }
}

export function handleSummary(data) {
  const metrics = {comms_expected_copies:{count:expected(total)},comms_expected_renames:{count:expected(changes)}};
  for (const [name,metric] of Object.entries(data.metrics)) {
    if (name.startsWith('comms_') || ['http_req_failed','dropped_iterations','ws_connecting'].includes(name))
      metrics[name]=metric.values;
  }
  return {stdout:JSON.stringify(metrics)+'\n'};
}
