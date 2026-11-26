import http from 'node:http';
import { validateEvent } from './validate.js';

const MAX_BODY = 16 * 1024;

function send(res, status, payload) {
  res.writeHead(status, {
    'Content-Type': 'application/json',
    'Access-Control-Allow-Origin': '*',
    'Access-Control-Allow-Methods': 'GET, POST, OPTIONS',
    'Access-Control-Allow-Headers': 'Content-Type',
  });
  res.end(payload === undefined ? '' : JSON.stringify(payload));
}

function readJson(req) {
  return new Promise((resolve, reject) => {
    let size = 0;
    const chunks = [];
    req.on('data', (c) => {
      size += c.length;
      if (size <= MAX_BODY) chunks.push(c); // keep draining past the cap so the 413 reaches the client
    });
    req.on('end', () => {
      if (size > MAX_BODY) return reject(Object.assign(new Error('body too large'), { status: 413 }));
      try { resolve(JSON.parse(Buffer.concat(chunks).toString('utf8') || 'null')); }
      catch { reject(Object.assign(new Error('invalid JSON'), { status: 400 })); }
    });
    req.on('error', reject);
  });
}

const toEvent = (r) => ({
  id: r.id,
  clientId: r.client_id,
  machineId: r.machine_id,
  type: r.type,
  message: r.message,
  severity: r.severity,
  createdAt: r.created_at,
  receivedAt: r.received_at,
});

/** Builds the HTTP server. `db` is a node:sqlite DatabaseSync from openDb(). */
export function createApp(db, { now = () => Date.now() } = {}) {
  const insert = db.prepare(`INSERT INTO events (client_id, machine_id, type, message, severity, created_at, received_at)
                             VALUES (?, ?, ?, ?, ?, ?, ?) ON CONFLICT(client_id) DO NOTHING`);
  const byClientId = db.prepare('SELECT * FROM events WHERE client_id = ?');
  const recent = db.prepare('SELECT * FROM events ORDER BY created_at DESC, id DESC LIMIT ?');
  const recentForMachine = db.prepare('SELECT * FROM events WHERE machine_id = ? ORDER BY created_at DESC, id DESC LIMIT ?');
  const counts = db.prepare(`SELECT COUNT(*) AS events, COUNT(DISTINCT machine_id) AS machines, MAX(received_at) AS lastEventAt FROM events`);
  // An alarm counts as open until a later "Alarm cleared" state event for the same machine.
  const openAlarms = db.prepare(`
    SELECT COUNT(*) AS n FROM events a
    WHERE a.type = 'alarm' AND NOT EXISTS (
      SELECT 1 FROM events c WHERE c.machine_id = a.machine_id AND c.type = 'state'
        AND c.message = 'Alarm cleared' AND c.created_at >= a.created_at)`);
  const latestPerMachine = db.prepare(`
    SELECT machine_id AS machineId, message, MAX(created_at) AS at FROM events
    WHERE type = 'state' AND message LIKE 'State: %' GROUP BY machine_id`);

  return http.createServer(async (req, res) => {
    const url = new URL(req.url, 'http://localhost');
    try {
      if (req.method === 'OPTIONS') return send(res, 204);

      if (url.pathname === '/events' && req.method === 'POST') {
        const body = await readJson(req);
        const error = validateEvent(body);
        if (error) return send(res, 400, { error });
        const result = insert.run(body.clientId, body.machineId, body.type, body.message.trim(), body.severity, body.createdAt, now());
        const row = toEvent(byClientId.get(body.clientId));
        // Same clientId again (a retry after a lost response) is fine: 200 with the stored row.
        return send(res, result.changes === 1 ? 201 : 200, row);
      }

      if (url.pathname === '/events' && req.method === 'GET') {
        const limit = Math.min(Math.max(parseInt(url.searchParams.get('limit') ?? '50', 10) || 50, 1), 500);
        const machine = url.searchParams.get('machineId');
        const rows = machine ? recentForMachine.all(machine, limit) : recent.all(limit);
        return send(res, 200, { events: rows.map(toEvent) });
      }

      if (url.pathname === '/status' && req.method === 'GET') {
        const c = counts.get();
        return send(res, 200, {
          ok: true,
          events: c.events,
          machines: c.machines,
          openAlarms: openAlarms.get().n,
          lastEventAt: c.lastEventAt ?? null,
          machineStates: latestPerMachine.all().map((m) => ({ machineId: m.machineId, state: m.message.slice(7), at: m.at })),
          serverTime: now(),
        });
      }

      if (['/events', '/status'].includes(url.pathname)) return send(res, 405, { error: 'method not allowed' });
      return send(res, 404, { error: 'not found' });
    } catch (err) {
      return send(res, err.status ?? 500, { error: err.status ? err.message : 'internal error' });
    }
  });
}
