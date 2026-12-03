import { useEffect, useRef, useState } from 'react';
import { useApp } from '../context';
import type { Mode } from '../lib/types';
import { demoVisitReminders, readDemoVisitReminder, visitWorkApi, visitWorkDemoKey, type VisitReminder } from '../lib/inspection-visit-work';

export function useVisitReminders(mode: Mode, farmId: number, userId: number, open: boolean, revision: number) {
  const scope = `${mode}/${farmId}/${userId}`;
  const [result, setResult] = useState<{ scope: string; rows: VisitReminder[] }>();
  const [failure, setFailure] = useState<{ scope: string; message: string }>();
  const [retry, setRetry] = useState(0);
  useEffect(() => {
    if (!farmId || !userId) return;
    let generation = 0;
    function load() {
      const attempt = ++generation;
      const request = mode === 'live' ? visitWorkApi.reminders(farmId) : Promise.resolve(demoVisitReminders(farmId, userId));
      request.then(rows => { if (generation === attempt) { setResult({ scope, rows }); setFailure(undefined); } })
        .catch(error => { if (generation === attempt) setFailure({ scope, message: error instanceof Error ? error.message : 'No se pudieron consultar los recordatorios.' }); });
    }
    function checkStorage(event: StorageEvent) { if (mode === 'demo' && event.key === `agrovision.${visitWorkDemoKey}.v1`) load(); }
    function checkVisible() { if (document.visibilityState === 'visible') load(); }
    load();
    window.addEventListener('focus', load);
    window.addEventListener('storage', checkStorage);
    const timer = mode === 'live' ? window.setInterval(checkVisible, 60_000) : undefined;
    return () => { generation++; window.removeEventListener('focus', load); window.removeEventListener('storage', checkStorage); window.clearInterval(timer); };
  }, [mode, farmId, userId, open, revision, scope, retry]);
  const rows = result?.scope === scope ? result.rows : undefined;
  const error = failure?.scope === scope ? failure.message : '';
  return { rows, error, retry: () => setRetry(n => n + 1) };
}

export default function VisitReminderInbox({ inbox, close }: { inbox: ReturnType<typeof useVisitReminders>; close: () => void }) {
  const { mode, farmId, profile, openInspection, refreshVisitWork, data } = useApp();
  const [busy, setBusy] = useState<number>();
  const [error, setError] = useState('');
  const mounted = useRef(true);
  useEffect(() => { mounted.current = true; return () => { mounted.current = false; }; }, []);
  const unread = inbox.rows?.filter(item => item.active && !item.readAt);
  async function read(item: VisitReminder, open: boolean) {
    if (busy != null) return;
    setBusy(item.id); setError('');
    try {
      if (mode === 'live') await visitWorkApi.markRead(farmId, item.id);
      else await readDemoVisitReminder(farmId, profile.user.id, item.id);
      refreshVisitWork();
      if (open && mounted.current) { close(); openInspection(item.inspectionId); }
    } catch (reason) { setError(reason instanceof Error ? reason.message : 'No se pudo marcar el recordatorio como leído.'); }
    finally { setBusy(undefined); }
  }
  return <section className="visit-reminders" aria-label="Recordatorios de visitas"><h3>Recordatorios de visitas</h3>
    {inbox.error ? <p role="alert">{inbox.error} <button className="text-button" type="button" onClick={inbox.retry}>Reintentar</button></p>
      : !unread ? <p role="status">Cargando recordatorios…</p>
      : !unread.length ? <p>Sin recordatorios de visitas pendientes.</p>
      : <ul>{unread.map(item => <li key={item.id}>
        <strong>Visita #{item.inspectionId} · {data.blocks.find(block => block.id === item.blockId)?.code ?? `Bloque #${item.blockId}`}</strong>
        <p>{item.message}</p><small>{item.recordedByName} · Vencimiento <time dateTime={item.dueDate}>{item.dueDate}</time></small>
        <div><button className="text-button" type="button" disabled={busy != null} onClick={() => read(item, true)}>Abrir visita #{item.inspectionId}</button>
          <button className="text-button" type="button" disabled={busy != null} onClick={() => read(item, false)}>Marcar como leído</button></div>
      </li>)}</ul>}
    {error && <p role="alert" className="form-error">{error}</p>}
  </section>;
}
