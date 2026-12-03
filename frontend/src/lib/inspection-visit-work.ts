import { ApiError, request } from './api';
import { readDemo, readDemoMembers, saveDemo } from './demo';
import { transitionTask } from './domain';
import { farmDateTimeInput } from './farm-business-date';
import { demoFocusId } from './inspection-focus';
import { demoInspections, inspectionDemoKey, loadSanitaryProblemsDemo, type Inspection } from './inspections';
import type { Role, Task, TaskStatus, User } from './types';

export type VisitWorkAction = 'ASSIGN' | 'RESCHEDULE' | 'REMIND';
export type VisitAssignee = { id: number; name: string };
export interface VisitWorkInput {
  action: VisitWorkAction; assigneeId: number; scheduledDate?: string; scheduledTime?: string; reason?: string;
}
export interface VisitWorkEvent {
  id: number; version: number; action: VisitWorkAction; assigneeId: number; assigneeName: string;
  scheduledDate: string | null; scheduledTime: string | null; reason: string | null;
  recordedAt: string; recordedByName: string; recordedByUserId: number; active?: boolean | null; readAt?: string | null;
}
export interface VisitWork {
  inspectionId: number; focusId: number; dueDate: string; effectiveDueDate: string; overdue: boolean; pending: boolean;
  version: number; taskId: number | null; assigneeId: number | null; assigneeName: string | null;
  scheduledDate: string | null; scheduledTime: string | null; taskStatus: TaskStatus | null;
  followupInspectionId: number | null; events: VisitWorkEvent[];
}
export interface VisitReminder {
  id: number; inspectionId: number; focusId: number; dueDate: string; problemCode: string; blockId: number; message: string;
  recordedAt: string; recordedByUserId: number; recordedByName: string; active: boolean; readAt: string | null;
}
const path = (inspectionId: number) => `/inspections/${inspectionId}/visit-work`;
const inbox = (farmId: number) => `/farms/${farmId}/inspection-visit-reminders`;
export const visitWorkApi = {
  get: (inspectionId: number) => request<VisitWork>(path(inspectionId)),
  assignees: (inspectionId: number) => request<VisitAssignee[]>(`${path(inspectionId)}/assignees`),
  record: (inspectionId: number, input: VisitWorkInput, version: number, requestId: string) =>
    request<VisitWork>(`${path(inspectionId)}/events`, 'POST', { ...input, version, requestId }),
  reminders: (farmId: number) => request<VisitReminder[]>(inbox(farmId)),
  markRead: (farmId: number, id: number) => request<VisitReminder>(`${inbox(farmId)}/${id}/read`, 'POST'),
};

export function actionsForVisit(work: VisitWork, role: Role): VisitWorkAction[] {
  if (!work.pending || role === 'WORKER') return [];
  const actions: VisitWorkAction[] = [];
  if (!work.taskId && work.overdue) actions.push('ASSIGN');
  if (work.taskId && work.taskStatus !== 'completed' && work.taskStatus !== 'review') actions.push('RESCHEDULE');
  if (work.overdue) actions.push('REMIND');
  return actions;
}
export const todayInColombia = () => farmDateTimeInput().slice(0, 10);
export const visitWorkDemoKey = 'inspection-visit-work';
export function demoVisitAssignees(farmId: number): VisitAssignee[] {
  return readDemoMembers(farmId).map(member => ({ id: member.userId, name: member.name }));
}
interface DemoWorkEvent extends VisitWorkEvent { requestId: string; requestBody: string; dueDate: string }
interface StoredVisitWork { farmId: number; inspectionId: number; events: DemoWorkEvent[]; task?: Task; taskChangedAt?: string }
const readWork = () => readDemo<StoredVisitWork[]>(visitWorkDemoKey, []);
const readVisits = () => readDemo<Inspection[]>(inspectionDemoKey, demoInspections());
function withDemoLock<T>(fn: () => T) {
  return navigator.locks ? navigator.locks.request(visitWorkDemoKey, fn) : Promise.resolve().then(fn);
}
function persist(all: StoredVisitWork[], updated: StoredVisitWork) {
  if (!saveDemo(visitWorkDemoKey, [...all.filter(item => !(item.inspectionId === updated.inspectionId && item.farmId === updated.farmId)), updated])) {
    throw new Error('No se pudo guardar la gestión de la visita en este navegador.');
  }
}

function visitFamily(visit: Inspection, visits: Inspection[]) {
  const children = new Map<number, Inspection[]>();
  for (const item of visits) {
    if (item.farmId !== visit.farmId || item.parentInspectionId == null) continue;
    const found = children.get(item.parentInspectionId);
    if (found) found.push(item); else children.set(item.parentInspectionId, [item]);
  }
  const descendants: Inspection[] = [];
  const seen = new Set([visit.id]);
  const queue = [...(children.get(visit.id) ?? [])];
  for (let i = 0; i < queue.length; i++) {
    const child = queue[i];
    if (seen.has(child.id)) continue;
    seen.add(child.id); descendants.push(child);
    queue.push(...children.get(child.id) ?? []);
  }
  return descendants;
}

function calculateWork(visit: Inspection, records: Inspection[], stored?: StoredVisitWork) {
  const descendants = visitFamily(visit, records);
  const followup = descendants.filter(child => !child.canceledAt).sort((a, b) =>
    Date.parse(a.inspectedAt) - Date.parse(b.inspectedAt) || a.id - b.id)[0];
  const active = !visit.canceledAt && !visit.resolved && visit.assessmentStatus !== 'DISCARDED'
    && loadSanitaryProblemsDemo().some(problem => problem.code === visit.problemCode && problem.active);
  const pending = active && !followup;
  const scheduled = stored?.task;
  let task: Task | undefined;
  if (scheduled) {
    let status = scheduled.status;
    const followupInspectionId = followup?.id ?? null;
    if (scheduled.followupInspectionId !== followupInspectionId || scheduled.inspectionWorkActive !== active) {
      if (active) status = followup ? 'review' : 'pending';
      else if (status !== 'completed') status = 'blocked';
    } else if (active && !followup && descendants.some(child => child.canceledAt && child.canceledAt > (stored?.taskChangedAt ?? ''))) {
      status = 'pending';
    }
    task = { ...scheduled, status, inspectionWorkActive: active, followupInspectionId };
  }
  const due = task?.date ?? visit.nextVisit;
  const overdue = pending && due < todayInColombia();
  const work: VisitWork = { inspectionId: visit.id, focusId: demoFocusId(visit, records), dueDate: visit.nextVisit,
    effectiveDueDate: due, overdue, pending, version: stored?.events.length ?? 0, taskId: task ? Number(task.id) : null,
    assigneeId: task?.assigneeId ?? null, assigneeName: task?.assignee ?? null, scheduledDate: task?.date ?? null,
    scheduledTime: task?.time ?? null, taskStatus: task?.status ?? null, followupInspectionId: followup?.id ?? null,
    events: (stored?.events ?? []).map(item => item.action === 'REMIND' ? { ...item, active: !!item.active && !item.readAt && overdue } : item) };
  return { task, work };
}

export function demoVisitWork(visit: Inspection, records = readVisits()): VisitWork {
  const current = records.find(item => item.id === visit.id && item.farmId === visit.farmId) ?? visit;
  const stored = readWork().find(item => item.inspectionId === current.id && item.farmId === current.farmId);
  return calculateWork(current, records, stored).work;
}
export function withDemoVisitSchedules<T extends Inspection>(records: T[]): T[] {
  const schedules = new Map(readWork().filter(item => item.task).map(item => [`${item.farmId}/${item.inspectionId}`, item.task!.date]));
  return records.map(item => ({ ...item, effectiveNextVisit: schedules.get(`${item.farmId}/${item.id}`) ?? item.nextVisit }));
}
export function demoVisitTasks(farmId: number): Task[] {
  const records = readVisits();
  return readWork().filter(item => item.farmId === farmId && item.task).flatMap(stored => {
    const visit = records.find(item => item.farmId === farmId && item.id === stored.inspectionId);
    const task = visit && calculateWork(visit, records, stored).task;
    return task ? [task] : [];
  });
}

export function syncDemoVisitWork(farmId: number) {
  return withDemoLock(() => {
    const records = readVisits(), all = readWork();
    let changed = false;
    const updated = all.map(stored => {
      if (stored.farmId !== farmId) return stored;
      const visit = records.find(item => item.farmId === farmId && item.id === stored.inspectionId);
      if (!visit) return stored;
      const { work, task } = calculateWork(visit, records, stored);
      const archive = !work.pending && stored.events.some(item => item.action === 'REMIND' && item.active && !item.readAt);
      const taskChanged = task && stored.task && (task.followupInspectionId !== stored.task.followupInspectionId
        || task.inspectionWorkActive !== stored.task.inspectionWorkActive || task.status !== stored.task.status);
      if (!archive && !taskChanged) return stored;
      changed = true;
      return { ...stored, task: taskChanged ? { ...task, version: (task.version ?? 0) + 1 } : stored.task,
        taskChangedAt: taskChanged ? new Date().toISOString() : stored.taskChangedAt,
        events: archive ? stored.events.map(item => item.action === 'REMIND' ? { ...item, active: false } : item) : stored.events };
    });
    if (changed && !saveDemo(visitWorkDemoKey, updated)) throw new Error('No se pudo actualizar la vigilancia en este navegador.');
  });
}

export function recordDemoVisitWork(visit: Inspection, input: VisitWorkInput, version: number, requestId: string, role: Role, actor: User) {
  return withDemoLock(() => {
    if (role === 'WORKER') throw new ApiError('Tu rol no permite gestionar la visita.', 403);
    const records = readVisits();
    const current = records.find(item => item.farmId === visit.farmId && item.id === visit.id);
    if (!current) throw new ApiError('Inspección no encontrada.', 404);
    const all = readWork();
    const stored = all.find(item => item.farmId === visit.farmId && item.inspectionId === visit.id)
      ?? { farmId: visit.farmId, inspectionId: visit.id, events: [] };
    const requestBody = JSON.stringify({ input, version });
    const replay = stored.events.find(item => item.requestId === requestId);
    const { work, task } = calculateWork(current, records, stored);
    if (replay) {
      if (replay.requestBody === requestBody && replay.recordedByUserId === actor.id) return work;
      throw new ApiError('La solicitud ya corresponde a otra actuación.', 409);
    }
    if (work.version !== version || !actionsForVisit(work, role).includes(input.action)) {
      throw new ApiError('La visita cambió. Consulta la programación actualizada.', 409);
    }
    const recipient = demoVisitAssignees(visit.farmId).find(item => item.id === input.assigneeId);
    if (!recipient) throw new ApiError('Selecciona un integrante de la finca.', 400);
    if (input.action !== 'ASSIGN' && !input.reason?.trim()) throw new ApiError('Completa el motivo o mensaje.', 400);
    if (input.action !== 'REMIND' && (!input.scheduledDate || input.scheduledDate < todayInColombia() || !input.scheduledTime)) {
      throw new ApiError('Indica la hora y una fecha programada de hoy en adelante.', 400);
    }
    if (input.action === 'REMIND' && work.events.some(item => item.action === 'REMIND' && item.active && !item.readAt && item.assigneeId === input.assigneeId)) {
      throw new ApiError('Ya hay un recordatorio pendiente de lectura para este destinatario.', 409);
    }
    if (input.action === 'RESCHEDULE' && task && task.assigneeId === recipient.id && task.date === input.scheduledDate && task.time.slice(0, 5) === input.scheduledTime) {
      throw new ApiError('Cambia la fecha, la hora o el responsable para reprogramar.', 400);
    }
    const id = all.reduce((max, item) => item.events.reduce((n, event) => Math.max(n, event.id), max), 0) + 1;
    const now = new Date().toISOString();
    const entry: DemoWorkEvent = { id, action: input.action, version: version + 1, assigneeId: recipient.id, assigneeName: recipient.name, dueDate: work.effectiveDueDate,
      scheduledDate: input.scheduledDate ?? null, scheduledTime: input.scheduledTime ?? null, reason: input.reason ?? null,
      recordedByUserId: actor.id, recordedByName: actor.name, recordedAt: now, active: input.action === 'REMIND', readAt: null, requestId, requestBody };
    let updatedTask = task;
    if (input.action !== 'REMIND') {
      updatedTask = { id: task?.id ?? String(id), farmId: visit.farmId, blockId: visit.blockId, activity: 'scouting',
        title: `Visita sanitaria #${visit.id}`, priority: 'Alta', instructions: `Registrar el seguimiento del foco en la inspección #${visit.id}.`,
        ...task, status: task?.status ?? 'pending', inspectionId: visit.id, assigneeId: recipient.id, assignee: recipient.name,
        date: input.scheduledDate!, time: input.scheduledTime!, version: task ? (task.version ?? 0) + 1 : 0,
        inspectionWorkActive: true, followupInspectionId: null };
    }
    const prior = stored.events.map(event => input.action !== 'REMIND' && event.action === 'REMIND' ? { ...event, active: false } : event);
    const updated = { ...stored, task: updatedTask, taskChangedAt: input.action !== 'REMIND' ? now : stored.taskChangedAt, events: [...prior, entry] };
    persist(all, updated);
    return calculateWork(current, records, updated).work;
  });
}

export function updateDemoVisitTask(task: Task, status: TaskStatus, notes: string, role: Role, userId: number) {
  return withDemoLock(() => {
    const all = readWork(), records = readVisits();
    const stored = all.find(item => item.farmId === task.farmId && item.inspectionId === task.inspectionId);
    const visit = records.find(item => item.farmId === task.farmId && item.id === task.inspectionId);
    const current = stored && visit && calculateWork(visit, records, stored).task;
    if (!current || !stored) throw new ApiError('Tarea de vigilancia no encontrada.', 404);
    if (role === 'WORKER' && (current.assigneeId !== userId || current.status === 'review')) throw new ApiError('Tu rol no permite este cambio.', 403);
    if (task.version !== current.version || task.status !== current.status || !current.inspectionWorkActive) throw new ApiError('La tarea de vigilancia cambió.', 409);
    if ((current.followupInspectionId && status !== 'completed') || (!current.followupInspectionId && ['completed', 'review'].includes(status))) {
      throw new ApiError('La revisión de esta tarea requiere un seguimiento vigente.', 409);
    }
    const saved = { ...transitionTask(current, status, notes), version: (current.version ?? 0) + 1 };
    persist(all, { ...stored, task: saved, taskChangedAt: new Date().toISOString() });
    return saved;
  });
}

export function demoVisitReminders(farmId: number, userId: number): VisitReminder[] {
  const records = readVisits();
  return readWork().filter(item => item.farmId === farmId).flatMap(stored => {
    const visit = records.find(item => item.farmId === farmId && item.id === stored.inspectionId);
    if (!visit) return [];
    const { work } = calculateWork(visit, records, stored);
    return work.events.filter(event => event.action === 'REMIND' && event.assigneeId === userId).map(event => ({
      id: event.id, inspectionId: visit.id, focusId: work.focusId, dueDate: stored.events[event.version - 1].dueDate ?? work.effectiveDueDate, blockId: visit.blockId,
      problemCode: visit.problemCode, message: event.reason!, recordedAt: event.recordedAt, recordedByName: event.recordedByName,
      recordedByUserId: event.recordedByUserId, active: !!event.active, readAt: event.readAt ?? null,
    }));
  }).sort((a, b) => b.id - a.id);
}
export function readDemoVisitReminder(farmId: number, userId: number, id: number) {
  return withDemoLock(() => {
    const all = readWork();
    const stored = all.find(item => item.farmId === farmId && item.events.some(event =>
      event.id === id && event.action === 'REMIND' && event.assigneeId === userId));
    if (!stored) throw new ApiError('Recordatorio no encontrado.', 404);
    persist(all, { ...stored, events: stored.events.map(event => event.id === id && !event.readAt ? { ...event, readAt: new Date().toISOString() } : event) });
  });
}
