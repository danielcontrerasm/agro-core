import { useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { Plus } from 'lucide-react';
import { useApp } from '../context';
import { ApiError } from '../lib/api';
import { number } from '../lib/domain';
import { checkMeasurement, demoMeasurement, measurableArea, measurementsApi, observationUnits } from '../lib/inspection-measurements';
import type { InspectionMeasurement, NewMeasurement, ObservationUnit } from '../lib/inspection-measurements';
import type { Inspection } from '../lib/inspections';

function amounts({ unit, observedAmount, evaluatedAmount, pendingTraps }: InspectionMeasurement) {
  const format = (value: number | null) => value == null ? 'sin dato' : number(value, 6);
  const labels = observationUnits[unit];
  return [`${labels.observed}: ${format(observedAmount)}`, `${labels.evaluated}: ${format(evaluatedAmount)}`,
    ...(pendingTraps == null ? [] : [`Trampas sin revisión: ${number(pendingTraps)}`])].join(' · ');
}

export default function InspectionMeasurements({ inspection, disabled, onSaved, onBusyChange }: {
  inspection: Inspection; disabled: boolean; onSaved: (inspection: Inspection) => void; onBusyChange: (busy: boolean) => void;
}) {
  const { data, mode, profile } = useApp();
  const live = mode === 'live';
  const [saved, setSaved] = useState<InspectionMeasurement[]>([]);
  const [loading, setLoading] = useState(live);
  const [loadError, setLoadError] = useState(false);
  const [reload, setReload] = useState(0);
  const [open, setOpen] = useState(false);
  const [unit, setUnit] = useState<ObservationUnit>('LEAVES');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    if (!live) return;
    let active = true;
    setLoading(true); setLoadError(false);
    measurementsApi.list(inspection.id).then(items => { if (active) setSaved(items); })
      .catch(() => { if (active) setLoadError(true); })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [live, inspection.id, reload]);

  const measurements = live ? saved : inspection.measurements ?? [];
  const writable = !inspection.canceledAt && !loading && !loadError;
  const labels = observationUnits[unit];
  const step = unit === 'AREA' ? '0.000001' : '1';
  const knownArea = unit === 'AREA' && inspection.affectedAreaHa != null ? measurableArea(inspection.affectedAreaHa) : null;
  const blockArea = unit === 'AREA' ? data.blocks.find(block => block.id === inspection.blockId)?.areaHa : null;

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (saving || disabled || !writable) return;
    const fields = new FormData(event.currentTarget);
    const amount = (name: string) => {
      const text = String(fields.get(name) ?? '').trim();
      return text === '' ? null : Number(text);
    };
    const input: NewMeasurement = {
      unit, observedAmount: amount('observedAmount'), evaluatedAmount: amount('evaluatedAmount'),
      pendingTraps: unit === 'TRAPS' ? amount('pendingTraps') : null, method: String(fields.get('method')).trim(),
    };
    setError(''); setSaving(true); onBusyChange(true);
    try {
      if (!input.method) throw new Error('Indica el método de evaluación.');
      checkMeasurement(input);
      if (live) {
        const measurement = await measurementsApi.record(inspection.id, input);
        setSaved(previous => [...previous.filter(item => item.id !== measurement.id), measurement]);
      } else {
        onSaved({ ...inspection, measurements: [...measurements, demoMeasurement(inspection, input, profile.user)] });
      }
      setOpen(false);
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : 'No se pudo guardar la medición.');
      if (live && failure instanceof ApiError && failure.status === 409) {
        // Show the measurement that another person recorded first. The amounts typed here stay in the form.
        await measurementsApi.list(inspection.id).then(setSaved).catch(() => undefined);
      }
    } finally { setSaving(false); onBusyChange(false); }
  }

  return <section className="inspection-detail-section" aria-label="Mediciones por unidad de observación">
    <div className="inspection-section-heading">
      <h3>Mediciones por unidad de observación</h3>
      {writable && !open && <button type="button" className="button secondary" disabled={disabled}
        onClick={() => { setError(''); setOpen(true); }}><Plus size={16} />Registrar medición</button>}
    </div>
    <p className="inspection-empty-copy">La incidencia por plantas está en el resumen. Registra aquí hojas, trampas o área evaluada.</p>
    {open && writable && <form className="inspection-form-grid inspection-action-form" aria-label="Registrar medición" onSubmit={submit}>
      <label>Unidad de observación<select value={unit} onChange={event => setUnit(event.target.value as ObservationUnit)}>
        {Object.entries(observationUnits).map(([value, option]) => <option key={value} value={value}>{option.title}</option>)}
      </select></label>
      <label key={`${unit}-observed`}>{labels.observed}<input name="observedAmount" type="number" min="0" max="9999999999" step={step}
        required={unit !== 'TRAPS'} readOnly={knownArea != null} defaultValue={knownArea ?? undefined} /></label>
      <label key={`${unit}-evaluated`}>{labels.evaluated}<input name="evaluatedAmount" type="number" min={step}
        max={blockArea != null ? measurableArea(blockArea) : 9999999999} step={step} /></label>
      {unit === 'TRAPS' && <label>Trampas sin revisión<input name="pendingTraps" type="number" min="0" max="2147483647" step="1" /></label>}
      <label>Método de evaluación<input name="method" required maxLength={250} /></label>
      <small className="muted inspection-full-row">Si no indicas {labels.evaluated.toLowerCase()}, la medición queda sin evaluación.</small>
      {error && <p className="form-error inspection-full-row" role="alert">{error}</p>}
      <div className="form-actions inspection-full-row">
        <button type="button" className="button secondary" disabled={saving} onClick={() => setOpen(false)}>Cancelar</button>
        <button className="button" disabled={disabled || saving}>{saving ? 'Guardando…' : 'Guardar medición'}</button>
      </div>
    </form>}
    {loading && <p role="status">Cargando mediciones…</p>}
    {loadError && <p className="form-error" role="alert">No se pudieron cargar las mediciones.{' '}
      <button type="button" className="text-button" onClick={() => setReload(value => value + 1)}>Reintentar</button></p>}
    {!loading && !loadError && !measurements.length && <p className="inspection-empty-copy">Sin mediciones registradas.</p>}
    {!loadError && measurements.map(item => <article className="inspection-treatment" key={item.id}>
      <div><strong>{observationUnits[item.unit].title}</strong>
        <span>{item.value == null ? 'Sin evaluación' : `${number(item.value, 2)} ${observationUnits[item.unit].value}`}</span></div>
      <p>{amounts(item)}</p>
      <p>Método: {item.method}</p>
      <small>{new Date(item.measuredAt).toLocaleString('es-CO')} · {item.authorName}</small>
    </article>)}
  </section>;
}
