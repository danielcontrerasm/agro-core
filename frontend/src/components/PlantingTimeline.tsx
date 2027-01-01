import { useEffect, useMemo, useState } from 'react';
import { RefreshCw } from 'lucide-react';
import { useApp } from '../context';
import { api } from '../lib/api';
import type { Cycle, PlantingExecution, Resowing } from '../lib/planting';
import { demoTimeline, timelineLabels, type TimelineEntry } from '../lib/planting-timeline';
import { Badge, Empty } from './ui';

type Props = {
  cycle: Cycle;
  executions: PlantingExecution[];
  resowings: Resowing[];
  stageLabels: Record<string, string>;
};

const dayLabel = (date: string) => new Date(date + 'T12:00:00').toLocaleDateString('es-CO', { day: '2-digit', month: 'short', year: 'numeric' });
const momentLabel = (instant: string) => new Date(instant).toLocaleString('es-CO', { dateStyle: 'medium', timeStyle: 'short', timeZone: 'America/Bogota' });

const traceLabel = (entry: TimelineEntry) => [
  entry.occurredOn && 'En campo: ' + dayLabel(entry.occurredOn),
  entry.recordedAt && 'Registrado: ' + momentLabel(entry.recordedAt),
  entry.actorName,
].filter(Boolean).join(' · ');

export default function PlantingTimeline({ cycle, executions, resowings, stageLabels }: Props) {
  const { mode } = useApp();
  const [saved, setSaved] = useState<TimelineEntry[] | null>(null);
  const [error, setError] = useState('');
  const [attempt, setAttempt] = useState(0);
  const demoEntries = useMemo(() => demoTimeline(cycle, executions, resowings), [cycle, executions, resowings]);
  const entries = mode === 'demo' ? demoEntries : saved;

  useEffect(() => {
    if (mode === 'demo') return;
    let active = true;
    setError('');
    setSaved(null);
    api.plantingTimeline(cycle.id)
      .then(result => { if (active) setSaved(result); })
      .catch(failure => { if (active) setError(failure instanceof Error ? failure.message : 'No se pudo cargar el historial.'); });
    return () => { active = false; };
  }, [mode, cycle.id, attempt]);

  return <section className="panel planting-tab-section">
    <div className="planting-tab-section-heading">
      <div><h3>Historial del ciclo</h3><p>Cambios, aprobaciones, decisiones y trabajo de campo, del más reciente al más antiguo.</p></div>
      {entries && <Badge tone="neutral">{entries.length} registros</Badge>}
    </div>
    {error ? <><p className="form-error" role="alert">{error}</p>
      <button className="button secondary small" onClick={() => setAttempt(value => value + 1)}><RefreshCw size={14} />Reintentar</button></>
      : !entries ? <p role="status">Cargando historial…</p>
        : entries.length ? <ol className="planting-history-list" aria-label="Historial del ciclo">
          {entries.map(entry => <li className="planting-record-item" key={entry.type + entry.recordId}>
            <div className="planting-record-item-top">
              <strong>{timelineLabels[entry.type] ?? entry.type}{entry.stage && ': ' + (stageLabels[entry.stage] ?? entry.stage)}</strong>
            </div>
            {entry.detail && <p>{entry.detail}</p>}
            {entry.notes && <p>{entry.notes}</p>}
            {traceLabel(entry) && <small>{traceLabel(entry)}</small>}
          </li>)}
        </ol> : <Empty title="Sin historial" description="Los cambios y decisiones del ciclo aparecerán aquí." />}
  </section>;
}
