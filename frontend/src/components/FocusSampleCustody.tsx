import { useEffect, useRef, useState } from 'react';
import type { FormEvent, ReactNode } from 'react';
import { Plus } from 'lucide-react';
import { useApp } from '../context';
import { ApiError } from '../lib/api';
import { demoFocusId } from '../lib/inspection-focus';
import { farmBusinessTimeZone, farmDateTimeInput, farmInputInstant } from '../lib/farm-business-date';
import type { Inspection } from '../lib/inspections';
import {
  allowedCustodyEvents, collectDemoSample, custodyEventLabels, demoSamplesForFocus,
  inspectionSamplesApi, recordDemoCustodyEvent, sampleStatusLabels,
} from '../lib/inspection-samples';
import type { CustodyEventType, InspectionSample } from '../lib/inspection-samples';

function stamp(instant: string) {
  return <time dateTime={instant}>{new Date(instant).toLocaleString('es-CO', {
    timeZone: farmBusinessTimeZone, dateStyle: 'medium', timeStyle: 'short',
  })}</time>;
}

function chain(sample: InspectionSample) {
  return <ol className="inspection-custody-chain" aria-label="Cadena de custodia">
    <li><strong>Toma de muestra</strong> · {stamp(sample.collectedAt)}
      <p>Responsable de toma · {sample.collectedBy}</p>
      <small>Inspección #{sample.inspectionId} · Registrada por {sample.recordedByName} · {stamp(sample.recordedAt)}</small>
    </li>
    {sample.events.map(event => <li key={event.id}><strong>{custodyEventLabels[event.type]}</strong> · {stamp(event.occurredAt)}
      <p>Entrega · {event.sender} <br />Recibe · {event.recipient}</p>
      {event.notes && <p>{event.notes}</p>}
      <small>Inspección #{event.inspectionId} · Registrada por {event.recordedByName} · {stamp(event.recordedAt)}</small>
    </li>)}
  </ol>;
}

type CustodyForm = { kind: 'collect' } | { kind: 'event'; sample: InspectionSample };

export default function FocusSampleCustody({ inspection, related, disabled, onBusyChange, renderSampleResults, onCollected }: {
  inspection: Inspection; related: Inspection[]; disabled: boolean; onBusyChange: (busy: boolean) => void;
  renderSampleResults: (sample: InspectionSample) => ReactNode;
  onCollected: () => void;
}) {
  const { mode, profile, role } = useApp();
  const live = mode === 'live';
  const focusId = live ? 0 : demoFocusId(inspection, related);
  const [samples, setSamples] = useState<InspectionSample[]>([]);
  const [selectedId, setSelectedId] = useState<number>();
  const [editor, setEditor] = useState<CustodyForm>();
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState('');
  const [retry, setRetry] = useState(0);
  const [error, setError] = useState('');
  const [saving, setSaving] = useState(false);
  const attempt = useRef<{ body: string; id: string } | undefined>(undefined);
  const form = useRef<HTMLFormElement>(null);

  useEffect(() => {
    let active = true;
    setLoading(true); setLoadError('');
    const load = live ? inspectionSamplesApi.list(inspection.id) : Promise.resolve(demoSamplesForFocus(inspection.farmId, focusId));
    load.then(rows => { if (active) setSamples(rows); })
      .catch(failure => { if (active) setLoadError(failure instanceof Error ? failure.message : 'No se pudieron cargar las muestras.'); })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [inspection.id, inspection.farmId, focusId, live, retry]);
  useEffect(() => {
    if (editor) form.current?.querySelector<HTMLElement>('input, select')?.focus();
  }, [editor]);

  const selected = samples.find(s => s.id === selectedId) ?? samples[0];
  const writable = !!role && !inspection.canceledAt && !loading && !loadError;
  function open(form?: CustodyForm) { setError(''); setEditor(form); attempt.current = undefined; }
  function requestId(payload: unknown) {
    const body = JSON.stringify(payload);
    if (attempt.current?.body !== body) attempt.current = { body, id: crypto.randomUUID() };
    return attempt.current.id;
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!editor || !writable || saving || disabled) return;
    const fields = new FormData(event.currentTarget);
    const text = (key: string) => String(fields.get(key) ?? '').trim();
    setError('');
    setSaving(true); onBusyChange(true);
    try {
      let saved: InspectionSample;
      if (editor.kind === 'collect') {
        const collection = {
          reference: text('reference'), matrix: text('matrix'), origin: text('origin'),
          collectedAt: farmInputInstant(text('collectedAt')), collectedBy: text('collectedBy'),
        };
        if (!collection.reference || !collection.matrix || !collection.origin || !collection.collectedBy) {
          throw new Error('Completa la referencia, la matriz, el origen y el responsable de la toma.');
        }
        if (Date.parse(collection.collectedAt) > Date.now()) throw new Error('La toma debe ocurrir como máximo en la fecha y hora actuales.');
        saved = live ? await inspectionSamplesApi.collect(inspection.id, collection, requestId(collection))
          : await collectDemoSample(inspection, focusId, collection, profile.user);
        onCollected();
      } else {
        const { sample } = editor;
        const transfer = {
          type: text('type') as CustodyEventType, recipient: text('recipient'), occurredAt: farmInputInstant(text('occurredAt')),
          notes: text('notes') || null,
        };
        const previous = sample.events.at(-1)?.occurredAt ?? sample.collectedAt;
        if (!transfer.recipient) throw new Error('Indica quién recibe la muestra.');
        if (Date.parse(transfer.occurredAt) < Date.parse(previous) || Date.parse(transfer.occurredAt) > Date.now()) {
          throw new Error('La fecha del movimiento debe estar entre el último registro de custodia y la hora actual.');
        }
        saved = live ? await inspectionSamplesApi.recordEvent(inspection.id, sample, transfer, requestId(transfer))
          : await recordDemoCustodyEvent(inspection, sample, transfer, profile.user);
      }
      setSamples(current => [saved, ...current.filter(s => s.id !== saved.id)]);
      setSelectedId(saved.id); setEditor(undefined);
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : 'No se pudo guardar el registro de custodia.');
      if (editor.kind === 'event' && failure instanceof ApiError && failure.status === 409) {
        setEditor(undefined);
        setRetry(value => value + 1);
      }
    } finally { setSaving(false); onBusyChange(false); }
  }

  return <section className="inspection-detail-section inspection-samples" aria-label="Muestras del foco">
    <div className="inspection-section-heading"><h3>Muestras del foco</h3>
      {writable && !editor && <button type="button" className="button secondary" disabled={disabled}
        onClick={() => open({ kind: 'collect' })}><Plus size={16} />Registrar muestra</button>}
    </div>
    {loading && <p role="status">Cargando muestras…</p>}
    {loadError && <p role="alert" className="form-error">{loadError} <button type="button" className="text-button" onClick={() => setRetry(n => n + 1)}>Reintentar</button></p>}
    {!loading && !loadError && !samples.length && !editor && <p className="inspection-empty-copy">Sin muestras registradas en este foco.</p>}
    {!loading && !loadError && selected && editor?.kind !== 'collect' && <>
      <label>Muestra del foco<select value={selected.id} disabled={!!editor || disabled}
        onChange={e => { setSelectedId(Number(e.target.value)); setError(''); }}>
        {samples.map(sample => <option key={sample.id} value={sample.id}>{sample.reference} · {sample.matrix}</option>)}
      </select></label>
      <dl className="inspection-detail-copy"><div><dt>Origen de la muestra</dt><dd>{selected.origin} · Inspección #{selected.inspectionId}</dd></div>
        <div><dt>Custodia actual</dt><dd>{sampleStatusLabels[selected.status]} · {selected.currentHolder}</dd></div></dl>
      {chain(selected)}
      {writable && !editor && selected.status !== 'RECEIVED' && <button type="button" className="button secondary"
        disabled={disabled} onClick={() => open({ kind: 'event', sample: selected })}>Registrar movimiento de custodia</button>}
    </>}
    {writable && editor && <form className="inspection-form-grid inspection-action-form" onSubmit={submit} ref={form}
      aria-label={editor.kind === 'collect' ? 'Toma de muestra' : 'Movimiento de custodia'}>
      {editor.kind === 'collect' ? <>
        <label>Referencia de la muestra<input required maxLength={120} name="reference" /></label>
        <label>Matriz de la muestra<input required maxLength={100} name="matrix" placeholder="Suelo, raíz, hoja…" /></label>
        <label>Origen de la muestra<input required maxLength={250} name="origin" placeholder="Ubicación de la toma en el bloque o surco" /></label>
        <label>Responsable de toma<input required maxLength={200} name="collectedBy" defaultValue={profile.user.name} /></label>
        <label>Fecha y hora de toma (Colombia)<input required type="datetime-local" name="collectedAt" defaultValue={farmDateTimeInput()} /></label>
      </> : <>
        <label>Tipo de movimiento<select name="type">
          {allowedCustodyEvents(editor.sample.status).map(type => <option key={type} value={type}>{custodyEventLabels[type]}</option>)}
        </select></label>
        <label>Quién recibe la muestra<input name="recipient" required maxLength={200} /></label>
        <label>Fecha y hora del movimiento (Colombia)<input required type="datetime-local" name="occurredAt" defaultValue={farmDateTimeInput()} /></label>
        <label className="inspection-full-row">Incidencias u observaciones (opcional)<textarea name="notes" maxLength={2000} /></label>
      </>}
      {error && <p role="alert" className="form-error inspection-full-row">{error}</p>}
      <div className="form-actions inspection-full-row"><button type="button" className="button secondary" disabled={saving || disabled} onClick={() => open()}>Cancelar</button>
        <button className="button" disabled={saving || disabled}>{saving ? 'Guardando…' : editor.kind === 'collect' ? 'Guardar muestra' : 'Guardar movimiento'}</button></div>
    </form>}
    {!editor && error && <p role="alert" className="form-error">{error}</p>}
    {!editor && !loading && !loadError && selected && renderSampleResults(selected)}
  </section>;
}
