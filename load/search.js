import exec from 'k6/execution';
import http from 'k6/http';
import { Counter } from 'k6/metrics';
import { target } from './lib/target.js';
import { largeTokens, token } from './lib/tokens.js';

const profile = __ENV.PROFILE || 'local';
if (!['local', 'staging'].includes(profile)) throw Error('Invalid profile');
const common = new Counter('comms_common');
const p = JSON.parse(open('./profiles/search-' + profile + '.json'));
const words = JSON.parse(open('./search-words.json'));
const limited = new Counter('comms_limited');
const emptyCommon = new Counter('comms_empty_common');

export const options = {
  maxRedirects: 0, setupTimeout: '10m',
  systemTags: ['status', 'method', 'name', 'scenario', 'expected_response'],   // never the URL: q holds text
  scenarios: { search: { executor: 'ramping-arrival-rate', exec: 'search', startRate: 0, timeUnit: '1s',
    preAllocatedVUs: p.vus, maxVUs: p.maxVus,
    stages: [{ target: p.rate, duration: p.ramp + 's' }, { target: p.rate, duration: p.hold + 's' }] } },
  thresholds: {
    'http_req_duration{name:search-messages}': ['p(95)<' + p.p95],
    'http_req_duration{name:search-members}': ['p(95)<' + p.p95],
    http_req_failed: ['rate<' + p.httpFailure], comms_limited: ['count==0'], dropped_iterations: ['count==0']
  }
};

function get(data, user, path, name) {
  const response = http.get(data.api + '/v1/' + path, {
    headers: {Authorization:'Bearer ' + token(data, user)}, tags:{name}
  });
  limited.add(response.status === 429 ? 1 : 0);
  if (response.status !== 200) throw Error('Unexpected API status');
  return response.json();
}

export function setup() {
  const {api, issuer, local} = target(profile);
  const data = {api, users:[]};
  if (local) data.tokens = largeTokens(issuer, p.accounts);
  const workspaceId = local ? get(data, 0, 'me/workspaces', 'setup').find(x => x.slug === 'search-load').workspaceId : __ENV.LOAD_ORG;
  data.base = 'workspaces/' + workspaceId + '/';
  for (let user = 0; user < p.accounts; user++) {
    const ids = get(data, user, data.base + 'conversations', 'setup').items.map(c => c.id);
    if (!ids.length) throw Error('Missing conversations');
    const username = get(data, user, data.base.slice(0, -1), 'setup').username;
    data.users.push({ids, username});
  }
  return data;
}

function pick(values) {
  return values[Math.floor(Math.random() * values.length)];
}

export function search(data) {
  const i = exec.scenario.iterationInTest;
  const user = i % p.accounts;
  const message = i % 10 < 7;
  const route = message ? 'messages' : 'members';
  const name = 'search-' + route;
  let q, filter = '', plain = false;
  if (message) {
    q = pick(words.common);
    switch (Math.floor(Math.random() * 7)) {
      case 0: q = '"' + pick(words.phrases).text + '"'; break;
      case 1: q += ' from:@' + data.users[user].username; break;
      case 2: filter = '&conversationId=' + pick(data.users[user].ids); break;
      case 3: q += ' after:2020-01-01 before:2099-01-01'; break;
      case 4: filter = '&sort=date'; break;
      default: plain = true;
    }
  } else {
    q = Math.random() < 0.1 ? pick(words.names.filter(n => n.typo)).typo :
      pick(words.names).username.slice(0, 1 + Math.floor(Math.random() * 4));
  }
  const path = data.base + 'search/' + route + '?q=' + encodeURIComponent(q) + filter;
  const page = get(data, user, path, name);
  if (plain) {
    common.add(1);
    emptyCommon.add(page.items.length ? 0 : 1);
  }
  if (message && page.nextCursor && Math.random() < .1)
    get(data, user, path + '&cursor=' + encodeURIComponent(page.nextCursor), name);
}

export function handleSummary(data) {
  const metrics = {};
  for (const [name, metric] of Object.entries(data.metrics)) {
    if (name.startsWith('comms_') || name.startsWith('http_req_duration{name:search-') ||
        ['http_req_failed','dropped_iterations'].includes(name)) metrics[name] = metric.values;
  }
  return {stdout:JSON.stringify(metrics)+'\n'};
}
