import { useEffect, useRef, useState, type FormEvent } from 'react';
import { Plus } from 'lucide-react';
import { useApp } from '../context';
import { ApiError } from '../lib/api';
import { farmBusinessTimeZone, farmInputInstant } from '../lib/farm-business-date';
import { demoFocusId } from '../lib/inspection-focus';
import {
  allowedNoticeActions, canPrepareNotice, demoFocusNotices, demoNoticeEvidence, noticeActionLabels, noticeEventLabels,
  noticesApi, noticeStatusLabels, validateNoticeDraft, validateNoticeStep, writeDemoNotice,
  type FocusNotice, type NoticeAction, type NoticeDraft, type NoticeEvidence, type NoticeStep,
} from '../lib/inspection-notices';
import type { Inspection } from '../lib/inspections';
import { Badge } from './ui';

const formatTime = new Intl.DateTimeFormat('es-CO', { timeZone: farmBusinessTimeZone, dateStyle: 'medium', timeStyle: 'short' });
const time = (value: string) => <time dateTime={value}>{formatTime.format(new Date(value))}</time>;
const evidenceNames = { PHOTO: 'Foto', EVIDENCE: 'Referencia', LAB_RESULT: 'Resultado de laboratorio' };
const evidenceKey = (item: NoticeEvidence) => `${item.kind}:${item.sourceId}`;

function NoticeHistory({ notice }: { notice: FocusNotice }) {
  return <ol className="inspection-notice-history" aria-label="Historial del aviso">
    <li><strong>Borrador preparado</strong> · {time(notice.createdAt)}
      <small>{notice.createdByName} · Inspección #{notice.inspectionId}</small></li>
    {notice.events.map(event => <li key={event.id}>
      <strong>{noticeEventLabels[event.action]}</strong> · {time(event.occurredAt)}
      {event.reason && <p>{event.reason}</p>}
      {event.channel && <p>Canal de envío · {event.channel}</p>}
      {event.receiptReference && <p>Número de radicado · <strong>{event.receiptReference}</strong></p>}
      <small>{event.recordedByName} · Inspección #{event.inspectionId} · Registrado {time(event.recordedAt)}</small>
    </li>)}
  </ol>;
}

function StepFields({ action }: { action: NoticeAction }) {
  if (action === 'SEND' || action === 'ACKNOWLEDGE') return <>
    {action === 'SEND' && <p className="inspection-full-row">Registra aquí el envío que realizaste a la autoridad. Tu usuario quedará como responsable.</p>}
    {action === 'SEND' && <label>Canal de envío<input name="channel" required maxLength={150} /></label>}
    <label>{action === 'SEND' ? 'Número de radicado (opcional)' : 'Número de radicado'}
      <input name="receiptReference" required={action === 'ACKNOWLEDGE'} maxLength={250} /></label>
    <label>{action === 'SEND' ? 'Fecha y hora del envío (Colombia, opcional)' : 'Fecha y hora del acuse (Colombia, opcional)'}
      <input type="datetime-local" name="occurredAt" step="1" /></label>
    <p className="inspection-form-hint">Si dejas la fecha vacía, se usará la hora del registro.</p>
  </>;
  const label = action === 'CANCEL' ? 'Motivo de la cancelación' : action === 'AUTHORIZE' ? 'Observaciones de la autorización (opcional)' : 'Motivo de la evaluación';
  return <label className="inspection-full-row">{label}<textarea name="reason" required={action !== 'AUTHORIZE'} maxLength={2000} /></label>;
}

function parseStep(action: NoticeAction, fields: FormData): NoticeStep {
  const text = (key: string) => String(fields.get(key) ?? '').trim();
  if (action === 'SEND' || action === 'ACKNOWLEDGE') {
    return { action, channel: action === 'SEND' ? text('channel') : null, receiptReference: text('receiptReference') || null,
      occurredAt: text('occurredAt') ? farmInputInstant(text('occurredAt')) : null };
  }
  return { action, reason: text('reason') || null };
}

type Editor = { action: 'DRAFT' } | { action: NoticeAction; notice: FocusNotice };

export default function InspectionFocusNotices({ inspection, related, disabled, onBusyChange }: {
  inspection: Inspection; related: Inspection[]; disabled: boolean; onBusyChange: (value: boolean) => void;
}) {
  const { mode, role, profile, data } = useApp();
  const live = mode === 'live';
  const focusId = live ? 0 : demoFocusId(inspection, related);
  const [notices, setNotices] = useState<FocusNotice[]>();
  const [selectedId, setSelectedId] = useState<number>();
  const [editor, setEditor] = useState<Editor>();
  const [options, setOptions] = useState<NoticeEvidence[]>();
  const [loadError, setLoadError] = useState('');
  const [optionsError, setOptionsError] = useState('');
  const [error, setError] = useState('');
  const [saving, setSaving] = useState(false);
  const [reload, setReload] = useState(0);
  const [retryEvidence, setRetryEvidence] = useState(0);
  const attempt = useRef<{ body: string; id: string }>(undefined);
  const form = useRef<HTMLFormElement>(null);

  useEffect(() => {
    let active = true;
    setNotices(undefined); setLoadError('');
    const load = live ? noticesApi.list(inspection.id) : Promise.resolve(demoFocusNotices(inspection.farmId, focusId));
    load.then(rows => { if (active) setNotices(rows); })
      .catch(failure => { if (active) setLoadError(failure instanceof Error ? failure.message : 'No se pudieron consultar los avisos del foco.'); });
    return () => { active = false; };
  }, [live, inspection.id, inspection.farmId, focusId, reload]);

  useEffect(() => {
    if (editor?.action !== 'DRAFT') return;
    let active = true;
    setOptions(undefined); setOptionsError('');
    const load = live ? noticesApi.evidence(inspection.id) : demoNoticeEvidence(inspection, related);
    load.then(items => { if (active) setOptions(items); })
      .catch(failure => { if (active) setOptionsError(failure instanceof Error ? failure.message : 'No se pudieron cargar las evidencias del foco.'); });
    return () => { active = false; };
  }, [editor, inspection, related, retryEvidence, live]);
  useEffect(() => { if (editor) form.current?.querySelector<HTMLElement>('textarea, input')?.focus(); }, [editor]);

  const selected = notices?.find(item => item.id === selectedId) ?? notices?.[0];
  const writable = !!notices && !inspection.canceledAt;
  const actions = writable && selected ? allowedNoticeActions(role, selected.status) : [];
  const canPrepare = writable && canPrepareNotice(inspection);
  function location(blockId: number, rowId?: number | null) {
    const block = data.blocks.find(b => b.id === blockId)?.code ?? `Bloque #${blockId}`;
    const row = rowId == null ? 'Todo el bloque' : data.rows.find(r => r.id === rowId)?.rowCode ?? `Surco #${rowId}`;
    return `${block} · ${row}`;
  }
  function open(next?: Editor) { setEditor(next); setError(''); attempt.current = undefined; }
  function requestId(payload: unknown) {
    const body = JSON.stringify(payload);
    if (body !== attempt.current?.body) attempt.current = { body, id: crypto.randomUUID() };
    return attempt.current!.id;
  }

  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!editor || !writable || disabled || saving) return;
    const fields = new FormData(event.currentTarget);
    setSaving(true); setError(''); onBusyChange(true);
    try {
      let saved: FocusNotice;
      if (editor.action === 'DRAFT') {
        if (!canPrepare) throw new Error('Solo se puede abrir un aviso desde una sospecha activa.');
        const text = (key: string) => String(fields.get(key) ?? '').trim();
        const keys = new Set(fields.getAll('evidence'));
        const draft: NoticeDraft = { cause: text('cause'), authority: text('authority'), protocol: text('protocol'),
          protocolVersion: text('protocolVersion'), evidence: (options ?? []).filter(item => keys.has(evidenceKey(item)))
            .map(({ kind, sourceId }) => ({ kind, sourceId })) };
        validateNoticeDraft(draft);
        const id = requestId(draft);
        saved = live ? await noticesApi.draft(inspection.id, draft, id)
          : await writeDemoNotice(inspection, related, { draft }, id, role, profile.user);
      } else {
        const { action, notice } = editor;
        if (!actions.includes(action)) throw new Error('La actuación ya no está disponible.');
        const step = parseStep(action, fields);
        validateNoticeStep(notice, step);
        const mutation = { noticeId: notice.id, version: notice.version, step };
        const id = requestId(mutation);
        saved = live ? await noticesApi.record(inspection.id, notice, step, id)
          : await writeDemoNotice(inspection, related, mutation, id, role, profile.user);
      }
      setNotices(previous => [saved, ...(previous ?? []).filter(item => item.id !== saved.id)]);
      setSelectedId(saved.id); open();
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : 'No se pudo guardar el aviso.');
      if (failure instanceof ApiError && failure.status === 409) { setEditor(undefined); setReload(value => value + 1); }
    } finally { setSaving(false); onBusyChange(false); }
  }

  const title = editor?.action === 'DRAFT' ? 'Preparar aviso' : editor ? noticeActionLabels[editor.action] : '';
  return <section className="inspection-detail-section inspection-notices" aria-label="Notificación formal del foco">
    <div className="inspection-section-heading"><h3>Notificación formal del foco</h3>
      {canPrepare && !editor && <button type="button" className="button secondary" disabled={disabled}
        onClick={() => open({ action: 'DRAFT' })}><Plus size={16} />Preparar aviso</button>}
    </div>
    {loadError ? <p role="alert" className="form-error">{loadError}{' '}
      <button type="button" className="text-button" onClick={() => setReload(value => value + 1)}>Reintentar</button></p>
      : !notices ? <p role="status">Cargando avisos…</p>
      : !notices.length && !editor && <p className="inspection-empty-copy">Sin avisos registrados en este foco.</p>}
    {selected && editor?.action !== 'DRAFT' && <>
      <label>Aviso del foco<select disabled={disabled || !!editor} value={selected.id}
        onChange={event => { setSelectedId(Number(event.target.value)); setError(''); }}>
        {notices!.map(item => <option value={item.id} key={item.id}>#{item.id} · {item.authority} · {noticeStatusLabels[item.status]}</option>)}
      </select></label>
      <div className="inspection-notice-context"><strong>{selected.authority}</strong>
        <Badge tone={selected.status === 'ACKNOWLEDGED' ? 'green' : selected.status === 'SENT' ? 'gold' : 'neutral'}>{noticeStatusLabels[selected.status]}</Badge></div>
      <dl className="inspection-detail-copy">
        <div><dt>Motivo del aviso</dt><dd>{selected.cause}</dd></div>
        <div><dt>Protocolo</dt><dd>{selected.protocol} · Versión {selected.protocolVersion}</dd></div>
        <div><dt>Ubicación del foco</dt><dd>{location(selected.blockId, selected.rowId)} · Inspección #{selected.inspectionId}
          {selected.focusRevisionVersion != null && ` · Delimitación versión ${selected.focusRevisionVersion}`}</dd></div>
        <div><dt>Evidencias seleccionadas</dt><dd>{selected.evidence.length ? <ul>{selected.evidence.map(item =>
          <li key={evidenceKey(item)}>{evidenceNames[item.kind]} · {item.label} · Inspección #{item.inspectionId}</li>)}</ul> : 'Sin evidencias seleccionadas.'}</dd></div>
      </dl>
      <NoticeHistory notice={selected} />
      {!editor && actions.length > 0 && <div className="inspection-notice-actions">{actions.map(action =>
        <button type="button" className="button secondary small" disabled={disabled} key={action}
          onClick={() => open({ action, notice: selected })}>{noticeActionLabels[action]}</button>)}</div>}
    </>}
    {writable && editor && <form ref={form} key={editor.action} aria-label={title} onSubmit={save}>
      <fieldset className="inspection-form-grid inspection-action-form" disabled={disabled || saving}><legend>{title}</legend>
        {editor.action === 'DRAFT' ? <>
          <p className="inspection-full-row">Foco de {inspection.problemName} · {location(inspection.blockId, inspection.rowId)}</p>
          <label className="inspection-full-row">Motivo del aviso<textarea name="cause" required maxLength={2000} /></label>
          <label className="inspection-full-row">Autoridad destinataria<input name="authority" required maxLength={250} /></label>
          <label>Protocolo<input name="protocol" required maxLength={250} /></label>
          <label>Versión del protocolo<input name="protocolVersion" required maxLength={100} /></label>
          <fieldset className="inspection-full-row inspection-notice-evidence"><legend>Evidencias del foco</legend>
            {optionsError ? <p role="alert" className="form-error">{optionsError}{' '}
              <button type="button" className="text-button" onClick={() => setRetryEvidence(n => n + 1)}>Reintentar</button></p>
              : !options ? <p role="status">Cargando evidencias…</p>
              : !options.length ? <p>Sin evidencias disponibles en este foco.</p>
              : options.map(item => <label className="inspection-checkbox" key={evidenceKey(item)}>
                <input type="checkbox" name="evidence" value={evidenceKey(item)} />
                {evidenceNames[item.kind]} · {item.label} · Inspección #{item.inspectionId}</label>)}
          </fieldset>
        </> : <StepFields action={editor.action} />}
        {error && <p className="form-error inspection-full-row" role="alert">{error}</p>}
        <div className="form-actions inspection-full-row">
          <button type="button" className="button secondary" onClick={() => open()}>Volver</button>
          <button className="button">{saving ? 'Guardando…' : editor.action === 'DRAFT' ? 'Guardar borrador' : 'Guardar actuación'}</button>
        </div>
      </fieldset>
    </form>}
    {!editor && error && <p role="alert" className="form-error">{error}</p>}
  </section>;
}
