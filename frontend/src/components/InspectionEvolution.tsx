import { useEffect, useId, useState } from 'react';
import { useApp } from '../context';
import { farmBusinessTimeZone } from '../lib/farm-business-date';
import { demoFocusEvolution, loadFocusEvolution, type EvolutionVisit, type FocusEvolution } from '../lib/inspection-evolution';
import { assessmentLabels, type Inspection } from '../lib/inspections';

const timeFormat = new Intl.DateTimeFormat('es-CO', { timeZone: farmBusinessTimeZone, dateStyle: 'medium', timeStyle: 'short' });
const valueFormat = new Intl.NumberFormat('es-CO', { maximumSignificantDigits: 6 });

function timestamp(value: string) {
  return <time dateTime={value}>{timeFormat.format(new Date(value))}</time>;
}

function measurement(value: number | null | undefined, unit: string) {
  return value == null ? 'Sin dato' : `${valueFormat.format(value)} ${unit}`;
}

function incidence(visit: EvolutionVisit) {
  return visit.inspectedPlants > 0 ? visit.incidencePercent : null;
}

function EvolutionChart({ visits }: { visits: EvolutionVisit[] }) {
  const [metric, setMetric] = useState('incidence');
  const valid = visits.filter(visit => !visit.canceledAt);
  const methods = [...new Set(valid.map(visit => visit.severityMethod).filter(Boolean))];
  const selected = metric.startsWith('severity:') && !methods.includes(metric.slice(9)) ? 'incidence' : metric;
  const area = selected === 'area';
  const severity = selected.startsWith('severity:');
  const observations = valid.filter(visit => !severity || visit.severityMethod === selected.slice(9))
    .map(visit => ({ visit, value: area ? visit.affectedAreaHa : severity ? visit.severityPercent : incidence(visit) }));
  const maximum = area ? observations.reduce((max, item) => Math.max(max, item.value ?? 0), 0) : 100;

  if (!valid.length) return <p>Todas las visitas están anuladas.</p>;
  return <div className="focus-evolution-chart">
    <label>Medición de la gráfica
      <select value={selected} onChange={event => setMetric(event.target.value)}>
        <option value="incidence">Incidencia por plantas (%)</option>
        <option value="area">Área afectada (ha)</option>
        {methods.map(method => <option key={method} value={`severity:${method}`}>Severidad (%) · {method}</option>)}
      </select>
    </label>
    <ol aria-label="Observaciones de la gráfica">
      {observations.map(({ visit, value }) => <li key={visit.inspectionId}>
        <span>Visita #{visit.inspectionId}<small>{timestamp(visit.inspectedAt)}</small></span>
        <span className="focus-evolution-track" aria-hidden="true">{value != null && <i style={{ width: `${maximum ? 100 * value / maximum : 0}%` }} />}</span>
        <strong>{measurement(value, area ? 'ha' : '%')}</strong>
      </li>)}
    </ol>
  </div>;
}

function VisitTable({ visits }: { visits: EvolutionVisit[] }) {
  return <div className="focus-evolution-table"><table role="table">
    <caption>Visitas del foco</caption>
    <thead role="rowgroup"><tr role="row">
      <th scope="col">Visita</th><th scope="col">Plantas afectadas / inspeccionadas</th><th scope="col">Incidencia</th>
      <th scope="col">Severidad y método</th><th scope="col">Área afectada</th>
      <th scope="col">Muestras tomadas</th><th scope="col">Tratamientos realizados</th>
    </tr></thead>
    <tbody role="rowgroup">{visits.map(visit => <tr key={visit.inspectionId} role="row">
      <th scope="row">Visita #{visit.inspectionId}<small>{timestamp(visit.inspectedAt)}</small>
        <small>{visit.parentInspectionId == null ? 'Origen del foco' : `Seguimiento de #${visit.parentInspectionId}`}</small>
        <small>{visit.canceledAt ? 'Anulada' : visit.resolved ? 'Resuelta' : assessmentLabels[visit.assessmentStatus]}</small></th>
      <td data-heading="Plantas afectadas / inspeccionadas">{visit.affectedPlants} / {visit.inspectedPlants}</td>
      <td data-heading="Incidencia">{measurement(incidence(visit), '%')}</td>
      <td data-heading="Severidad y método">{measurement(visit.severityPercent, '%')}<small>{visit.severityMethod}</small></td>
      <td data-heading="Área afectada">{measurement(visit.affectedAreaHa, 'ha')}</td>
      <td data-heading="Muestras tomadas">{visit.samples.length ? <ul>{visit.samples.map(sample => <li key={sample.id}>
        {sample.reference} · {sample.matrix}<small>{timestamp(sample.collectedAt)}</small>
      </li>)}</ul> : 'Sin muestras'}</td>
      <td data-heading="Tratamientos realizados">{visit.treatments.length ? <ul>{visit.treatments.map(treatment => <li key={treatment.id}>
        {treatment.description}{treatment.product && ` · ${treatment.product}`}<small>{timestamp(treatment.occurredAt)}</small>
      </li>)}</ul> : 'Sin tratamientos'}</td>
    </tr>)}</tbody>
  </table></div>;
}

export default function InspectionEvolution({ inspection, related, revision }: {
  inspection: Inspection; related: Inspection[]; revision: number;
}) {
  const { mode } = useApp();
  const [open, setOpen] = useState(false);
  const [evolution, setEvolution] = useState<FocusEvolution>();
  const [error, setError] = useState('');
  const [retry, setRetry] = useState(0);
  const panelId = useId();
  useEffect(() => {
    if (!open) return;
    let current = true;
    setError(''); setEvolution(undefined);
    const load = mode === 'live' ? loadFocusEvolution(inspection.id) : Promise.resolve(demoFocusEvolution(inspection, related));
    load.then(result => { if (current) setEvolution(result); })
      .catch(reason => { if (current) setError(reason instanceof Error ? reason.message : 'No se pudo cargar la evolución del foco.'); });
    return () => { current = false; };
  }, [open, mode, inspection, related, revision, retry]);

  return <section className="inspection-detail-section focus-evolution" aria-label="Evolución del foco">
    <div className="inspection-section-heading"><h3>Evolución del foco</h3>
      <button type="button" className="button secondary" aria-expanded={open} aria-controls={panelId}
        onClick={() => setOpen(!open)}>{open ? 'Ocultar comparación' : 'Comparar evolución del foco'}</button>
    </div>
    <div id={panelId} hidden={!open}>{open && (error ? <p className="form-error" role="alert">{error}{' '}
      <button type="button" className="text-button" onClick={() => setRetry(value => value + 1)}>Reintentar</button></p>
      : evolution ? <><EvolutionChart visits={evolution.visits} /><VisitTable visits={evolution.visits} /></>
      : <p role="status">Cargando visitas del foco…</p>)}</div>
  </section>;
}
