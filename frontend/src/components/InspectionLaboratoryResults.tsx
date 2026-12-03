import { useEffect, useRef, useState } from 'react';
import type { FormEvent } from 'react';
import { Plus } from 'lucide-react';
import { farmDateTimeInput } from '../lib/farm-business-date';
import { useApp } from '../context';
import type { Inspection } from '../lib/inspections';
import { laboratoryOutcomes, laboratoryResultsApi } from '../lib/laboratory-results';
import type { LaboratoryOutcome, LaboratoryResult, LaboratoryResultInput } from '../lib/laboratory-results';
import type { InspectionSample } from '../lib/inspection-samples';
import LaboratoryReportFile from './LaboratoryReportFile';
import { Badge } from './ui';

const formatDay = (date: string) => new Date(`${date}T00:00:00`).toLocaleDateString('es-CO', {
  day: 'numeric', month: 'short', year: 'numeric',
});

export default function InspectionLaboratoryResults({ inspection, related, sample, disabled, onSaved, onBusyChange, revision, onChange }: {
  inspection: Inspection;
  related: Inspection[];
  sample?: InspectionSample;
  disabled: boolean;
  onSaved: (inspection: Inspection) => void;
  onBusyChange: (busy: boolean) => void;
  revision: number;
  onChange: () => void;
}) {
  const { mode, role, profile } = useApp();
  const live = mode === 'live';
  const [visitResults, setVisitResults] = useState<LaboratoryResult[]>([]);
  const [sampleResults, setSampleResults] = useState<LaboratoryResult[]>([]);
  const [loading, setLoading] = useState(live);
  const [loadError, setLoadError] = useState(false);
  const [reload, setReload] = useState(0);
  const [requestId, setRequestId] = useState<string>();
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');
  const firstField = useRef<HTMLInputElement>(null);
  const sampleId = sample?.id;

  useEffect(() => {
    if (!live) return;
    let active = true;
    setLoading(true); setLoadError(false);
    Promise.all([laboratoryResultsApi.list(inspection.id),
      sampleId == null ? Promise.resolve([]) : laboratoryResultsApi.forSample(inspection.id, sampleId)])
      .then(([visit, linked]) => { if (active) { setVisitResults(visit); setSampleResults(linked); } })
      .catch(() => { if (active) setLoadError(true); })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [live, inspection.id, sampleId, revision, reload]);

  useEffect(() => {
    if (requestId) firstField.current?.focus();
  }, [requestId]);

  const unlinked = (live ? visitResults : inspection.laboratoryResults ?? []).filter(result => result.sampleId == null);
  const records = sample ? (live ? sampleResults : related.filter(visit => visit.farmId === inspection.farmId)
    .flatMap(visit => visit.laboratoryResults ?? []).filter(result => result.sampleId === sample.id)
    .sort((a, b) => b.resultOn.localeCompare(a.resultOn) || b.id - a.id)) : unlinked;
  const writable = !inspection.canceledAt && !!role && role !== 'WORKER' && !loading && !loadError;
  const today = sample ? farmDateTimeInput().slice(0, 10) : new Date().toISOString().slice(0, 10);
  const collectedDay = sample && farmDateTimeInput(new Date(sample.collectedAt)).slice(0, 10);
  const receipt = sample?.events.find(event => event.type === 'RECEIVED');
  const receivedDay = receipt && farmDateTimeInput(new Date(receipt.occurredAt)).slice(0, 10);
  const canRecord = writable && (!sample || !!receivedDay);
  const candidates = sample && receivedDay && writable ? unlinked.filter(result =>
    result.sampleReference === sample.reference && result.sampledOn === collectedDay && result.resultOn >= receivedDay) : [];
  const actionTitle = sample ? 'Registrar resultado de la muestra' : 'Registrar resultado de laboratorio';

  function storeResult(result: LaboratoryResult) {
    if (!live) {
      const next = [result, ...(inspection.laboratoryResults ?? []).filter(item => item.id !== result.id)]
        .sort((a, b) => b.resultOn.localeCompare(a.resultOn) || b.id - a.id);
      onSaved({ ...inspection, laboratoryResults: next });
    }
    onChange();
  }

  async function link(result: LaboratoryResult) {
    if (!sample || !canRecord || disabled || saving) return;
    setSaving(true); onBusyChange(true); setError('');
    try { storeResult(live ? await laboratoryResultsApi.linkSample(result, sample.id) : { ...result, sampleId: sample.id }); }
    catch (reason) { setError(reason instanceof Error ? reason.message : 'No se pudo vincular el resultado.'); }
    finally { setSaving(false); onBusyChange(false); }
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!requestId || disabled || saving || !canRecord) return;
    const fields = new FormData(event.currentTarget);
    const text = (name: string) => String(fields.get(name) ?? '').trim();
    const payload: LaboratoryResultInput = {
      sampleReference: sample?.reference ?? text('sampleReference'),
      laboratory: text('laboratory'),
      sampledOn: collectedDay ?? text('sampledOn'),
      resultOn: text('resultOn'), outcome: text('outcome') as LaboratoryOutcome,
      notes: text('notes') || undefined, reportReference: text('reportReference') || undefined,
    };
    if (!payload.sampleReference || !payload.laboratory) {
      setError('Indica la referencia de la muestra y el laboratorio.'); return;
    }
    if (!payload.sampledOn || !payload.resultOn || payload.resultOn < (receivedDay ?? payload.sampledOn) || payload.resultOn > today) {
      setError(receivedDay ? 'La fecha del resultado debe estar entre la recepción y hoy.' :
        'La fecha del resultado debe estar entre la toma de la muestra y hoy.'); return;
    }
    setError(''); setSaving(true); onBusyChange(true);
    try {
      let saved: LaboratoryResult;
      if (!live) {
        saved = { ...payload, id: Date.now(), inspectionId: inspection.id, sampleId, createdByUserId: profile.user.id,
          createdByName: profile.user.name, createdAt: new Date().toISOString() };
      } else if (sample) {
        const { laboratory, resultOn, outcome, notes, reportReference } = payload;
        saved = await laboratoryResultsApi.recordForSample(inspection.id, sample.id, { laboratory, resultOn, outcome, notes, reportReference, requestId });
      } else {
        saved = await laboratoryResultsApi.record(inspection.id, { ...payload, requestId });
      }
      storeResult(saved); setRequestId(undefined);
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : 'No se pudo guardar el resultado.');
    } finally { setSaving(false); onBusyChange(false); }
  }

  return <section className="inspection-detail-section" aria-label={sample ? 'Resultados de la muestra' : 'Resultados de laboratorio'}>
    <div className="inspection-section-heading">
      <h3>{sample ? 'Resultados de la muestra' : 'Resultados de laboratorio'}</h3>
      {canRecord && !requestId && <button type="button" className="button secondary" disabled={disabled}
        onClick={() => { setError(''); setRequestId(crypto.randomUUID()); }}><Plus size={16} />{actionTitle}</button>}
    </div>
    {!sample && <p className="inspection-empty-copy">Resultados de esta visita sin cadena de custodia. Para registrar un resultado con custodia, selecciona la muestra del foco.</p>}
    {sample && !receivedDay && <p>Registra la recepción en laboratorio para añadir el resultado.</p>}
    {candidates.map(result => <button type="button" key={result.id} className="button secondary" disabled={disabled || saving}
      onClick={() => link(result)}>Vincular resultado de esta visita · {result.laboratory} · {formatDay(result.resultOn)}</button>)}
    {error && !requestId && <p role="alert" className="form-error">{error}</p>}
    {canRecord && requestId && <form className="inspection-form-grid inspection-action-form" aria-label={actionTitle} onSubmit={submit}>
      {!sample && <label>Referencia de la muestra<input ref={firstField} name="sampleReference" maxLength={120} required /></label>}
      <label>Laboratorio<input ref={sample ? firstField : undefined} name="laboratory" maxLength={200} required /></label>
      {!sample && <label>Fecha de toma de muestra<input name="sampledOn" type="date" max={today} defaultValue={inspection.inspectedAt.slice(0, 10)} required /></label>}
      <label>Fecha del resultado<input name="resultOn" type="date" max={today} defaultValue={today} required /></label>
      <label>Resultado informado<select name="outcome" defaultValue="" required>
        <option value="" disabled>Selecciona un resultado</option>
        {Object.entries(laboratoryOutcomes).map(([outcome, label]) => <option key={outcome} value={outcome}>{label}</option>)}
      </select></label>
      <label>Referencia del informe (opcional)<input name="reportReference" maxLength={1024} /></label>
      <label className="inspection-full-row">Notas del resultado (opcional)<textarea name="notes" maxLength={4000} /></label>
      {error && <p className="form-error inspection-full-row" role="alert">{error}</p>}
      <div className="form-actions inspection-full-row">
        <button type="button" className="button secondary" disabled={disabled || saving}
          onClick={() => { setError(''); setRequestId(undefined); }}>Cancelar</button>
        <button type="submit" className="button" disabled={disabled || saving}>{saving ? 'Guardando…' : 'Guardar resultado'}</button>
      </div>
    </form>}
    {loading && <p role="status">Cargando resultados de laboratorio…</p>}
    {loadError && <p role="alert" className="form-error">No se pudieron cargar los resultados.{' '}
      <button type="button" className="text-button" onClick={() => setReload(value => value + 1)}>Reintentar</button>
    </p>}
    {!loading && !loadError && !records.length && <p className="inspection-empty-copy">Sin resultados de laboratorio registrados.</p>}
    {!loading && !loadError && records.map(result => <article className="inspection-treatment" key={result.id}>
      <div>
        <strong>{result.sampleReference}</strong>
        <Badge tone={result.outcome === 'CONFIRMED' ? 'red' : result.outcome === 'INCONCLUSIVE' ? 'gold' : 'neutral'}>
          {laboratoryOutcomes[result.outcome]}
        </Badge>
      </div>
      <dl className="inspection-detail-copy">
        {sample && <div><dt>Visita del resultado</dt><dd>Inspección #{result.inspectionId}</dd></div>}
        <div><dt>Laboratorio</dt><dd>{result.laboratory}</dd></div>
        <div><dt>Toma de muestra</dt><dd><time dateTime={result.sampledOn}>{formatDay(result.sampledOn)}</time></dd></div>
        <div><dt>Fecha del resultado</dt><dd><time dateTime={result.resultOn}>{formatDay(result.resultOn)}</time></dd></div>
        {result.reportReference && <div><dt>Informe</dt><dd>{result.reportReference}</dd></div>}
        {result.notes && <div><dt>Notas</dt><dd>{result.notes}</dd></div>}
      </dl>
      <small>Registrado por {result.createdByName} · <time dateTime={result.createdAt}>{new Date(result.createdAt).toLocaleString('es-CO')}</time></small>
      <LaboratoryReportFile result={result} writable={writable && !related.find(visit => visit.id === result.inspectionId)?.canceledAt}
        disabled={disabled || saving} onBusyChange={onBusyChange} />
    </article>)}
  </section>;
}
