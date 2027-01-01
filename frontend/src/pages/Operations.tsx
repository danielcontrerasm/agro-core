import { useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { Plus, Download, Droplets, Sprout, Bug, Wheat, ClipboardList, ArrowUpRight, CalendarDays, MapPin, Trash2, Image, ExternalLink, Check, FileText, Leaf, FlaskConical, Sparkles, ArrowRight, Search, Eye } from 'lucide-react';
import { useApp } from '../context';
import { api } from '../lib/api';
import { csvCell, eventLabels, number, statusLabels } from '../lib/domain';
import { demoAnalytics, readDemo, saveDemo } from '../lib/demo';
import type { AnalyticsLayer, EventType, FieldEvent, Page } from '../lib/types';
import { farmDateText, farmDayRange } from '../lib/farm-business-date';
import { useEventHistory } from '../useEventHistory';
import { Badge, Empty, Loading, Modal, Notice, Panel } from '../components/ui';
import { EventForm } from '../components/Forms';
import { EventIcon } from './Dashboard';
import Inspections from './Inspections';
import PhotoGallery from '../components/PhotoGallery';
import LegacyObservationEditor from '../components/LegacyObservationEditor';
import FarmMap from '../components/FarmMap';
import FarmAlertsPanel from '../components/FarmAlertsPanel';
import AiModelsPanel from '../components/AiModelsPanel';
import { buildHarvestAlerts, buildMoistureAlerts } from '../lib/farmModels';
import { useFarmModels } from '../useFarmModels';
import Fertilization from './Fertilization';
import Harvest from './Harvest';
import Irrigation from './Irrigation';
import PreventiveMeasures from './PreventiveMeasures';
import { readIrrigationDemo, withIrrigation } from '../lib/irrigation';
import { readFertilizationDemo, withSoilAnalyses } from '../lib/fertilization';
import { demoInspections, healthLabels, inspectionDemoKey, withInspectionHealth } from '../lib/inspections';

const modules = {
  irrigation: { title: 'Riego', subtitle: 'El agua correcta, en el lugar correcto.', eyebrow: 'CUIDA CADA GOTA', type: 'IRRIGATION_EVENT', icon: Droplets, color: 'blue', activity: 'irrigation' },
  fertilization: { title: 'Fertilización', subtitle: 'Nutrir el suelo es invertir en lo que viene.', eyebrow: 'LA BASE DE UN CULTIVO FUERTE', type: 'FERTILIZER_APPLICATION', icon: Sprout, color: 'green', activity: 'fertilization' },
  disease: { title: 'Plagas y enfermedades', subtitle: 'Observa a tiempo. Acompaña cada cambio de tu cultivo.', eyebrow: 'LA PREVENCIÓN EMPIEZA EN EL CAMPO', type: 'SCOUTING_OBSERVATION', icon: Bug, color: 'orange', activity: 'scouting' },
  harvest: { title: 'Cosecha', subtitle: 'El resultado del cuidado de cada día.', eyebrow: 'EL FRUTO DE TU TRABAJO', type: 'HARVEST_EVENT', icon: Wheat, color: 'gold', activity: 'harvest' },
} as const;

export default function Operations({ page }: { page: Page }) {
  return page === 'disease' ? <HealthWorkspace /> : page === 'fertilization' ? <FertilizationWorkspace /> : page === 'irrigation' ? <IrrigationWorkspace /> : page === 'harvest' ? <Harvest /> : page === 'insights' ? <AgronomicCenter /> : <OperationsHistory page={page} />;
}

function IrrigationWorkspace() {
  const [legacy, setLegacy] = useState(false);
  return legacy ? <>
    <button className="button secondary module-back-button" onClick={() => setLegacy(false)}>Volver a Riego</button>
    <OperationsHistory page="irrigation" />
  </> : <Irrigation onHistory={() => setLegacy(true)} />;
}

function FertilizationWorkspace() {
  const [legacy, setLegacy] = useState(false);
  return legacy ? <>
    <button className="button secondary module-back-button" onClick={() => setLegacy(false)}>Volver a Fertilización</button>
    <OperationsHistory page="fertilization" />
  </> : <Fertilization onHistory={() => setLegacy(true)} />;
}

function HealthWorkspace() {
  const [tab, setTab] = useState('inspections');
  const { inspectionTarget } = useApp();
  useEffect(() => { if (inspectionTarget != null) setTab('inspections'); }, [inspectionTarget]);
  const sections = [
    { id: 'inspections', label: 'Inspecciones' },
    { id: 'monitoring', label: 'Monitoreo' },
    { id: 'prevention', label: 'Prevención' },
    { id: 'history', label: 'Historial anterior y tratamientos' },
  ];
  const navigation = <div className="inspection-tabs" role="group" aria-label="Secciones fitosanitarias">
    {sections.map(section => <button key={section.id} aria-pressed={tab === section.id} onClick={() => setTab(section.id)}>{section.label}</button>)}
  </div>;
  return <div className="inspection-workspace">
    {tab === 'inspections' || tab === 'monitoring' ? <Inspections navigation={navigation} monitoring={tab === 'monitoring'} /> : <>
      {navigation}
      {tab === 'prevention' ? <PreventiveMeasures /> : <OperationsHistory page="disease" />}
    </>}
  </div>;
}

const agronomicGuides = [
  { icon: Bug, title: 'Revisar alertas de sanidad', description: 'Consulta las observaciones y las medidas registradas para cada bloque.', target: 'disease', label: 'Ver observaciones', color: 'orange' },
  { icon: Droplets, title: 'Consultar el historial de riego', description: 'Revisa la humedad registrada, los sectores activos y la ejecución del riego.', target: 'irrigation', label: 'Ver registros de riego', color: 'blue' },
  { icon: Sprout, title: 'Revisar aplicaciones de fertilización', description: 'Consulta la trazabilidad de los análisis de suelo, planes y aplicaciones por zona.', target: 'fertilization', label: 'Ver fertilización', color: 'green' },
  { icon: Wheat, title: 'Acompañar el cierre del ciclo', description: 'Consulta los registros de cosecha, rendimiento, calidad y merma.', target: 'harvest', label: 'Ver cosechas', color: 'gold' },
] as const;

function AgronomicCenter() {
  const { data, farmId, mode, navigate, search } = useApp();
  const [layer, setLayer] = useState<'health' | 'moisture' | 'nutrients'>('health');
  const [selected, setSelected] = useState(0);
  const [analysis, setAnalysis] = useState<AnalyticsLayer>();
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [version, setVersion] = useState(0);
  const models = useFarmModels(version);
  const predictions = [
    ...buildHarvestAlerts(Array.isArray(models.harvest) ? models.harvest : []),
    ...buildMoistureAlerts(Array.isArray(models.moisture) ? models.moisture : [], id => data.blocks.find(block => block.id === id)?.code ?? `Bloque ${id}`),
  ];
  useEffect(() => {
    let active = true;
    setLoading(true);
    setError('');
    setAnalysis(undefined);
    const load = async () => {
      try {
        const result = mode === 'demo' ? withIrrigation(
          withSoilAnalyses(withInspectionHealth(demoAnalytics, readDemo(inspectionDemoKey, demoInspections())), readFertilizationDemo().analyses),
          readIrrigationDemo().sectors,
        ) : await api.analyticsMap(farmId);
        if (active) setAnalysis(result);
      } catch (failure) {
        if (active) setError(failure instanceof Error ? failure.message : 'No se pudo cargar el análisis de la finca.');
      } finally {
        if (active) setLoading(false);
      }
    };
    void load();
    return () => { active = false; };
  }, [farmId, mode, version]);
  const blocks = (analysis?.features ?? []).map(feature => feature.properties)
    .filter(block => data.blocks.some(item => item.id === block.blockId) && (!selected || block.blockId === selected));
  const dry = blocks.filter(block => block.conditionStatus === 'BELOW_RANGE' || block.irrigationSectors?.some(sector => sector.condition === 'BELOW_RANGE'));
  const findings = blocks.filter(block => block.healthStatus === 'ACTIVE_FINDINGS');
  const soil = blocks.filter(block => block.soilAnalysis?.results.length);
  const healthPresentation = mode === 'demo' && layer === 'health' && analysis
    ? new Map(analysis.features.map(({ properties: block }) => {
      const status = block.healthStatus ?? 'NO_RECENT_INSPECTION';
      return [block.blockId, {
        color: status === 'ACTIVE_FINDINGS' ? '#dc6243' : status === 'NO_ACTIVE_FINDINGS' ? '#238d55' : '#879a93',
        detail: healthLabels[status],
      }];
    })) : undefined;
  const guides = agronomicGuides.filter(guide => `${guide.title} ${guide.description} ${guide.label}`.toLocaleLowerCase('es').includes(search.toLocaleLowerCase('es')));
  return <>
    <div className="page-heading"><div><h1>Centro agronómico</h1><p>Revisa las condiciones por bloque y prioriza el seguimiento con los datos registrados en tu finca.</p></div>
      <button className="button" onClick={() => setVersion(value => value + 1)} disabled={loading}><Sparkles size={17} />Actualizar análisis</button>
    </div>
    {error && <p className="form-error" role="alert">{error}</p>}
    <div className="mini-stat-grid">
      <Panel><span className="icon-tile green"><MapPin size={22} /></span><div><small>Bloques analizados</small><strong>{analysis ? blocks.length : '—'}</strong></div></Panel>
      <Panel><span className="icon-tile orange"><Bug size={22} /></span><div><small>Hallazgos sanitarios activos</small><strong>{analysis ? findings.length : '—'}</strong></div></Panel>
      <Panel><span className="icon-tile blue"><Droplets size={22} /></span><div><small>Humedad por debajo del rango</small><strong>{analysis ? dry.length : '—'}</strong></div></Panel>
      <Panel><span className="icon-tile green"><FlaskConical size={22} /></span><div><small>Bloques con datos de suelo</small><strong>{analysis ? soil.length : '—'}</strong></div></Panel>
    </div>
    <div className="record-overview-grid">
      <Panel title="Análisis integral de la finca" className="record-overview-map" action={selected ? <button className="text-button" onClick={() => setSelected(0)}>Todos los bloques</button> : null}>
        <div className="toolbar"><div className="tabs scroll-tabs">{(['health', 'moisture', 'nutrients'] as const).map((key, index) => <button key={key} className={layer === key ? 'active' : ''} onClick={() => setLayer(key)} aria-pressed={layer === key}>{['Salud del cultivo', 'Humedad', 'Nutrientes'][index]}</button>)}</div></div>
        <FarmMap blocks={data.blocks} fields={data.fields} farm={data.farms[0]} demo={mode === 'demo'} analytics={analysis} layer={healthPresentation ? 'satellite' : layer}
          blockPresentation={healthPresentation} selected={selected} onSelect={id => setSelected(current => current === id ? 0 : id)} />
      </Panel>
      <Panel title="Seguimiento prioritario">
        {loading ? <Loading /> : <>
          {findings.length > 0 && <div className="activity-detail-section"><strong>Hallazgos sanitarios activos</strong><p>{findings.map(block => block.blockCode).join(', ')}</p><button className="text-button" onClick={() => navigate('disease')}>Consultar observaciones<ArrowRight size={14} /></button></div>}
          {dry.length > 0 && <div className="activity-detail-section"><strong>Humedad por debajo del rango</strong><p>{dry.map(block => block.blockCode).join(', ')}</p><button className="text-button" onClick={() => navigate('irrigation')}>Revisar humedad y riego<ArrowRight size={14} /></button></div>}
          {!error && !findings.length && !dry.length && <p className="muted">Sin hallazgos activos ni lecturas por debajo del rango en la selección.</p>}
        </>}
      </Panel>
    </div>
    <FarmAlertsPanel selectedBlockId={selected} predictions={predictions} version={version} />
    <AiModelsPanel models={models} selectedBlockId={selected} />
    <div className="insights-grid">{guides.map(guide => <Panel key={guide.title}>
      <span className={`stat-icon ${guide.color}`}><guide.icon size={24} /></span>
      <h3 className="insight-title">{guide.title}</h3><p className="insight-description">{guide.description}</p>
      <button className="text-button" onClick={() => navigate(guide.target)}>{guide.label}<ArrowUpRight size={15} /></button>
    </Panel>)}</div>
    {!guides.length && <Panel><Empty title="Sin guías para esta búsqueda" description="Prueba con riego, fertilización, sanidad o cosecha." /></Panel>}
  </>;
}

export function OperationsHistory({ page }: { page: Page }) {
  const { data, mode, farmId, search, tasks, setDate, navigate, notify, replaceEvent } = useApp();
  const [form, setForm] = useState(false);
  const [selected, setSelected] = useState<FieldEvent | null>(null);
  const [type, setType] = useState('all');
  const [block, setBlock] = useState('all');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [tab, setTab] = useState('history');
  const module = modules[page as keyof typeof modules];
  const scheduledTasks = tasks.filter(task => task.activity === module?.activity &&
    (mode === 'live' ? task.farmId === farmId : data.blocks.some(item => item.id === task.blockId)));
  const history = useEventHistory({
    eventTypes: type !== 'all' ? [type as EventType] : page === 'disease' ? ['SCOUTING_OBSERVATION', 'TREATMENT_APPLICATION'] : module && [module.type],
    blockId: block === 'all' ? undefined : Number(block), search,
    ...farmDayRange(from, to),
  });
  const filtered = history.events;
  const total = history.total == null ? '—' : number(history.total);
  const [exporting, setExporting] = useState(false);

  async function exportCsv() {
    setExporting(true);
    try { downloadCsv(await history.readAll()); }
    catch (failure) { notify(`No se pudo exportar el historial: ${failure instanceof Error ? failure.message : 'inténtalo de nuevo'}`, true); }
    finally { setExporting(false); }
  }

  function downloadCsv(exported: FieldEvent[]) {
    const records = [['Actividad', 'Fecha', 'Bloque', 'Surco', 'Autor ID', 'Notas'], ...exported.map(event => [eventLabels[event.eventType], farmDateText(event.occurredAt), event.block?.code ?? event.row?.block.code, event.row?.rowCode, event.createdByUserId, event.notes])];
    const content = '\uFEFF' + records.map(record => record.map(csvCell).join(',')).join('\r\n');
    const url = URL.createObjectURL(new Blob([content], { type: 'text/csv;charset=utf-8;' }));
    const anchor = document.createElement('a'); anchor.href = url; anchor.download = `agrovision-${mode === 'demo' ? 'demo-' : ''}${page}.csv`; document.body.appendChild(anchor); anchor.click(); anchor.remove(); window.setTimeout(() => URL.revokeObjectURL(url), 1000);
    notify(`Exportados ${exported.length} registros${mode === 'demo' ? ' de demostración' : ''}.`);
  }

  const actions = <div className="heading-buttons"><button className="button secondary" onClick={() => void exportCsv()} disabled={!filtered.length || exporting}><Download size={16} />{exporting ? 'Exportando…' : 'Exportar CSV'}</button><button className="button" disabled={!data.blocks.length} onClick={() => setForm(true)}><Plus size={17} />{page === 'disease' ? 'Nueva observación' : 'Registrar actividad'}</button></div>;

  return <>
    {module ? <div className="page-heading"><div><span className="eyebrow">{module.eyebrow}</span><h1>{module.title}</h1><p>{module.subtitle}</p></div>{actions}</div> : actions}
    {module && <div className={`operation-banner operation-${page}`}><span className={`stat-icon ${module.color}`}><module.icon size={31} /></span><div><span>HISTORIAL DE {module.title.toLocaleUpperCase('es')}</span><strong>{total} {history.total === 1 ? 'actividad registrada' : 'actividades registradas'}</strong><p>Conoce lo que se ha hecho y conserva cada detalle.</p></div><button className="button secondary small" onClick={() => navigate('maps')}>Explorar mapas<ArrowUpRight size={15} /></button></div>}
    <div className="toolbar"><div className="tabs"><button className={tab === 'history' ? 'active' : ''} onClick={() => setTab('history')}><ClipboardList size={16} />Historial<span>{total}</span></button>{module && <button className={tab === 'plans' ? 'active' : ''} onClick={() => setTab('plans')}><CalendarDays size={16} />Trabajo programado{mode === 'demo' && <Badge tone="neutral">Demo</Badge>}</button>}</div></div>
    {tab === 'plans' && module ? scheduledTasks.length ? <div className="planned-work">{scheduledTasks.map(task => {
      const location = data.blocks.find(item => item.id === task.blockId)?.code ?? data.fields.find(item => item.id === task.fieldId)?.name;
      return <Panel key={task.id}>
        <div className="planned-work-top"><span className={`icon-tile ${module.color}`}><module.icon size={22} /></span><Badge tone={task.status === 'blocked' ? 'red' : 'neutral'}>{statusLabels[task.status]}</Badge></div>
        <h3>{task.title}</h3><p>{[task.assignee, location].filter(Boolean).join(' · ')}</p><span className="detail-date"><CalendarDays size={14} />{task.date} · {task.time.slice(0, 5)}</span>
        <button className="text-button" onClick={() => { setDate(task.date); navigate('tasks'); }}>Abrir trabajo del día<ArrowRight size={15} /></button>
      </Panel>;
    })}</div> : <Panel><Empty title="Sin trabajo programado" description="Aquí aparecen las tareas de esta actividad asignadas en la finca." /></Panel> : <>
    <div className="record-filters">{!module && <label>Actividad<select value={type} onChange={event => setType(event.target.value)}><option value="all">Todas las actividades</option>{Object.entries(eventLabels).map(([value, label]) => <option key={value} value={value}>{label}</option>)}</select></label>}<label>Bloque<select value={block} onChange={event => setBlock(event.target.value)}><option value="all">Todos los bloques</option>{data.blocks.map(item => <option key={item.id} value={item.id}>{item.code}</option>)}</select></label><label>Desde<input type="date" value={from} onChange={event => setFrom(event.target.value)} max={to || undefined} /></label><label>Hasta<input type="date" value={to} onChange={event => setTo(event.target.value)} min={from || undefined} /></label>{(type !== 'all' || block !== 'all' || from || to) && <button className="text-button" onClick={() => { setType('all'); setBlock('all'); setFrom(''); setTo(''); }}>Limpiar</button>}</div>
    <Panel><div className="table-wrap"><table><thead><tr><th>Actividad</th><th>Ubicación</th><th>Fecha y hora</th><th>Notas</th><th>Detalle</th></tr></thead><tbody>{filtered.map(event => <tr key={event.id}><td><span className="table-title"><EventIcon event={event} />{eventLabels[event.eventType]}</span></td><td>{event.block?.code ?? event.row?.block.code ?? 'Sin bloque'}<small className="table-subtitle">{event.row?.rowCode ?? 'Todo el bloque'}</small></td><td className="nowrap">{farmDateText(event.occurredAt, { day: 'numeric', month: 'numeric', year: 'numeric' })}<small className="table-subtitle">{farmDateText(event.occurredAt, { hour: '2-digit', minute: '2-digit' })}</small></td><td className="notes-cell">{event.notes || 'Sin notas'}</td><td><button className="icon-button" aria-label={`Ver actividad ${event.id}`} onClick={() => setSelected(event)}><Eye size={18} /></button></td></tr>)}</tbody></table>{history.error ? <Empty title="No se pudo cargar el historial" description={history.error} action={<button className="button secondary" onClick={history.retry}>Reintentar</button>} />
      : history.loading ? <Loading /> : !filtered.length && <Empty title="Cada registro es una semilla" description="No hay actividades con estos filtros. Registra la primera o cambia la búsqueda." />}</div><div className="table-pagination"><span>{history.hasMore ? `Mostrando ${filtered.length} de ${total}` : total} registros{mode === 'demo' ? ' de demostración' : ''}</span>{history.hasMore && <button className="button secondary small" disabled={history.loadingMore} onClick={() => void history.loadMore()}>{history.loadingMore ? 'Cargando…' : 'Cargar más'}</button>}<span>Fechas y horas de Colombia</span></div></Panel>
    {module && <p className="page-note">Este historial muestra los eventos de campo y sus notas. Consulta los registros estructurados en el módulo de la actividad.</p>}
    </>}
    {form && <EventForm key={page} initialType={module?.type} onClose={() => setForm(false)} />}
    {selected && <EventDetail key={selected.id} event={selected} historicalObservation={page === 'disease' && selected.eventType === 'SCOUTING_OBSERVATION'}
      onChange={event => { replaceEvent(event); setSelected(event); }} onClose={() => setSelected(null)} />}
  </>;
}

function EventDetail({ event, historicalObservation, onChange, onClose }: {
  event: FieldEvent; historicalObservation: boolean; onChange: (event: FieldEvent) => void; onClose: () => void;
}) {
  const { mode, role, remove, notify } = useApp();
  const [media, setMedia] = useState<{ id: number; kind: string; s3Key: string; contentType?: string }[]>([]);
  const [error, setError] = useState('');
  const [adding, setAdding] = useState(false);
  const [busy, setBusy] = useState(false);
  const [confirm, setConfirm] = useState(false);
  const [hasRevision, setHasRevision] = useState(mode === 'live' && historicalObservation || Boolean(event.legacyObservation?.version));
  useEffect(() => {
    if (mode === 'demo') { setMedia(readDemo(`media.${event.id}`, [])); return; }
    let active = true;
    api.media(event.id).then(result => { if (active) setMedia(result); }).catch(failure => { if (active) setError(failure.message); });
    return () => { active = false; };
  }, [event.id, mode]);

  async function registerMedia(submit: FormEvent<HTMLFormElement>) {
    submit.preventDefault(); const form = new FormData(submit.currentTarget); setError(''); setBusy(true);
    const payload = { eventId: event.id, kind: String(form.get('kind')), s3Key: String(form.get('s3Key')).trim(), contentType: String(form.get('contentType')).trim() };
    try {
      if (mode === 'demo') { const next = [...media, { id: Date.now(), ...payload }]; if (!saveDemo(`media.${event.id}`, next)) throw new Error('No se pudo guardar en el navegador.'); setMedia(next); }
      else { await api.create('media', payload); setMedia(await api.media(event.id)); }
      setAdding(false); notify('Referencia de archivo registrada.');
    } catch (failure) { setError(failure instanceof Error ? failure.message : 'No se pudo guardar.'); } finally { setBusy(false); }
  }

  async function deleteEvent() {
    setBusy(true);
    try { await remove('events', event.id); notify('Actividad eliminada.'); onClose(); }
    catch (failure) { setError(failure instanceof Error ? failure.message : 'No se pudo eliminar.'); } finally { setBusy(false); }
  }

  const block = event.block ?? event.row?.block;

  return <Modal title="Detalle de actividad" onClose={() => !busy && onClose()} wide>
    <div className="event-detail">
      <div className="activity-detail-intro">
        <EventIcon event={event} />
        <div>
          <h3>{eventLabels[event.eventType]}</h3>
          <p>{farmDateText(event.occurredAt, { dateStyle: 'long', timeStyle: 'short' })}</p>
        </div>
      </div>
      <dl className="detail-list">
        <div><dt>Campo</dt><dd>{block?.field.name ?? 'Sin campo asociado'}</dd></div>
        <div><dt>Bloque</dt><dd>{block?.code ?? 'Sin bloque asociado'}</dd></div>
        <div><dt>Surco</dt><dd>{event.row?.rowCode ?? 'Todo el bloque'}</dd></div>
        <div><dt>Autor</dt><dd>Usuario #{event.createdByUserId}</dd></div>
        {event.plantIndexStart != null && <div><dt>Rango de plantas</dt><dd>{event.plantIndexStart}–{event.plantIndexEnd}</dd></div>}
      </dl>
      {historicalObservation ? <LegacyObservationEditor event={event} disabled={busy} onBusy={setBusy} onSaved={onChange} onAuditStatus={setHasRevision} /> : <section className="activity-detail-section">
        <div className="panel-heading"><h3>Notas de la actividad</h3></div>
        <p className="activity-detail-note">{event.notes || 'No se registraron notas.'}</p>
      </section>}
      <div className="activity-detail-section">
        <PhotoGallery target={{ eventId: event.id }} onBusyChange={setBusy} />
      </div>
      <section className="activity-detail-section">
        <div className="panel-heading">
          <h3>Referencias de archivos</h3>
          <button className="text-button" aria-expanded={adding} onClick={() => setAdding(value => !value)}>{adding ? 'Ocultar formulario' : 'Registrar referencia'}</button>
        </div>
        {media.map(item => <div className="media-record" key={item.id}>
          <FileText size={19} /><div><strong>{item.s3Key}</strong><small>{item.kind} · {item.contentType || 'Sin tipo'}</small></div>
        </div>)}
        {!media.length && !adding && <p className="muted">Sin referencias de archivos.</p>}
        {adding && <form onSubmit={registerMedia} className="form-grid inline-form">
          <label>Tipo<select name="kind"><option value="IMAGE">Imagen</option><option value="DOCUMENT">Documento</option><option value="VIDEO">Video</option></select></label>
          <label>Tipo de contenido<input name="contentType" placeholder="image/jpeg" /></label>
          <label className="full-span">Clave del objeto S3<input name="s3Key" required placeholder="eventos/archivo.jpg" /></label>
          <div className="form-actions full-span"><button disabled={busy} className="button"><Check size={15} />Guardar referencia</button></div>
        </form>}
      </section>
      {error && <p role="alert" className="form-error">{error}</p>}
      <div className="form-actions">
        {role !== 'WORKER' && !hasRevision && (confirm ? <>
          <p>¿Eliminar esta actividad y sus referencias asociadas? Esta acción es permanente.</p>
          <button className="button secondary" onClick={() => setConfirm(false)} disabled={busy}>Cancelar</button>
          <button className="button danger" disabled={busy} onClick={() => void deleteEvent()}>Confirmar eliminación</button>
        </> : <button className="text-button text-red" onClick={() => setConfirm(true)} disabled={busy}><Trash2 size={14} />Eliminar actividad</button>)}
        {!confirm && <button className="button secondary" onClick={onClose} disabled={busy}>Volver al historial</button>}
      </div>
    </div>
  </Modal>;
}
