import http from 'k6/http';
import { Counter, Trend } from 'k6/metrics';
import { token } from './tokens.js';

const limited = new Counter('comms_limited');
const systems = new Counter('comms_rename_system');
const updates = new Counter('comms_rename_updates');
const latency = new Trend('comms_rename_frame_ms', true);

export function request(data, user, method, path, body, expected) {
  const headers = {Authorization:'Bearer '+token(data,user), 'Content-Type':'application/json'};
  if (path.endsWith('/groups')) headers['Idempotency-Key'] = crypto.randomUUID();
  const response = http.request(method, data.api+'/v1/'+path,
    body ? JSON.stringify(body) : null, {headers});
  limited.add(response.status === 429 ? 1 : 0);
  if (response.status !== expected) throw Error('API status '+response.status);
  return response;
}

// The set is private to one socket. A rename has two distinct receipts at the same index.
export function receipt(data, group, total, changes) {
  return (frame, admitted, seen, metrics) => {
    const id = frame.data?.conversationId;
    if (!id) return;
    if (frame.workspaceId !== data.workspaceId || id !== group.id) { metrics.wrong.add(1); return; }
    const message = frame.data.message;
    const update = frame.type === 'conversation.updated';
    const system = message?.system?.type === 'groupRenamed';
    if (!update && !system && frame.type !== 'message.created') return;
    const value = update ? frame.data.name : system ? message.system.name : message.text;
    const [prefix,run,index,time] = (value || '').split(' ');
    if (prefix !== 'k6' || run !== data.run) return;
    const i = Number(index);
    const rename = update || system;
    if (!admitted || !Number.isInteger(i) || i < 0 || i >= (rename ? changes : total) ||
        data.groups[i % data.groups.length].id !== id) { metrics.wrong.add(1); return; }
    const key = (update ? 'update' : system ? 'rename' : 'send') + i;
    if (seen.has(key)) return;
    seen.add(key);
    (rename ? latency : metrics.delivery).add(Date.now()-Number(time));
    (update ? updates : system ? systems : metrics.copies).add(1);
  };
}
