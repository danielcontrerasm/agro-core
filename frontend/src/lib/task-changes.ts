import { farmDay } from './farm-business-date.ts';
import type { Task } from './types.ts';

export interface TaskPlan { date: string; time: string; assigneeId: number; assignee: string; fieldId?: number; blockId?: number; location: string }

export interface TaskChange {
  id: number; action: 'REPLAN' | 'CANCEL'; previousDate: string; date: string; previousTime: string; time: string;
  previousAssignee: string; assignee: string; previousLocation: string; location: string;
  reason: string; changedBy: string; changedAt: string;
}

export interface TaskChangeHistory { belongsToPlan: boolean; changes: TaskChange[] }

export const isTaskOpen = (task: Task) => !task.canceled && ['pending', 'progress', 'blocked'].includes(task.status);

export function validateReplan(task: Task, plan: TaskPlan, reason: string, today = farmDay()) {
  const isRescheduled = plan.date !== task.date || plan.time !== task.time.slice(0, 5);
  const isMoved = plan.fieldId !== (task.fieldId ?? undefined) || plan.blockId !== (task.blockId ?? undefined);
  const isReassigned = task.assigneeId != null ? plan.assigneeId !== task.assigneeId : plan.assignee !== task.assignee;
  if (!isRescheduled && !isMoved && !isReassigned) return 'Cambia la fecha, la hora, el responsable o la ubicación.';
  if (isRescheduled && plan.date < today) return 'La nueva fecha debe ser hoy o posterior.';
  return reason.trim() ? '' : 'Escribe el motivo del cambio.';
}

// The demo plan modules give their tasks numeric ids, except planting, which uses its own prefix
// for plans and only marks preparation tasks with the state of their cycle.
export function demoTaskBelongsToPlan(task: Task) {
  return task.inspectionId != null || task.resowingCheckId != null || task.plantingClosed != null
    || /^\d+$/.test(task.id) || task.id.startsWith('task-planting-');
}

export function changeDemoTask(task: Task, reason: string, author: string, location: string, plan?: TaskPlan): Task {
  if (!isTaskOpen(task) || demoTaskBelongsToPlan(task)) throw new Error('La tarea ya no admite cambios.');
  const next: TaskPlan = plan ?? { date: task.date, time: task.time, assigneeId: task.assigneeId ?? 0, assignee: task.assignee, location };
  const change: TaskChange = {
    id: (task.changes?.length ?? 0) + 1, action: plan ? 'REPLAN' : 'CANCEL', previousDate: task.date, date: next.date,
    previousTime: task.time, time: next.time, previousAssignee: task.assignee, assignee: next.assignee,
    previousLocation: location, location: next.location, reason: reason.trim(), changedBy: author, changedAt: new Date().toISOString(),
  };
  return {
    ...task, ...(plan ? { date: plan.date, time: plan.time, assignee: plan.assignee, assigneeId: plan.assigneeId, fieldId: plan.fieldId, blockId: plan.blockId }
      : { canceled: true, status: 'blocked' as const }),
    version: (task.version ?? 0) + 1, changes: [change, ...(task.changes ?? [])],
  };
}
