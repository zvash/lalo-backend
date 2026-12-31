import { WebSocket } from 'k6/websockets';
import { Counter, Trend } from 'k6/metrics';
import { token } from './tokens.js';
import http from 'k6/http';

const attempts = new Counter('comms_attempts');
const ready = new Counter('comms_ready');
const held = new Counter('comms_held');
const errors = new Counter('comms_ws_refused');
const wrong = new Counter('comms_wrong_recipient');
const copies = new Counter('comms_unique_copies');
const delivery = new Trend('comms_delivery_ms', true);
const connecting = new Trend('comms_connect_ms', true);

export function connect(data, user, start, end, total, groupReceipt) {
  attempts.add(1);
  errors.add(0);
  wrong.add(0);
  const response = http.post(data.api + '/v1/realtime/tickets', null, {
    headers:{Authorization:'Bearer '+token(data,user)}, tags:{name:'ticket'}
  });
  if (response.status !== 200) { errors.add(1); return; }
  const seen = new Set();
  const began = Date.now();
  const ws = new WebSocket(data.api.replace(/^http/,'ws') + '/v1/realtime?ticket=' + response.json('ticket'), [], {tags:{name:'upgrade'}});
  let admitted = false;
  let completed = false;
  const timer = setTimeout(() => {
    if (admitted && ws.readyState === 1) { held.add(1); completed = true; }
    ws.close();
  }, Math.max(1,end-Date.now()));
  ws.onopen = () => connecting.add(Date.now()-began);
  ws.onclose = () => { clearTimeout(timer); if (!completed) errors.add(1); };
  ws.onmessage = event => {
    const frame = JSON.parse(event.data);
    if (frame.type === 'session.ready' && !admitted && Date.now() <= start) {
      admitted = true;
      ready.add(1);
    }
    if (groupReceipt) {
      groupReceipt(frame, admitted, seen, {wrong, copies, delivery});
      return;
    }
    if (frame.type !== 'message.created' || frame.data.message.kind === 'SYSTEM') return;
    const fields = frame.data.message.text.split(' ');
    if (fields[0] !== 'k6' || fields[1] !== data.run) return;
    const index = Number(fields[2]);
    const pair = data.pairs[index % data.pairs.length];
    if (!admitted || !Number.isInteger(index) || index < 0 || index >= total ||
        !pair || (pair[0] !== user && pair[1] !== user) || frame.data.conversationId !== pair[2] ||
        frame.workspaceId !== data.workspaceId) { wrong.add(1); return; }
    if (seen.has(index)) return;
    seen.add(index);
    delivery.add(Date.now()-Number(fields[3]));
    copies.add(1);
  };
}
