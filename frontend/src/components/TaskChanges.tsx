import { useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { Ban, CalendarClock } from 'lucide-react';
import { useApp } from '../context';
import { api } from '../lib/api';
import { readDemoMembers } from '../lib/demo';
import { demoTaskBelongsToPlan, isTaskOpen, validateReplan } from '../lib/task-changes';
import type { TaskChange, TaskChangeHistory, TaskPlan } from '../lib/task-changes';
import type { Member, Task } from '../lib/types';

function describeChange(change: TaskChange) {
  if (change.action === 'CANCEL') return 'Tarea cancelada';
  const pairs = [
    [`${change.previousDate} ${change.previousTime.slice(0, 5)}`, `${change.date} ${change.time.slice(0, 5)}`],
    [change.previousAssignee, change.assignee],
    [change.previousLocation, change.location],
  ];
  return pairs.filter(([before, after]) => before !== after).map(([before, after]) => `${before} → ${after}`).join(' · ');
}

export default function TaskChanges({ task, location, disabled }: { task: Task; location: string; disabled: boolean }) {
  const { mode, role, farmId, data, replanTask, cancelTask, notify } = useApp();
  const demo = mode === 'demo';
  const [history, setHistory] = useState<TaskChangeHistory | null>(null);
  const [people, setPeople] = useState<Pick<Member, 'userId' | 'name'>[]>([]);
  const [action, setAction] = useState<'replan' | 'cancel' | null>(null);
  // The list reloads when the window regains focus. The form keeps the version the user saw when opening it.
  const [opened, setOpened] = useState(task);
  const [loadError, setLoadError] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    if (demo) { setHistory({ belongsToPlan: demoTaskBelongsToPlan(task), changes: task.changes ?? [] }); return; }
    let active = true;
    setLoadError('');
    api.taskChanges(task.id).then(loaded => { if (active) setHistory(loaded); })
      .catch(() => { if (active) setLoadError('No se pudieron consultar los cambios de la tarea.'); });
    return () => { active = false; };
  }, [demo, task]);

  async function openReplan() {
    setError(''); setBusy(true);
    try { setPeople(demo ? readDemoMembers(farmId) : await api.plantingAssignees(farmId)); setOpened(task); setAction('replan'); }
    catch (failure) { setError(failure instanceof Error ? failure.message : 'No se pudo cargar el equipo.'); }
    finally { setBusy(false); }
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (busy) return;
    const form = new FormData(event.currentTarget);
    const reason = String(form.get('reason')).trim();
    setError(''); setBusy(true);
    try {
      if (action === 'cancel') {
        if (!reason) throw new Error('Escribe el motivo de la cancelación.');
        await cancelTask(opened, reason, location);
        notify('Tarea cancelada.');
      } else {
        const [target, id] = String(form.get('location')).split(':');
        const person = people.find(item => item.userId === Number(form.get('assignee')));
        const block = target === 'block' ? data.blocks.find(item => item.id === Number(id)) : undefined;
        const field = target === 'field' ? data.fields.find(item => item.id === Number(id)) : undefined;
        if (!person || (!block && !field)) throw new Error('Selecciona un responsable y una ubicación.');
        const plan: TaskPlan = {
          date: String(form.get('date')), time: String(form.get('time')), assigneeId: person.userId, assignee: person.name,
          fieldId: field?.id, blockId: block?.id, location: block ? `${block.field.name} · ${block.code}` : field!.name,
        };
        const problem = validateReplan(opened, plan, reason);
        if (problem) throw new Error(problem);
        await replanTask(opened, plan, reason, location);
        notify('Tarea reprogramada.');
      }
      setAction(null);
    } catch (failure) { setError(failure instanceof Error ? failure.message : 'No se pudo cambiar la tarea.'); }
    finally { setBusy(false); }
  }

  const changes = history?.changes ?? [];
  const canChange = role !== 'WORKER' && history != null && isTaskOpen(task);
  return <>
    {loadError && <p className="form-error" role="alert">{loadError}</p>}
    {changes.length > 0 && <div className="instructions"><h4>Cambios de programación</h4><ul>{changes.map(change =>
      <li key={change.id}>{describeChange(change)}. Motivo: {change.reason} <small className="muted">{change.changedBy} · {new Date(change.changedAt).toLocaleString('es-CO')}</small></li>)}</ul></div>}
    {canChange && history.belongsToPlan && <p className="muted small-text">Esta tarea pertenece a un plan o una visita. Cambia su programación desde ese módulo.</p>}
    {canChange && !history.belongsToPlan && !action && <div className="task-detail-actions">
      <button type="button" className="button secondary" disabled={busy || disabled} onClick={() => void openReplan()}><CalendarClock size={16} />Cambiar programación</button>
      <button type="button" className="button secondary" disabled={busy || disabled} onClick={() => { setError(''); setOpened(task); setAction('cancel'); }}><Ban size={16} />Cancelar tarea</button>
    </div>}
    {canChange && action && <form className="form-stack" onSubmit={submit}>
      {action === 'replan' ? <>
        <div className="form-grid"><label>Nueva fecha<input name="date" type="date" required defaultValue={opened.date} /></label><label>Nueva hora<input name="time" type="time" required defaultValue={opened.time.slice(0, 5)} /></label></div>
        <div className="form-grid">
          <label>Nuevo responsable<select name="assignee" required defaultValue={opened.assigneeId ?? people.find(person => person.name === opened.assignee)?.userId ?? ''}><option value="" disabled>Selecciona una persona</option>{people.map(person => <option key={person.userId} value={person.userId}>{person.name}</option>)}</select></label>
          <label>Nueva ubicación<select name="location" required defaultValue={opened.blockId ? `block:${opened.blockId}` : `field:${opened.fieldId}`}>
            {!demo && <optgroup label="Campos">{data.fields.map(field => <option key={field.id} value={`field:${field.id}`}>{field.name}</option>)}</optgroup>}
            <optgroup label="Bloques">{data.blocks.map(block => <option key={block.id} value={`block:${block.id}`}>{block.field.name} · {block.code}</option>)}</optgroup>
          </select></label>
        </div>
      </> : <p>La tarea saldrá de la jornada y no se podrá retomar. Su historial se conserva.</p>}
      <label>Motivo<textarea name="reason" required maxLength={2000} rows={2} /></label>
      <div className="form-actions"><button type="button" className="button secondary" disabled={busy} onClick={() => { setError(''); setAction(null); }}>Volver</button><button className="button" disabled={busy}>{action === 'replan' ? 'Guardar programación' : 'Confirmar cancelación'}</button></div>
    </form>}
    {error && <p className="form-error" role="alert">{error}</p>}
  </>;
}
