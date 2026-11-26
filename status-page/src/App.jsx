import { useEffect, useState } from 'react';

const API = import.meta.env.VITE_API_URL ?? 'http://localhost:8794';
const POLL_MS = 3000;

const time = (ms) => (ms ? new Date(ms).toLocaleTimeString() : '—');

export default function App() {
  const [status, setStatus] = useState(null);
  const [events, setEvents] = useState([]);
  const [error, setError] = useState(null);

  useEffect(() => {
    let cancelled = false;
    async function load() {
      try {
        const [s, e] = await Promise.all([
          fetch(`${API}/status`).then((r) => r.json()),
          fetch(`${API}/events?limit=20`).then((r) => r.json()),
        ]);
        if (!cancelled) { setStatus(s); setEvents(e.events); setError(null); }
      } catch {
        if (!cancelled) setError(`API not reachable at ${API}`);
      }
    }
    load();
    const id = setInterval(load, POLL_MS);
    return () => { cancelled = true; clearInterval(id); };
  }, []);

  return (
    <main>
      <h1><span className="prompt">~/panelkiosk</span> status</h1>
      {error && <p className="error">{error}</p>}
      {status && (
        <section className="tiles">
          <Tile label="events" value={status.events} />
          <Tile label="machines" value={status.machines} />
          <Tile label="open alarms" value={status.openAlarms} tone={status.openAlarms > 0 ? 'bad' : 'ok'} />
          <Tile label="last event" value={time(status.lastEventAt)} />
        </section>
      )}
      {status?.machineStates?.length > 0 && (
        <section>
          <h2>$ machines</h2>
          <ul className="machines">
            {status.machineStates.map((m) => (
              <li key={m.machineId}><b>{m.machineId}</b> <span className={`state ${m.state}`}>{m.state}</span> <small>{time(m.at)}</small></li>
            ))}
          </ul>
        </section>
      )}
      <section>
        <h2>$ tail events</h2>
        <table>
          <thead><tr><th>time</th><th>machine</th><th>type</th><th>message</th></tr></thead>
          <tbody>
            {events.map((e) => (
              <tr key={e.clientId} className={e.type}>
                <td>{time(e.createdAt)}</td><td>{e.machineId}</td><td>{e.type}</td><td>{e.message}</td>
              </tr>
            ))}
            {events.length === 0 && <tr><td colSpan="4" className="muted">no events yet</td></tr>}
          </tbody>
        </table>
      </section>
      <footer className="muted">polling {API} every {POLL_MS / 1000}s</footer>
    </main>
  );
}

function Tile({ label, value, tone }) {
  return (
    <div className={`tile ${tone ?? ''}`}>
      <small>{label}</small>
      <strong>{value}</strong>
    </div>
  );
}
