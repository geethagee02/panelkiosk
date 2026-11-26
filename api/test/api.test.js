import { test, before, after } from 'node:test';
import assert from 'node:assert/strict';
import { openDb } from '../src/db.js';
import { createApp } from '../src/app.js';
import { validateEvent } from '../src/validate.js';

let server;
let base;

before(async () => {
  server = createApp(openDb(':memory:'));
  await new Promise((r) => server.listen(0, '127.0.0.1', r));
  base = `http://127.0.0.1:${server.address().port}`;
});
after(() => new Promise((r) => server.close(r)));

let n = 0;
const event = (over = {}) => ({
  clientId: `c-${++n}`, machineId: 'CNC-01', type: 'note', message: 'hello', severity: 0, createdAt: 1_700_000_000_000 + n, ...over,
});
const post = (body) => fetch(`${base}/events`, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: typeof body === 'string' ? body : JSON.stringify(body) });

test('POST /events stores an event and returns 201', async () => {
  const res = await post(event({ type: 'alarm', message: 'E205 Coolant level low', severity: 2 }));
  assert.equal(res.status, 201);
  const body = await res.json();
  assert.equal(body.type, 'alarm');
  assert.equal(body.machineId, 'CNC-01');
});

test('POST /events rejects an empty alarm', async () => {
  const res = await post(event({ type: 'alarm', message: '   ', severity: 2 }));
  assert.equal(res.status, 400);
  assert.deepEqual(await res.json(), { error: 'an alarm needs a message' });
});

test('POST /events rejects bad input', async () => {
  assert.equal((await post('{not json')).status, 400);
  assert.equal((await post(event({ type: 'reboot' }))).status, 400);
  assert.equal((await post(event({ severity: 9 }))).status, 400);
  assert.equal((await post(event({ clientId: '' }))).status, 400);
  assert.equal((await post(event({ message: 'x'.repeat(281) }))).status, 400);
  assert.equal((await post('x'.repeat(20_000))).status, 413);
});

test('POST /events is idempotent on clientId (safe for WorkManager retries)', async () => {
  const e = event({ message: 'retry me' });
  assert.equal((await post(e)).status, 201);
  const again = await post(e);
  assert.equal(again.status, 200);
  const list = await (await fetch(`${base}/events?limit=500`)).json();
  assert.equal(list.events.filter((x) => x.clientId === e.clientId).length, 1);
});

test('GET /events returns newest first with a limit and machine filter', async () => {
  await post(event({ machineId: 'LATHE-02', message: 'other machine' }));
  const latest = event({ message: 'newest', createdAt: 1_900_000_000_000 });
  await post(latest);
  const res = await fetch(`${base}/events?limit=2`);
  assert.equal(res.status, 200);
  const { events } = await res.json();
  assert.equal(events.length, 2);
  assert.equal(events[0].message, 'newest');
  const lathe = await (await fetch(`${base}/events?machineId=LATHE-02`)).json();
  assert.ok(lathe.events.every((x) => x.machineId === 'LATHE-02'));
});

test('GET /status counts events and open alarms', async () => {
  let status = await (await fetch(`${base}/status`)).json();
  assert.equal(status.ok, true);
  assert.ok(status.events >= 4);
  assert.equal(status.openAlarms, 1);

  await post(event({ type: 'state', message: 'Alarm cleared', createdAt: 1_950_000_000_000 }));
  await post(event({ type: 'state', message: 'State: running', createdAt: 1_950_000_000_001 }));
  status = await (await fetch(`${base}/status`)).json();
  assert.equal(status.openAlarms, 0);
  assert.deepEqual(status.machineStates.find((m) => m.machineId === 'CNC-01').state, 'running');
});

test('unknown routes and methods', async () => {
  assert.equal((await fetch(`${base}/nope`)).status, 404);
  assert.equal((await fetch(`${base}/status`, { method: 'DELETE' })).status, 405);
  assert.equal((await fetch(`${base}/events`, { method: 'OPTIONS' })).status, 204);
});

test('validateEvent mirrors the app rules', () => {
  assert.equal(validateEvent(null), 'body must be a JSON object');
  assert.equal(validateEvent(event({ type: 'alarm', severity: 0, message: 'x' })), 'an alarm needs severity 1..3');
  assert.equal(validateEvent(event({ createdAt: 'yesterday' })), 'createdAt must be epoch milliseconds');
  assert.equal(validateEvent(event()), null);
});
