import { openDb } from './db.js';
import { createApp } from './app.js';

const PORT = Number(process.env.PORT ?? 8794);
const DB_FILE = process.env.DB_FILE ?? new URL('../panelkiosk.db', import.meta.url).pathname.replace(/^\/([A-Za-z]:)/, '$1');

createApp(openDb(DB_FILE)).listen(PORT, '0.0.0.0', () => {
  console.log(`panelkiosk API listening on http://0.0.0.0:${PORT}  (db: ${DB_FILE})`);
});
