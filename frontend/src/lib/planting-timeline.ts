import { stageDate, type Cycle, type PlantingExecution, type Resowing } from './planting.ts';

export const timelineLabels = {
  CYCLE_CREATED: 'Ciclo creado',
  SITE_ASSESSED: 'Evaluación del lote registrada',
  SITE_APPROVED: 'Evaluación del lote aprobada',
  SITE_REJECTED: 'Evaluación del lote rechazada',
  MATERIAL_RECEIVED: 'Material vegetal recibido',
  MATERIAL_ACCEPTED: 'Material vegetal aceptado',
  MATERIAL_REJECTED: 'Material vegetal rechazado',
  PLAN_CREATED: 'Plan de siembra creado',
  PLAN_APPROVED: 'Plan de siembra aprobado',
  PLAN_CANCELED: 'Plan de siembra cancelado',
  TASK_CREATED: 'Tarea generada',
  PLANTING_EXECUTED: 'Jornada de siembra',
  ESTABLISHMENT_CHECKED: 'Control de establecimiento',
  STAGE_OBSERVED: 'Etapa registrada',
  RESOWING_SCHEDULED: 'Resiembra programada',
  RESOWING_EXECUTED: 'Resiembra ejecutada',
  RESOWING_VERIFIED: 'Prendimiento verificado',
  RESOWING_CANCELED: 'Resiembra cancelada',
};

export type TimelineEntry = {
  type: keyof typeof timelineLabels;
  recordId: number;
  occurredOn: string | null;
  recordedAt: string | null;
  actorId: number | null;
  actorName: string | null;
  stage: string | null;
  detail: string | null;
  notes: string | null;
};

/** Demo records keep neither author nor saving time, so the demo history shows only what has a field date. */
export function demoTimeline(cycle: Cycle, executions: PlantingExecution[], resowings: Resowing[]): TimelineEntry[] {
  const entry = (type: TimelineEntry['type'], recordId: number, occurredOn: string, detail: string | null,
    notes?: string | null, stage: string | null = null): TimelineEntry =>
    ({ type, recordId, occurredOn, recordedAt: null, actorId: null, actorName: null, stage, detail, notes: notes ?? null });
  const entries = [
    ...(cycle.stageHistory ?? []).filter(stage => stage.notes !== timelineLabels.CYCLE_CREATED)
      .map(stage => entry('STAGE_OBSERVED', stage.id, stageDate(stage), null, stage.notes, stage.stage)),
    ...executions.map(item => entry('PLANTING_EXECUTED', item.id, item.executedOn,
      `Plan #${item.planId} · Sembradas: ${item.plantsPlanted} · Rechazadas: ${item.plantsRejected}`, item.operatorNotes)),
    ...(cycle.establishmentChecks ?? []).map(check => entry('ESTABLISHMENT_CHECKED', check.id, check.checkedOn,
      `Revisadas: ${check.plantsChecked} · Vivas: ${check.survivingPlants} · Muertas: ${check.deadPlants}`, check.notes)),
    ...resowings.flatMap(item => [
      ...(item.executedOn ? [entry('RESOWING_EXECUTED', item.id, item.executedOn, `Resembradas: ${item.replantedPlants ?? 0}`)] : []),
      ...(item.verifiedOn ? [entry('RESOWING_VERIFIED', item.id, item.verifiedOn, `Prendidas: ${item.establishedPlants ?? 0}`)] : []),
    ]),
  ];
  return entries.sort((first, second) => (second.occurredOn ?? '').localeCompare(first.occurredOn ?? ''));
}
