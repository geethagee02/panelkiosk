import { DatabaseSync } from 'node:sqlite';

export function openDb(file = 'panelkiosk.db') {
  const db = new DatabaseSync(file);
  db.exec(`
    CREATE TABLE IF NOT EXISTS events (
      id         INTEGER PRIMARY KEY AUTOINCREMENT,
      client_id  TEXT NOT NULL UNIQUE,
      machine_id TEXT NOT NULL,
      type       TEXT NOT NULL CHECK (type IN ('alarm', 'state', 'note')),
      message    TEXT NOT NULL,
      severity   INTEGER NOT NULL,
      created_at INTEGER NOT NULL,
      received_at INTEGER NOT NULL
    );
    CREATE INDEX IF NOT EXISTS idx_events_created ON events (created_at);
  `);
  return db;
}
