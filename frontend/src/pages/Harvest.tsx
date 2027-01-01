import { useEffect, useMemo, useState } from 'react';
import type { FormEvent } from 'react';
import { ArrowRight, Eye, Pencil, Plus, Wheat } from 'lucide-react';
import { useApp } from '../context';
import { api } from '../lib/api';
import { localDate, number } from '../lib/domain';
import { farmDay } from '../lib/farm-business-date';
import { readPlantingDemo, type Cycle } from '../lib/planting';
import { productionUnits, qualityGrades, readProductionDemo, saveProductionDemo, withDemoCorrection, type HarvestSnapshot, type ProductionRecord } from '../lib/production';
import { Badge, Donut, Empty, Loading, Modal, Panel } from '../components/ui';
import FarmMap from '../components/FarmMap';
import HarvestCorrections from '../components/HarvestCorrections';
import HarvestForecastPanel from '../components/HarvestForecastPanel';

type HarvestLocation = 'field' | 'block' | 'row';
type HarvestEditor = 'new' | ProductionRecord;

export default function Harvest() {
  const { data, mode, farmId, profile, search, notify, tasks, date, navigate } = useApp();
  const [records, setRecords] = useState<ProductionRecord[]>(() => mode === 'demo' ? readProductionDemo() : []);
  const [cycles, setCycles] = useState<Cycle[]>(() => mode === 'demo' ? readPlantingDemo().cycles : []);
  const [loading, setLoading] = useState(mode === 'live');
  const [recordsError, setRecordsError] = useState('');
  const [cyclesError, setCyclesError] = useState('');
  const [reload, setReload] = useState(0);
  const [form, setForm] = useState<HarvestEditor | null>(null);
  const [selected, setSelected] = useState<ProductionRecord | null>(null);
  const [blockFilter, setBlockFilter] = useState(0);
  const [cycleFilter, setCycleFilter] = useState('all');
  const [unitFilter, setUnitFilter] = useState('all');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    if (mode === 'demo') return;
    let active = true;
    setLoading(true);
    setRecordsError('');
    setCyclesError('');
    const load = async () => {
      const [savedRecords, savedPlanting] = await Promise.allSettled([api.productionRecords(farmId), api.planting(farmId)]);
      if (!active) return;
      if (savedRecords.status === 'fulfilled') setRecords(savedRecords.value);
      else { setRecords([]); setRecordsError('No se pudieron cargar los registros de cosecha.'); }
      if (savedPlanting.status === 'fulfilled') setCycles(savedPlanting.value.cycles);
      else { setCycles([]); setCyclesError('No se pudieron cargar los ciclos de siembra.'); }
      setLoading(false);
    };
    void load();
    return () => { active = false; };
  }, [farmId, mode, reload]);

  const cycleById = useMemo(() => new Map(cycles.map(cycle => [cycle.id, cycle])), [cycles]);
  const matchingRecords = useMemo(() => records.filter(record => {
    const cycle = record.cropCycleId ? cycleById.get(record.cropCycleId) : undefined;
    const blockId = record.blockId ?? data.rows.find(row => row.id === record.rowId)?.block.id;
    const location = data.blocks.find(block => block.id === blockId);
    const text = `${record.crop ?? ''} ${record.variety ?? ''} ${cycle?.code ?? ''} ${record.notes ?? ''} ${location?.code ?? ''}`.toLocaleLowerCase('es');
    const inFarm = mode === 'live' || (record.rowId != null ? data.rows.some(row => row.id === record.rowId)
      : record.blockId != null ? Boolean(location) : record.fieldId == null || data.fields.some(field => field.id === record.fieldId));
    return inFarm && (cycleFilter === 'all' || String(record.cropCycleId ?? '') === cycleFilter) &&
      (unitFilter === 'all' || record.yieldUnit === unitFilter) && text.includes(search.toLocaleLowerCase('es'));
  }), [cycleById, cycleFilter, data.blocks, data.fields, data.rows, mode, records, search, unitFilter]);
  const filtered = blockFilter ? matchingRecords.filter(record =>
    (record.blockId ?? data.rows.find(row => row.id === record.rowId)?.block.id) === blockFilter) : matchingRecords;
  const summaryUnit = unitFilter === 'all' ? matchingRecords.find(record => record.yieldUnit)?.yieldUnit : unitFilter;
  const summaryRecords = filtered.filter(record => record.yieldUnit && record.yieldUnit === summaryUnit);
  const total = (selector: (record: ProductionRecord) => number) => filtered.length && !summaryUnit ? '—'
    : number(summaryRecords.reduce((sum, record) => sum + selector(record), 0));
  const unitLabel = productionUnits.find(unit => unit.value === summaryUnit)?.label ?? 'Sin unidad';

  function openNew() { setError(''); setSelected(null); setForm('new'); }
  function openView(record: ProductionRecord) { setError(''); setSelected(record); }
  function openEdit(record: ProductionRecord) { setError(''); setSelected(null); setForm(record); }

  async function saveRecord(payload: Record<string, unknown>, recordId?: number) {
    setBusy(true); setError('');
    try {
      let saved: ProductionRecord;
      if (mode === 'live') {
        saved = recordId ? await api.updateProductionRecord(recordId, payload) : await api.createProductionRecord(payload);
        setRecords(previous => recordId ? previous.map(record => record.id === recordId ? saved : record) : [saved, ...previous]);
      } else {
        const current = recordId ? records.find(record => record.id === recordId) : undefined;
        const { correctionReason, ...values } = payload;
        saved = { ...current, ...values, id: recordId ?? Math.max(0, ...records.map(record => record.id)) + 1, recordType: 'HARVEST' } as ProductionRecord;
        if (current) saved = withDemoCorrection(current, saved, String(correctionReason), profile.user);
        const next = recordId ? records.map(record => record.id === recordId ? saved : record) : [saved, ...records];
        if (!saveProductionDemo(next)) throw new Error('No se pudo guardar la demostración en el navegador.');
        setRecords(next);
      }
      setForm(null); setSelected(null);
      notify(recordId ? 'Cosecha actualizada correctamente.' : mode === 'live' ? 'Cosecha registrada correctamente.' : 'Cosecha guardada en la demostración.');
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : recordId ? 'No se pudo actualizar la cosecha.' : 'No se pudo guardar la cosecha.');
    } finally { setBusy(false); }
  }

  const locationLabel = (record: HarvestSnapshot) => {
    const row = data.rows.find(item => item.id === record.rowId);
    const block = data.blocks.find(item => item.id === (record.blockId ?? row?.block.id));
    const field = data.fields.find(item => item.id === (record.fieldId ?? block?.field.id ?? row?.block.field.id));
    return [field?.name, block?.code, row?.rowCode].filter(Boolean).join(' · ') || 'Ubicación registrada';
  };

  const activities = tasks.filter(task => task.activity === 'harvest' && task.date >= date && task.status !== 'completed' &&
    (mode === 'live' ? task.farmId === farmId : data.blocks.some(block => block.id === task.blockId)))
    .sort((first, second) => `${first.date}T${first.time}`.localeCompare(`${second.date}T${second.time}`)).slice(0, 4);
  const quality = qualityGrades.map(grade => ({ ...grade, count: filtered.filter(record => record.qualityGrade === grade.value).length }));
  const qualityColors = ['#188c4f', '#64ac58', '#e4b632', '#ed934b', '#d6443c'];
  const byBlock = new Map<number, number>();
  for (const record of matchingRecords) {
    const id = record.blockId ?? data.rows.find(row => row.id === record.rowId)?.block.id;
    if (id && summaryUnit && record.yieldUnit === summaryUnit) byBlock.set(id, (byBlock.get(id) ?? 0) + Number(record.harvestedQuantity));
  }

  if (loading) return <Loading />;

  return <>
    <div className="page-heading"><div><h1>Cosecha y producción</h1><p>Registra cada corte con su ubicación, ciclo, rendimiento, calidad y merma.</p></div><div className="heading-buttons"><button className="button" onClick={openNew} disabled={!data.fields.length || busy || Boolean(cyclesError) || Boolean(recordsError)}><Plus size={17} />Registrar cosecha</button></div></div>
    {(recordsError || cyclesError) && <div className="error-banner" role="alert"><p>{[recordsError, cyclesError].filter(Boolean).join(' ')}</p><button className="button secondary small" onClick={() => setReload(value => value + 1)}>Reintentar</button></div>}
    {error && <p className="form-error" role="alert">{error}</p>}

    {!recordsError && <div className="mini-stat-grid production-stat-grid">
      <Panel><div><small>Registros de cosecha</small><strong>{filtered.length}</strong></div></Panel>
      <Panel><div><small>Estimado</small><strong>{total(record => Number(record.estimatedYield ?? 0))}</strong><em>{summaryUnit || filtered.length ? unitLabel : 'Sin registros'}</em></div></Panel>
      <Panel><div><small>Cosechado</small><strong>{total(record => Number(record.harvestedQuantity ?? 0))}</strong><em>{summaryUnit || filtered.length ? unitLabel : 'Sin registros'}</em></div></Panel>
      <Panel><div><small>Rechazado</small><strong>{total(record => Number(record.rejectedQuantity ?? 0))}</strong><em>{summaryUnit || filtered.length ? unitLabel : 'Sin registros'}</em></div></Panel>
    </div>}
    {!recordsError && <HarvestForecastPanel records={records} />}
    <div className="record-overview-grid">
      <Panel title="Mapa de producción de la finca" className="record-overview-map" action={blockFilter ? <button className="text-button" onClick={() => setBlockFilter(0)}>Todos los bloques</button> : null}>
        <FarmMap farm={data.farms[0]} fields={data.fields} blocks={data.blocks} demo={mode === 'demo'} selected={blockFilter} onSelect={id => setBlockFilter(current => current === id ? 0 : id)}
          blockPresentation={new Map(data.blocks.map(block => [block.id, {
            color: byBlock.has(block.id) ? '#2f985b' : '#8b9992',
            detail: recordsError ? 'Cosechas sin consultar' : byBlock.has(block.id) ? `${number(byBlock.get(block.id) ?? 0)} ${summaryUnit}` : 'Sin registro',
          }]))} />
      </Panel>
      <div className="record-side-panels">
        <Panel title="Próximas cosechas" action={<button className="text-button" onClick={() => navigate('tasks')}>Ver tareas<ArrowRight size={14} /></button>}>
          {activities.length ? <ul className="record-summary-list">{activities.map(task => <li key={task.id}><strong>{task.title}</strong><span>{new Date(`${task.date}T12:00:00`).toLocaleDateString('es-CO')} · {data.blocks.find(block => block.id === task.blockId)?.code ?? task.assignee}</span></li>)}</ul> : <p className="muted">Sin cosechas programadas para esta fecha.</p>}
        </Panel>
        <Panel title="Calidad de la producción">
          {filtered.length ? <div className="record-ring-summary">
            <Donut value={number(filtered.length)} label="Cosechas" segments={quality.map(grade => grade.count)} colors={qualityColors} />
            <ul className="record-summary-list">{quality.map((grade, index) => grade.count ? <li key={grade.value}><i style={{ backgroundColor: qualityColors[index] }} /><span>{grade.label}</span><strong>{grade.count}</strong></li> : null)}</ul>
          </div> : <p className="muted">{recordsError || 'Sin cosechas para la selección actual.'}</p>}
        </Panel>
      </div>
    </div>
    {!recordsError && <><div className="record-filters"><label>Ciclo<select value={cycleFilter} onChange={event => setCycleFilter(event.target.value)}><option value="all">Todos los ciclos</option>{cycles.map(cycle => <option key={cycle.id} value={cycle.id}>{cycle.code} · {cycle.crop}</option>)}</select></label><label>Unidad<select value={unitFilter} onChange={event => setUnitFilter(event.target.value)}><option value="all">Todas las unidades</option>{productionUnits.map(unit => <option key={unit.value} value={unit.value}>{unit.label}</option>)}</select></label>{(cycleFilter !== 'all' || unitFilter !== 'all') && <button className="text-button" onClick={() => { setCycleFilter('all'); setUnitFilter('all'); }}>Limpiar</button>}</div>
    <Panel title="Historial estructurado de cosechas">
      {filtered.length ? <div className="table-wrap">
        <table className="responsive-record-table">
          <thead><tr>{['Ubicación', 'Fecha', 'Ciclo', 'Área', 'Estimado', 'Cosechado', 'Rechazado', 'Calidad', 'Variación', 'Acciones'].map(label => <th key={label} scope="col">{label}</th>)}</tr></thead>
          <tbody>
            {filtered.map(record => {
              const cycle = record.cropCycleId ? cycleById.get(record.cropCycleId) : undefined;
              const actual = Number(record.harvestedQuantity ?? 0) + Number(record.rejectedQuantity ?? 0);
              const variance = record.estimatedYield == null ? null : actual - record.estimatedYield;
              return <tr key={record.id}>
                <td data-label="Ubicación"><strong>{locationLabel(record)}</strong><small className="table-subtitle">{record.crop ?? 'Cultivo sin especificar'}{record.variety ? ` · ${record.variety}` : ''}</small></td>
                <td data-label="Fecha">{new Date(record.actualHarvestDate ? `${record.actualHarvestDate}T12:00:00` : record.recordedAt).toLocaleDateString('es-CO')}</td>
                <td data-label="Ciclo">{cycle?.code ?? (record.cropCycleId ? `Ciclo #${record.cropCycleId}` : 'Sin ciclo')}</td>
                <td data-label="Área">{record.harvestedAreaHa != null ? `${number(record.harvestedAreaHa, 2)} ha` : '—'}</td>
                <td data-label="Estimado">{record.estimatedYield != null ? `${number(record.estimatedYield)} ${record.yieldUnit ?? ''}` : '—'}</td>
                <td data-label="Cosechado">{number(record.harvestedQuantity)} {record.yieldUnit}</td>
                <td data-label="Rechazado">{number(record.rejectedQuantity ?? 0)} {record.yieldUnit}{record.rejectedReason && <small className="table-subtitle">{record.rejectedReason}</small>}</td>
                <td data-label="Calidad"><Badge tone={record.qualityGrade === 'REJECTED' ? 'red' : record.qualityGrade === 'PREMIUM' ? 'green' : 'neutral'}>{record.qualityGrade}</Badge></td>
                <td data-label="Variación">{variance == null ? '—' : `${variance >= 0 ? '+' : ''}${number(variance)} ${record.yieldUnit ?? ''}`}</td>
                <td data-label="Acciones"><div className="production-actions">
                  <button className="text-button" aria-label={`Ver cosecha ${record.id}`} onClick={() => openView(record)}><Eye size={15} />Ver</button>
                  <button className="text-button" aria-label={`Editar cosecha ${record.id}`} disabled={Boolean(cyclesError)} onClick={() => openEdit(record)}><Pencil size={15} />Editar</button>
                </div></td>
              </tr>;
            })}
          </tbody>
        </table>
      </div> : <Empty title="Sin cosechas para esta selección" description="Registra una cosecha o ajusta los filtros." />}
      <div className="table-pagination"><span>{filtered.length} registros</span><span>Variación respecto al estimado, con la cantidad rechazada incluida.</span></div>
    </Panel></>}
    {selected && <HarvestDetail record={selected} cycle={selected.cropCycleId ? cycleById.get(selected.cropCycleId) : undefined} location={locationLabel(selected)} cycles={cycleById} locationLabel={locationLabel} onClose={() => setSelected(null)} onEdit={cyclesError ? undefined : () => openEdit(selected)} />}
    {form && <HarvestForm record={form === 'new' ? undefined : form} data={data} cycles={cycles} busy={busy} onClose={() => !busy && setForm(null)} onSave={saveRecord} />}
  </>;
}

function HarvestDetail({ record, cycle, location, cycles, locationLabel, onClose, onEdit }: { record: ProductionRecord; cycle?: Cycle; location: string; cycles: Map<number, Cycle>; locationLabel: (record: HarvestSnapshot) => string; onClose: () => void; onEdit?: () => void }) {
  const unitLabel = productionUnits.find(unit => unit.value === record.yieldUnit)?.label ?? record.yieldUnit;
  const qualityLabel = qualityGrades.find(grade => grade.value === record.qualityGrade)?.label ?? record.qualityGrade;
  const cycleLabel = cycle?.code ?? (record.cropCycleId ? `Ciclo #${record.cropCycleId}` : 'Sin ciclo');
  return <Modal title="Detalle de cosecha" onClose={onClose} wide>
    <div className="production-detail">
      <div className="activity-detail-intro"><span className="stat-icon gold"><Wheat size={25} /></span><div>
        <h3>{record.crop ?? 'Cosecha registrada'}{record.variety ? ` · ${record.variety}` : ''}</h3><p>{location}</p>
      </div></div>
      <section className="activity-detail-section">
        <div className="panel-heading"><h3>Ubicación y fechas</h3></div>
        <dl className="detail-list">
          <div><dt>Ciclo de cultivo</dt><dd>{cycleLabel}</dd></div>
          <div><dt>Área cosechada</dt><dd>{record.harvestedAreaHa == null ? 'Sin dato' : `${number(record.harvestedAreaHa, 2)} ha`}</dd></div>
          <div><dt>Fecha de cosecha</dt><dd>{record.actualHarvestDate ? new Date(`${record.actualHarvestDate}T12:00:00`).toLocaleDateString('es-CO') : 'Sin fecha'}</dd></div>
          <div><dt>Fecha y hora del registro</dt><dd>{new Date(record.recordedAt).toLocaleString('es-CO')}</dd></div>
        </dl>
      </section>
      <section className="activity-detail-section">
        <div className="panel-heading"><h3>Producción y calidad</h3></div>
        <dl className="detail-list">
          <div><dt>Cantidad cosechada</dt><dd>{number(record.harvestedQuantity)} {unitLabel}</dd></div>
          <div><dt>Rendimiento estimado</dt><dd>{record.estimatedYield == null ? 'Sin dato' : `${number(record.estimatedYield)} ${record.yieldUnit ?? ''}`}</dd></div>
          <div><dt>Calidad o grado</dt><dd>{qualityLabel}</dd></div>
          <div><dt>Cantidad rechazada</dt><dd>{number(record.rejectedQuantity ?? 0)} {unitLabel}</dd></div>
          {record.rejectedReason && <div><dt>Motivo del rechazo</dt><dd>{record.rejectedReason}</dd></div>}
        </dl>
      </section>
      <section className="activity-detail-section"><div className="panel-heading"><h3>Notas de cosecha</h3></div><p className="activity-detail-note">{record.notes || 'No se registraron notas.'}</p></section>
      <HarvestCorrections record={record} cycles={cycles} locationLabel={locationLabel} />
      <div className="form-actions">
        <button type="button" className="button secondary" onClick={onClose}>Cerrar</button>
        {onEdit && <button type="button" className="button" onClick={onEdit}><Pencil size={15} />Editar cosecha</button>}
      </div>
    </div>
  </Modal>;
}

function dateTimeLocalValue(value: string) {
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return '';
  return `${localDate(date)}T${String(date.getHours()).padStart(2, '0')}:${String(date.getMinutes()).padStart(2, '0')}`;
}

function HarvestForm({ record, data, cycles, busy, onClose, onSave }: { record?: ProductionRecord; data: ReturnType<typeof useApp>['data']; cycles: Cycle[]; busy: boolean; onClose: () => void; onSave: (payload: Record<string, unknown>, recordId?: number) => Promise<void> }) {
  const initialRow = record?.rowId ? data.rows.find(row => row.id === record.rowId) : undefined;
  const initialBlock = record?.blockId ? data.blocks.find(block => block.id === record.blockId) : initialRow?.block;
  const initialFieldId = record?.fieldId ?? initialBlock?.field.id ?? initialRow?.block.field.id ?? data.fields[0]?.id ?? 0;
  const [locationType, setLocationType] = useState<HarvestLocation>(record?.rowId ? 'row' : record?.blockId ? 'block' : 'field');
  const [fieldId, setFieldId] = useState(initialFieldId);
  const [blockId, setBlockId] = useState(record?.blockId ?? initialRow?.block.id ?? 0);
  const [rowId, setRowId] = useState(record?.rowId ?? 0);
  const [cycleId, setCycleId] = useState(record?.cropCycleId ?? 0);
  const [error, setError] = useState('');
  const firstFieldId = data.fields[0]?.id ?? 0;
  const fields = data.fields;
  const blocks = data.blocks.filter(block => block.field.id === fieldId);
  const rows = data.rows.filter(row => row.block.field.id === fieldId && (!blockId || row.block.id === blockId));
  const selectedBlock = data.blocks.find(block => block.id === blockId);
  const selectedRow = data.rows.find(row => row.id === rowId);
  const selectedCycle = cycles.find(cycle => cycle.id === cycleId);
  const availableCycles = cycles.filter(cycle => {
    if (locationType === 'field') return cycle.blockId && data.blocks.some(block => block.id === cycle.blockId && block.field.id === fieldId);
    if (locationType === 'row') return cycle.blockId === (selectedRow?.block.id ?? blockId);
    return cycle.blockId === blockId;
  });
  const defaultArea = locationType === 'field' ? fields.find(field => field.id === fieldId)?.areaHa : selectedBlock?.areaHa;

  useEffect(() => { if (!fieldId && firstFieldId) setFieldId(firstFieldId); }, [fieldId, firstFieldId]);
  useEffect(() => { if (locationType === 'block' && !blockId && blocks[0]) setBlockId(blocks[0].id); }, [blockId, blocks, locationType]);
  useEffect(() => { if (locationType === 'row' && !rowId && rows[0]) setRowId(rows[0].id); }, [locationType, rowId, rows]);
  useEffect(() => { if (!availableCycles.some(cycle => cycle.id === cycleId)) setCycleId(availableCycles[0]?.id ?? 0); }, [availableCycles, cycleId]);

  function changeLocationType(value: HarvestLocation) {
    setLocationType(value); setCycleId(0); setRowId(0); if (value === 'field') setBlockId(0); else if (!blockId && blocks[0]) setBlockId(blocks[0].id);
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    const rejectedQuantity = Number(form.get('rejectedQuantity') || 0);
    const rejectedReason = String(form.get('rejectedReason') || '').trim();
    if (!cycleId) { setError('Selecciona el ciclo de cultivo para conservar el historial productivo.'); return; }
    if (rejectedQuantity > 0 && !rejectedReason) { setError('Indica el motivo de la cantidad rechazada.'); return; }
    const correctionReason = String(form.get('correctionReason') || '').trim();
    if (record && !correctionReason) { setError('Indica el motivo de la corrección.'); return; }
    const recordedAtInput = String(form.get('recordedAt'));
    // The input has no seconds, so an untouched date keeps the saved instant.
    const keepsRecordedAt = record && recordedAtInput === dateTimeLocalValue(record.recordedAt);
    const recordedAt = new Date(recordedAtInput);
    if (Number.isNaN(recordedAt.getTime())) { setError('Indica una fecha y hora válida.'); return; }
    const locationBlockId = locationType === 'field' ? undefined : locationType === 'row' ? selectedRow?.block.id : blockId;
    const payload: Record<string, unknown> = {
      recordType: 'HARVEST', fieldId, blockId: locationBlockId, rowId: locationType === 'row' ? rowId : undefined,
      cropCycleId: cycleId, recordedAt: keepsRecordedAt ? record.recordedAt : recordedAt.toISOString(), actualHarvestDate: String(form.get('actualHarvestDate')),
      expectedHarvestDate: selectedCycle?.expectedHarvestOn || undefined, crop: selectedCycle?.crop, variety: selectedCycle?.variety,
      growthStage: 'HARVEST', harvestedAreaHa: Number(form.get('harvestedAreaHa')), estimatedYield: Number(form.get('estimatedYield')),
      harvestedQuantity: Number(form.get('harvestedQuantity')), yieldUnit: String(form.get('yieldUnit')), qualityGrade: String(form.get('qualityGrade')),
      rejectedQuantity, rejectedReason: rejectedReason || undefined, notes: String(form.get('notes') || '').trim() || undefined,
      version: record?.version, correctionReason: record ? correctionReason : undefined,
    };
    setError(''); await onSave(payload, record?.id);
  }

  // Older rows can hold 'CAJAS' or 'b'. Without a matching option, the select would silently change them.
  const savedUnit = record?.yieldUnit?.trim().toLowerCase();
  const savedQuality = record?.qualityGrade?.trim().toUpperCase();
  const now = new Date();
  const defaultDateTime = `${localDate(now)}T${String(now.getHours()).padStart(2, '0')}:${String(now.getMinutes()).padStart(2, '0')}`;
  return <Modal title={record ? 'Editar cosecha' : 'Registrar cosecha'} onClose={onClose} wide>
    <form className="form-stack" onSubmit={submit}>
      <fieldset className="record-form-section form-grid">
        <legend>Ubicación y ciclo</legend>
        <label>Registrar en<select value={locationType} onChange={event => changeLocationType(event.target.value as HarvestLocation)}><option value="field">Campo</option><option value="block">Bloque</option><option value="row">Fila</option></select></label>
        <label>Campo<select value={fieldId} onChange={event => { setFieldId(Number(event.target.value)); setBlockId(0); setRowId(0); setCycleId(0); }} required>
          {fields.map(field => <option key={field.id} value={field.id}>{field.name} · {field.areaHa ?? '—'} ha</option>)}
        </select></label>
        {locationType !== 'field' && <label>Bloque<select value={blockId} onChange={event => { setBlockId(Number(event.target.value)); setRowId(0); setCycleId(0); }} required>
          <option value="">Seleccionar bloque</option>{blocks.map(block => <option key={block.id} value={block.id}>{block.code} · {block.areaHa ?? '—'} ha</option>)}
        </select></label>}
        {locationType === 'row' && <label>Fila<select value={rowId} onChange={event => { setRowId(Number(event.target.value)); setCycleId(0); }} required>
          <option value="">Seleccionar fila</option>{rows.map(row => <option key={row.id} value={row.id}>{row.rowCode}</option>)}
        </select></label>}
        <label className="full-span">Ciclo de cultivo<select value={cycleId} onChange={event => setCycleId(Number(event.target.value))} required>
          <option value="">Seleccionar ciclo</option>{availableCycles.map(cycle => <option key={cycle.id} value={cycle.id}>{cycle.code} · {cycle.crop}{cycle.variety ? ` · ${cycle.variety}` : ''}</option>)}
        </select>{!availableCycles.length && <small>Crea un ciclo en Siembra y ciclos para registrar la cosecha en esta ubicación.</small>}</label>
        <label>Fecha de cosecha<input name="actualHarvestDate" type="date" max={farmDay()} defaultValue={record?.actualHarvestDate ?? farmDay()} required /></label>
        <label>Fecha y hora del registro<input name="recordedAt" type="datetime-local" defaultValue={record ? dateTimeLocalValue(record.recordedAt) : defaultDateTime} required /></label>
      </fieldset>
      <fieldset className="record-form-section form-grid">
        <legend>Producción y calidad</legend>
        <label>Área cosechada (ha)<input name="harvestedAreaHa" type="number" min="0.001" step="0.001" defaultValue={record?.harvestedAreaHa ?? defaultArea ?? ''} required /></label>
        <label>Unidad<select name="yieldUnit" defaultValue={savedUnit || 'kg'} required>{productionUnits.map(unit => <option key={unit.value} value={unit.value}>{unit.label}</option>)}</select></label>
        <label>Rendimiento estimado<input name="estimatedYield" type="number" min="0" step="0.001" defaultValue={record?.estimatedYield ?? ''} required /></label>
        <label>Cantidad cosechada<input name="harvestedQuantity" type="number" min="0" step="0.001" defaultValue={record?.harvestedQuantity ?? ''} required /></label>
        <label>Calidad o grado<select name="qualityGrade" defaultValue={savedQuality || 'A'} required>{qualityGrades.map(grade => <option key={grade.value} value={grade.value}>{grade.label}</option>)}</select></label>
        <label>Cantidad rechazada o dañada<input name="rejectedQuantity" type="number" min="0" step="0.001" defaultValue={record?.rejectedQuantity ?? 0} /></label>
        <label className="full-span">Motivo del rechazo<input name="rejectedReason" maxLength={1000} placeholder="Obligatorio si hay rechazo" defaultValue={record?.rejectedReason ?? ''} /></label>
        <label className="full-span">Notas de cosecha<textarea name="notes" maxLength={4000} placeholder="Novedades, condiciones del corte o instrucciones de calidad." defaultValue={record?.notes ?? ''} /></label>
        {record && <label className="full-span">Motivo de la corrección<textarea name="correctionReason" required maxLength={1000} placeholder="Queda en el historial con tu nombre y los valores anteriores." /></label>}
      </fieldset>
      {error && <p className="form-error" role="alert">{error}</p>}
      <div className="form-actions">
        <button type="button" className="button secondary" disabled={busy} onClick={onClose}>Cancelar</button>
        <button className="button" disabled={busy || !availableCycles.length}>{busy ? 'Guardando…' : record ? 'Guardar cambios' : 'Guardar cosecha'}</button>
      </div>
    </form>
  </Modal>;
}
