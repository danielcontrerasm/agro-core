import { useEffect, useRef, useState, type FormEvent } from 'react';
import { useApp } from '../context';
import { ApiError } from '../lib/api';
import { statusLabels } from '../lib/domain';
import { farmBusinessTimeZone } from '../lib/farm-business-date';
import type { Inspection } from '../lib/inspections';
import { actionsForVisit, demoVisitAssignees, demoVisitWork, recordDemoVisitWork, todayInColombia, visitWorkApi,
  type VisitAssignee, type VisitWork, type VisitWorkAction, type VisitWorkInput } from '../lib/inspection-visit-work';

const titles = { ASSIGN: 'Asignar visita', RESCHEDULE: 'Reprogramar visita', REMIND: 'Enviar recordatorio' };
const saveLabels = { ASSIGN: 'Guardar asignación', RESCHEDULE: 'Guardar reprogramación', REMIND: 'Confirmar recordatorio' };
const labels = { ASSIGN: 'Visita asignada', RESCHEDULE: 'Visita reprogramada', REMIND: 'Recordatorio enviado' };
const stamp = new Intl.DateTimeFormat('es-CO', { timeZone: farmBusinessTimeZone, dateStyle: 'medium', timeStyle: 'short' });
const displayDate = (day: string) => new Date(`${day}T12:00:00-05:00`).toLocaleDateString('es-CO', { timeZone: farmBusinessTimeZone, dateStyle: 'medium' });

export default function InspectionVisitWork({ inspection, disabled, onBusyChange, onSchedule, onOpen }: {
  inspection: Inspection; disabled: boolean; onBusyChange: (value: boolean) => void;
  onSchedule: (date: string) => void; onOpen: (inspectionId: number) => void;
}) {
  const { mode, role, profile, refreshVisitWork, visitWorkRevision } = useApp();
  const live = mode === 'live';
  const [work, setWork] = useState<VisitWork>();
  const [members, setMembers] = useState<VisitAssignee[]>();
  const [loadError, setLoadError] = useState(''), [memberError, setMemberError] = useState('');
  const [error, setError] = useState(''), [reload, setReload] = useState(0);
  const [editor, setEditor] = useState<{ action: VisitWorkAction; version: number }>();
  const [busy, setBusy] = useState(false);
  const attempt = useRef<{ body: string; id: string }>(undefined);
  useEffect(() => {
    let active = true;
    setLoadError('');
    const load = live ? visitWorkApi.get(inspection.id) : Promise.resolve(demoVisitWork(inspection));
    load.then(result => { if (active) setWork(result); }).catch(reason => { if (active) setLoadError(reason.message); });
    return () => { active = false; };
  }, [inspection.id, inspection.version, live, reload, visitWorkRevision]);
  useEffect(() => {
    if (!editor) return;
    let active = true;
    setMembers(undefined); setMemberError('');
    const load = live ? visitWorkApi.assignees(inspection.id) : Promise.resolve(demoVisitAssignees(inspection.farmId));
    load.then(result => { if (active) setMembers(result); }).catch(reason => { if (active) setMemberError(reason.message); });
    return () => { active = false; };
  }, [editor, live, inspection.id, inspection.farmId, reload]);
  const actions = work && !inspection.canceledAt ? actionsForVisit(work, role) : [];
  useEffect(() => {
    if (editor && work && (work.version !== editor.version || !actionsForVisit(work, role).includes(editor.action))) {
      setEditor(undefined);
      setError('La visita cambió. Revisa el historial actualizado.');
    }
  }, [editor, work, role]);
  function cancel() { setEditor(undefined); setError(''); attempt.current = undefined; }

  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!work || !editor || !members || busy || disabled || !actions.includes(editor.action)) return;
    const values = new FormData(event.currentTarget);
    const text = (name: string) => String(values.get(name) ?? '').trim();
    const { action, version } = editor;
    const input: VisitWorkInput = { action, assigneeId: Number(text('assigneeId')) };
    if (action !== 'REMIND') { input.scheduledDate = text('scheduledDate'); input.scheduledTime = text('scheduledTime'); }
    if (action !== 'ASSIGN') input.reason = text('reason');
    if (!members.some(member => member.id === input.assigneeId) || (action !== 'ASSIGN' && !input.reason)) {
      setError('Completa el destinatario y los datos requeridos.'); return;
    }
    const body = JSON.stringify({ version, input });
    if (attempt.current?.body !== body) attempt.current = { body, id: crypto.randomUUID() };
    setError(''); setBusy(true); onBusyChange(true);
    try {
      const saved = live ? await visitWorkApi.record(inspection.id, input, version, attempt.current.id)
        : await recordDemoVisitWork(inspection, input, version, attempt.current.id, role, profile.user);
      setWork(saved); cancel();
      if (action !== 'REMIND') onSchedule(saved.effectiveDueDate);
      refreshVisitWork();
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'No se pudo guardar la gestión de la visita.');
      if (reason instanceof ApiError && reason.status === 409) { setEditor(undefined); setReload(n => n + 1); }
    } finally { setBusy(false); onBusyChange(false); }
  }
  return <section className="inspection-detail-section visit-work-detail" aria-label="Visitas de vigilancia del foco">
    <h3>Visitas de vigilancia del foco</h3>
    {loadError ? <p role="alert" className="form-error">{loadError} <button type="button" className="text-button" onClick={() => setReload(n => n + 1)}>Reintentar</button></p>
      : !work ? <p role="status">Cargando visita…</p> : <>
        <div className="inspection-detail-copy"><p><strong>{work.followupInspectionId ? 'Visita atendida' : work.overdue ? 'Visita vencida' : work.pending ? 'Visita pendiente' : 'Sin visita pendiente'}</strong>
          {' · '}<time dateTime={work.effectiveDueDate}>{displayDate(work.effectiveDueDate)}</time>{work.scheduledTime && ` · ${work.scheduledTime.slice(0, 5)} (Colombia)`}</p>
          {work.effectiveDueDate !== work.dueDate && <p>Fecha original · {displayDate(work.dueDate)}</p>}
          {work.taskId && <p>Tarea #{work.taskId} · {work.assigneeName} · {work.taskStatus && statusLabels[work.taskStatus]}</p>}
          {work.followupInspectionId && <button type="button" className="text-button" disabled={disabled} onClick={() => onOpen(work.followupInspectionId!)}>
            Ver seguimiento #{work.followupInspectionId}</button>}
        </div>
        {!editor && actions.length > 0 && <div className="inspection-notice-actions">{actions.map(action =>
          <button type="button" key={action} className="button secondary small" disabled={disabled}
            onClick={() => { setError(''); setMembers(undefined); setMemberError(''); attempt.current = undefined; setEditor({ action, version: work.version }); }}>{titles[action]}</button>)}</div>}
        {editor && actions.includes(editor.action) && <form key={editor.action} onSubmit={save} aria-label={titles[editor.action]}>
          <fieldset className="inspection-form-grid inspection-action-form" disabled={busy || disabled}>
            <legend>{titles[editor.action]}</legend>
            {memberError ? <p className="form-error inspection-full-row" role="alert">{memberError} <button className="text-button" type="button" onClick={() => setReload(n => n + 1)}>Reintentar</button></p>
              : !members ? <p role="status">Cargando integrantes…</p> : <label className="inspection-full-row">{editor.action === 'REMIND' ? 'Destinatario del recordatorio' : 'Responsable de la visita'}
                <select name="assigneeId" required defaultValue={work.assigneeId ?? ''}><option value="">Selecciona un integrante</option>
                  {members.map(member => <option key={member.id} value={member.id}>{member.name}</option>)}</select></label>}
            {editor.action !== 'REMIND' && <>
              <label>Fecha programada<input type="date" required name="scheduledDate" min={todayInColombia()} max="9999-12-31"
                defaultValue={work.scheduledDate && work.scheduledDate >= todayInColombia() ? work.scheduledDate : todayInColombia()} /></label>
              <label>Hora programada<input type="time" required name="scheduledTime" defaultValue={work.scheduledTime?.slice(0, 5) ?? '08:00'} /></label>
            </>}
            {editor.action !== 'ASSIGN' && <label className="inspection-full-row">{editor.action === 'REMIND' ? 'Mensaje del recordatorio' : 'Motivo de reprogramación'}
              <textarea required name="reason" maxLength={2000} /></label>}
            <div className="form-actions inspection-full-row"><button type="button" className="button secondary" onClick={cancel}>Volver</button>
              <button className="button" disabled={!members?.length}>{busy ? 'Guardando…' : saveLabels[editor.action]}</button></div>
          </fieldset>
        </form>}
        {work.events.length > 0 && <ol className="inspection-notice-history" aria-label="Historial de la visita">
          {work.events.map(item => <li key={item.id}><strong>{labels[item.action]}</strong> · {item.assigneeName}
            {item.scheduledDate && <p><time dateTime={item.scheduledDate}>{displayDate(item.scheduledDate)}</time> · {item.scheduledTime?.slice(0, 5)} (Colombia)</p>}
            {item.reason && <p>{item.reason}</p>}
            {item.action === 'REMIND' && <p>{item.readAt ? `Leído · ${stamp.format(new Date(item.readAt))}` : item.active ? 'Pendiente de lectura' : 'Archivado'}</p>}
            <small>{item.recordedByName} · <time dateTime={item.recordedAt}>{stamp.format(new Date(item.recordedAt))}</time></small>
          </li>)}</ol>}
      </>}
    {error && <p role="alert" className="form-error">{error}</p>}
  </section>;
}
