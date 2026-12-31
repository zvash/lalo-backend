import http from 'k6/http';
import exec from 'k6/execution';
import { sleep } from 'k6';
import { Counter } from 'k6/metrics';
import { target } from './lib/target.js';
import { localTokens, token } from './lib/tokens.js';
import { connect } from './lib/realtime.js';

const profile = __ENV.PROFILE || 'local';
if (!['local','staging'].includes(profile)) throw Error('Invalid profile');
const p = JSON.parse(open('./profiles/'+profile+'.json'));
const start = p.ramp + p.settle;
const duration = start + p.hold + p.drain;
const total = p.rate * p.hold;
const sent = new Counter('comms_sent');
const limited = new Counter('comms_limited');
export const options = {
  maxRedirects:0, setupTimeout:'10m', systemTags:['status','method','scenario','expected_response'],
  scenarios:{
    listeners:{executor:'per-vu-iterations',exec:'listen',vus:p.connections,iterations:1,maxDuration:(duration+15)+'s'},
    senders:{executor:'constant-arrival-rate',exec:'send',rate:p.rate,timeUnit:'1s',duration:p.hold+'s',
      startTime:start+'s',preAllocatedVUs:p.senderVus}
  },
  thresholds:{
    comms_delivery_ms:['p(95)<500'], ws_connecting:["p(95)<1000"], comms_connect_ms:['p(95)<1000'],
    http_req_failed:['rate<'+p.httpFailure], dropped_iterations:['count==0'],
    comms_wrong_recipient:['count==0'], comms_limited:['count==0'], comms_held:['count=='+p.connections],
    comms_sent:['count=='+total], comms_unique_copies:['count>'+total*2*p.devices*p.receipt]
  }
};

function request(data,user,path,body) {
  const params = {headers:{Authorization:'Bearer '+token(data,user),'Content-Type':'application/json'}};
  const url = data.api+'/v1/'+path;
  const r = body ? http.post(url,JSON.stringify(body),params) : http.get(url,params);
  limited.add(r.status===429 ? 1 : 0);
  if (![200,201].includes(r.status)) throw Error('API status '+r.status);
  return r;
}

export function setup() {
  const {api,issuer,local} = target(profile);
  const data = {api,run:crypto.randomUUID()};
  if (local) data.tokens = localTokens(issuer);
  data.workspaceId = local ? request(data,0,'me/workspaces').json().find(x=>x.slug==='acme-design').workspaceId : __ENV.LOAD_ORG;
  const pairs = p.pairs || Array.from({length:p.connections/(2*p.devices)},(_,i)=>[2*i,2*i+1]);
  data.pairs = pairs.map(([a,b])=>{
    const userId = request(data,b,'me').json('userId');
    const dm = request(data,a,'workspaces/'+data.workspaceId+'/conversations/direct',{userId}).json('id');
    return [a,b,dm];
  });
  return data;
}

export function listen(data) {
  const i = exec.scenario.iterationInTest;
  const origin = exec.scenario.startTime;
  sleep(Math.max(0,(origin-Date.now())/1000 + p.ramp*i/p.connections));
  connect(data, Math.floor(i/p.devices), origin+start*1000, origin+duration*1000,total);
}

export function send(data) {
  const i = exec.scenario.iterationInTest;
  // Constant arrival can schedule an iteration exactly on the end boundary.
  if (i >= total) return;
  const [a,,dm] = data.pairs[i%data.pairs.length];
  const r = request(data,a,'workspaces/'+data.workspaceId+'/conversations/'+dm+'/messages',{
    clientMessageId:crypto.randomUUID(),text:['k6',data.run,i,Date.now()].join(' ')
  });
  if (r.status===201) sent.add(1);
}

export function handleSummary(data) {
  const metrics = {comms_expected_copies:{count:total*2*p.devices}};
  for (const [name,metric] of Object.entries(data.metrics)) {
    if (name.startsWith('comms_') || ['http_req_failed','dropped_iterations','ws_connecting'].includes(name))
      metrics[name]=metric.values;
  }
  return {stdout:JSON.stringify(metrics)+'\n'};
}
