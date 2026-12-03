import { useEffect, useState } from 'react';
import { ArrowRight, Bug, CalendarCheck, CalendarClock, ClipboardCheck, MapPin, Maximize2, ShieldCheck } from 'lucide-react';
import { useApp } from '../context';
import { localDate, number } from '../lib/domain';
import { assessmentLabels, focusHealth, hasOpenFinding, latestInspectionsByFocus, visitDueDate } from '../lib/inspections';
import { farmDateTimeInput } from '../lib/farm-business-date';
import type { HealthStatus, Inspection, SanitaryProblem } from '../lib/inspections';
import { farmFocuses } from '../lib/inspection-focus';
import type { FocusRevision } from '../lib/inspection-focus';
import FarmMap from './FarmMap';
import type { BlockPresentation } from './FarmMap';
import { Badge, Panel } from './ui';

const statuses: Record<HealthStatus, { title: string; color: string; indicator?: BlockPresentation['indicator'] }> = {
  ACTIVE_FINDINGS: { title: 'Hallazgos activos', color: '#e34239', indicator: 'alert' },
  NO_ACTIVE_FINDINGS: { title: 'Sin hallazgos activos', color: '#1b9d55', indicator: 'check' },
  NO_RECENT_INSPECTION: { title: 'Sin inspección vigente', color: '#899aaf' },
};

export default function InspectionOverview({ focusRefresh, records, problems, pendingVisitIds, onOpen, onShowRegister }: {
  focusRefresh: number;
  records: Inspection[];
  problems: SanitaryProblem[];
  pendingVisitIds: Set<number>;
  onOpen: (record: Inspection) => void;
  onShowRegister: () => void;
}) {
  const { data, mode, farmId } = useApp();
  const [focuses, setFocuses] = useState<FocusRevision[]>([]);
  const [focusError, setFocusError] = useState('');
  const [retry, setRetry] = useState(0);
  useEffect(() => {
    let active = true;
    setFocuses([]); setFocusError('');
    if (mode === 'live') farmFocuses(farmId).then(revisions => { if (active) setFocuses(revisions); })
      .catch(error => { if (active) setFocusError(error.message); });
    return () => { active = false; };
  }, [farmId, mode, focusRefresh, retry]);
  const [problem, setProblem] = useState('');
  const [selectedBlockId, setSelectedBlockId] = useState(0);
  const [expandSignal, setExpandSignal] = useState(0);
  const recordsById = new Map(records.map(record => [record.id, record]));
  const latestByFocus = latestInspectionsByFocus(records);
  const latestVisits = [...latestByFocus.values()].sort((a, b) => Date.parse(b.inspectedAt) - Date.parse(a.inspectedAt) || b.id - a.id);
  const visibleFocuses = focuses.flatMap(revision => {
    const inspection = recordsById.get(revision.inspectionId);
    if (!inspection || (problem && problem !== revision.problemCode)) return [];
    const date = new Date(revision.recordedAt).toLocaleDateString('es-CO');
    const latest = latestByFocus.get(revision.focusId);
    const status = statuses[focusHealth(latest ? [latest] : [])];
    const label = `Foco #${revision.focusId} · ${inspection.problemName} · ${date} · ${status.title}${inspection.canceledAt ? ' · Inspección anulada' : ''}`;
    return [{ id: revision.focusId, geometry: revision.geometry, color: status.color, label, onOpen: () => onOpen(inspection) }];
  });
  const today = farmDateTimeInput().slice(0, 10);
  const recent = records.filter(record => !record.canceledAt).sort((a, b) => b.inspectedAt.localeCompare(a.inspectedAt) || b.id - a.id);
  const findings = latestVisits.filter(hasOpenFinding);
  const pendingVisits = recent.filter(record => pendingVisitIds.has(record.id))
    .sort((a, b) => visitDueDate(a).localeCompare(visitDueDate(b)) || a.id - b.id);
  const mapRecords = recent.filter(record => !problem || record.problemCode === problem);
  const mapStatuses = data.blocks.map(block => ({ block, status: focusHealth(latestVisits.filter(visit =>
    visit.blockId === block.id && (!problem || visit.problemCode === problem))) }));
  const presentation = new Map<number, BlockPresentation>(mapStatuses.map(({ block, status }) => [block.id, {
    color: statuses[status].color, detail: statuses[status].title, indicator: statuses[status].indicator,
  }]));
  const farmStatuses = problem ? data.blocks.map(block => focusHealth(latestVisits.filter(visit => visit.blockId === block.id))) : mapStatuses.map(item => item.status);
  const metrics = [
    { label: 'Bloques evaluados', value: farmStatuses.filter(status => status !== 'NO_RECENT_INSPECTION').length, detail: `de ${data.blocks.length} bloques`, icon: ClipboardCheck, tone: 'green' },
    { label: 'Hallazgos abiertos', value: findings.length, detail: 'Última inspección de cada foco', icon: Bug, tone: 'red' },
    { label: 'Bloques con hallazgos', value: farmStatuses.filter(status => status === 'ACTIVE_FINDINGS').length, detail: 'Con inspección vigente', icon: MapPin, tone: 'gold' },
    { label: 'Casos confirmados', value: findings.filter(record => record.assessmentStatus === 'CONFIRMED').length, detail: 'Pendientes de resolución', icon: ShieldCheck, tone: 'violet' },
    { label: 'Inspecciones registradas', value: recent.length, detail: 'Registros vigentes en el historial', icon: CalendarCheck, tone: 'green' },
    { label: 'Visitas vencidas', value: pendingVisits.filter(record => visitDueDate(record) < today).length, detail: 'Visitas pendientes con fecha superada', icon: CalendarClock, tone: 'gold' },
  ];
  const selectedBlock = data.blocks.find(block => block.id === selectedBlockId);
  const selectedInspection = selectedBlock && mapRecords.find(record => record.blockId === selectedBlock.id);
  const alerts = findings.length ? findings.slice(0, 3) : recent.slice(0, 3);
  const chart = Array.from({ length: 4 }, (_, index) => {
    const start = new Date(`${today}T00:00:00`);
    start.setDate(start.getDate() - (3 - index) * 7 - 6);
    const end = new Date(start);
    end.setDate(end.getDate() + 7);
    return { label: start.toLocaleDateString('es-CO', { day: 'numeric', month: 'short' }),
      count: recent.filter(record => localDate(new Date(record.inspectedAt)) >= localDate(start) && localDate(new Date(record.inspectedAt)) < localDate(end)).length };
  });
  const peak = Math.max(1, ...chart.map(item => item.count));
  const legend = Object.values(statuses).map(status => <span key={status.title}><i style={{ background: status.color }} />{status.title}</span>);

  return <>
    <div className="inspection-kpis">
      {metrics.map(metric => <article className="panel inspection-kpi" key={metric.label}>
        <span className={`inspection-icon ${metric.tone}`}><metric.icon size={22} /></span>
        <div><span>{metric.label}</span><strong>{number(metric.value)}</strong><small>{metric.detail}</small></div>
      </article>)}
    </div>
    <div className="inspection-overview">
      <Panel className="inspection-map-panel">
        <div className="inspection-section-heading">
          <div><h2>Mapa de enfermedades y plagas</h2><p>Hallazgos por bloque según las inspecciones vigentes.</p></div>
          <div className="inspection-map-controls">
            <select aria-label="Problema en el mapa" value={problem} onChange={event => setProblem(event.target.value)}>
              <option value="">Todas las plagas y enfermedades</option>
              {problems.map(item => <option key={item.code} value={item.code}>{item.name}{item.active ? '' : ' (inactivo)'}</option>)}
            </select>
            <button className="icon-button" aria-label="Expandir mapa fitosanitario" onClick={() => setExpandSignal(value => value + 1)}><Maximize2 size={17} /></button>
          </div>
        </div>
        <div className="inspection-map">
          <FarmMap farm={data.farms[0]} fields={data.fields} blocks={data.blocks} demo={mode === 'demo'}
            areas={visibleFocuses} fitWholeGeometry blockPresentation={presentation} selected={selectedBlockId} onSelect={setSelectedBlockId} expandSignal={expandSignal}
            legend={<div className="inspection-map-legend"><strong>Estado del bloque</strong>{legend}</div>} />
        </div>
        <div className="inspection-inline-legend" aria-label="Leyenda del mapa">{legend}</div>
        {focusError && <p role="alert">No se pudieron cargar los focos. {focusError} <button type="button" className="text-button" onClick={() => setRetry(n => n + 1)}>Reintentar</button></p>}
        {visibleFocuses.length > 0 && <details className="inspection-mapped-focuses"><summary>Focos georreferenciados ({visibleFocuses.length})</summary>
          <ul>{visibleFocuses.map(focus => <li key={focus.id}>{focus.label} <button type="button" className="text-button" onClick={focus.onOpen}>Ver foco #{focus.id}</button></li>)}</ul>
        </details>}
        {selectedBlock && <div className="inspection-map-selection">
          <strong>{selectedBlock.code}</strong>
          <span>{presentation.get(selectedBlock.id)?.detail}</span>
          {selectedInspection && <button className="text-button" onClick={() => onOpen(selectedInspection)}>Consultar última inspección <ArrowRight size={15} /></button>}
        </div>}
      </Panel>
      <Panel className="inspection-case-panel" title="Alertas y casos recientes">
        {alerts.length ? <ul className="inspection-cases">{alerts.map(record => <li key={record.id}>
          <span className={`inspection-icon ${hasOpenFinding(record) ? 'red' : 'green'}`}><Bug size={21} /></span>
          <div>
            <div className="inspection-case-heading"><h3>{record.problemName}</h3><Badge tone={record.resolved || record.assessmentStatus === 'DISCARDED' ? 'neutral' : 'gold'}>{record.resolved ? 'Resuelta' : assessmentLabels[record.assessmentStatus]}</Badge></div>
            <p>{data.blocks.find(block => block.id === record.blockId)?.code ?? `Bloque #${record.blockId}`} · {number(record.affectedPlants)} de {number(record.inspectedPlants)} plantas afectadas</p>
            <button className="button secondary" aria-label={`Consultar caso ${record.id}`} onClick={() => onOpen(record)}>Ver caso <ArrowRight size={14} /></button>
          </div>
        </li>)}</ul> : <p className="inspection-empty-copy">Los hallazgos aparecerán aquí después de registrar una inspección.</p>}
        <button className="text-button" onClick={onShowRegister}>Ver historial <ArrowRight size={15} /></button>
      </Panel>
    </div>
    <div className="inspection-overview-lower">
      <Panel title="Evolución de las inspecciones" className="inspection-chart-panel">
        <p>Registros por semana durante los últimos 28 días.</p>
        <ol className="inspection-trend">{chart.map(item => <li key={item.label}><span>{item.label}</span><div aria-hidden="true"><i style={{ width: `${item.count / peak * 100}%` }} /></div><strong>{number(item.count)}</strong></li>)}</ol>
      </Panel>
      <Panel title="Próximas visitas" className="inspection-visits-panel">
        {pendingVisits.length ? <ul className="inspection-visits">{pendingVisits.slice(0, 3).map(record => <li key={record.id}>
          <CalendarClock size={19} /><div><strong>{record.problemName}</strong><time dateTime={visitDueDate(record)}>{new Date(`${visitDueDate(record)}T00:00:00`).toLocaleDateString('es-CO', { day: 'numeric', month: 'short', year: 'numeric' })}</time></div>
          {visitDueDate(record) < today && <Badge tone="red">Vencida</Badge>}
          <button className="icon-button" aria-label={`Consultar visita ${record.id}`} onClick={() => onOpen(record)}><ArrowRight size={16} /></button>
        </li>)}</ul> : <p className="inspection-empty-copy">Aún no hay visitas pendientes por hallazgos abiertos.</p>}
      </Panel>
    </div>
  </>;
}
