import { localDate } from './domain.ts';
import type { Task } from './types.ts';

export type PlantingData = {
  resowings?: Resowing[];
  /** Demo only, by cycle. The API serves each cycle's preparation separately. */
  preparations?: Record<number, PreparationTask>;
  cycles: Cycle[]; materialLots: MaterialLot[]; plans: PlantingPlan[]; executions: PlantingExecution[];
};
export type Cycle = { id: number; summary?: PlantingSummary; blockId: number; rowId?: number; cropId?: number; varietyId?: number; code: string; crop: string; variety?: string; status: string; currentStage: string; plannedPlantingFrom: string; plannedPlantingTo: string; plantedOn?: string; closedOn?: string | null; expectedHarvestOn?: string; notes?: string; version: number; siteAssessment?: SiteAssessment | null; stageHistory?: StageHistory[]; establishmentChecks?: EstablishmentCheck[] };
export type SiteAssessment = { id: number; status: string; version: number; previous_use?: string; neighboring_uses?: string; soil_analysis_id?: number; slope?: string; drainage?: string; flooding_risk?: string; wind_risk?: string; contamination_risk?: string; phytosanitary_risk?: string; environmental_restrictions?: string; evidence_notes?: string; decision_reason?: string };
export type StageHistory = { id: number; stage: string; observedOn?: string; observed_on?: string; observedon?: string; notes?: string };
export type MaterialLot = { id: number; farmId: number; cycleId?: number; cropId?: number; varietyId?: number; materialType: string; crop: string; variety: string; supplier: string; sourceReference?: string; certificationReference?: string; quantityReceived: number; quantityAccepted?: number; quantityRejected?: number; quantityReserved?: number; quantityConsumed?: number; quantityRemaining?: number; quantityAvailable?: number; status: string; version: number; healthInspection: string; decisionReason?: string };
export type PlantingPlan = { id: number; cycleId: number; materialLotId: number; plannedAreaHa: number; plantingSystem: string; rowSpacingM?: number; plantSpacingM?: number; targetDensityHa: number; targetPlants: number; windowFrom: string; windowTo: string; responsibleId: number; technicalBasis?: string; status: string; taskId?: number | string; quantityReserved?: number; quantityConsumed?: number; version: number };
export type PlantingExecution = { id: number; planId: number; eventId: number; requestId?: string; executedOn: string; areaHa: number; plantsPlanted: number; plantsRejected: number; locationDetails?: string; operatorNotes?: string };
export type EstablishmentCheck = { id: number; rowId?: number | null; checkedOn: string; plantsChecked: number; survivingPlants: number; deadPlants: number; replacedPlants: number; uniformity?: string; causes?: string; notes?: string };

export type PreparationOption = { calendarId: number; seasonName: string; preparationLeadDays: number; scheduledOn: string };
export type PreparationTask = Omit<PreparationOption, 'calendarId'> & {
  calendarId: number | null; taskId: number | string; responsibleId: number; responsibleName: string; status: Task['status'];
};
export type Preparation = { task: PreparationTask | null; options: PreparationOption[] };

export type PlantingAssignee = { userId: number; name: string };
export type Resowing = {
  id: number;
  cycleId: number;
  checkId: number;
  rowId: number;
  materialLotId: number;
  taskId: number | string;
  responsibleId: number;
  scheduledOn: string;
  plannedPlants: number;
  status: 'SCHEDULED' | 'EXECUTED' | 'VERIFIED' | 'CANCELED';
  executedOn?: string | null;
  replantedPlants?: number | null;
  verifiedOn?: string | null;
  establishedPlants?: number | null;
};

export type PlantingSummary = {
  plannedAreaHa: number;
  executedAreaHa: number;
  remainingAreaHa: number;
  targetPlants: number;
  plantsPlanted: number;
  plantsRejected: number;
  remainingPlants: number;
  firstExecutionOn: string | null;
  lastExecutionOn: string | null;
  lastCheckOn: string | null;
  plantsChecked: number | null;
  survivingPlants: number | null;
};

export function stageDate(observation: StageHistory) {
  return observation.observedOn ?? observation.observedon ?? observation.observed_on ?? '';
}

export function hasVarietyName(variety?: string) {
  const name = variety?.trim().toLowerCase();
  return !!name && name !== 'variedad por definir';
}

export function matchesCycleMaterial(lot: MaterialLot, cycle: Cycle) {
  if (lot.varietyId == null && !hasVarietyName(lot.variety)) return false;
  const matchesCrop = lot.cropId != null && cycle.cropId != null
    ? lot.cropId === cycle.cropId
    : lot.crop.trim().toLowerCase() === cycle.crop.trim().toLowerCase();
  if (cycle.varietyId == null && !hasVarietyName(cycle.variety)) return matchesCrop;
  const matchesVariety = lot.varietyId != null && cycle.varietyId != null
    ? lot.varietyId === cycle.varietyId
    : lot.variety?.trim().toLowerCase() === cycle.variety?.trim().toLowerCase();
  return matchesCrop && matchesVariety;
}

export function summarizePlanting(plans: PlantingPlan[], executions: PlantingExecution[], checks: EstablishmentCheck[] = []): PlantingSummary {
  const approved = plans.filter(plan => plan.status === 'APPROVED');
  const plannedAreaHa = approved.reduce((sum, plan) => sum + Number(plan.plannedAreaHa), 0);
  const targetPlants = approved.reduce((sum, plan) => sum + Number(plan.targetPlants), 0);
  const executedAreaHa = executions.reduce((sum, execution) => sum + Number(execution.areaHa), 0);
  const plantsPlanted = executions.reduce((sum, execution) => sum + Number(execution.plantsPlanted), 0);
  const plantsRejected = executions.reduce((sum, execution) => sum + Number(execution.plantsRejected), 0);
  const dates = executions.map(execution => execution.executedOn).sort();
  const latestCheck = [...checks].sort((a, b) => b.checkedOn.localeCompare(a.checkedOn) || b.id - a.id)[0];
  return {
    plannedAreaHa, executedAreaHa, remainingAreaHa: Number((plannedAreaHa - executedAreaHa).toFixed(6)),
    targetPlants, plantsPlanted, plantsRejected, remainingPlants: targetPlants - plantsPlanted,
    firstExecutionOn: dates[0] ?? null, lastExecutionOn: dates.at(-1) ?? null,
    lastCheckOn: latestCheck?.checkedOn ?? null,
    plantsChecked: latestCheck?.plantsChecked ?? null, survivingPlants: latestCheck?.survivingPlants ?? null,
  };
}

// Rebuild demo balances from stored journeys so older saved demonstrations remain readable.
export function refreshDemoPlanting(planting: PlantingData): PlantingData {
  const plans = planting.plans.map(plan => {
    const executions = planting.executions.filter(execution => execution.planId === plan.id);
    const quantityConsumed = executions.reduce((sum, execution) => sum + execution.plantsPlanted + execution.plantsRejected, 0);
    return { ...plan, quantityConsumed };
  });
  const openCycleIds = new Set(planting.cycles.filter(cycle => !['CLOSED', 'CANCELED'].includes(cycle.status)).map(cycle => cycle.id));
  const resowings = (planting.resowings ?? []).map(resowing =>
    resowing.status === 'SCHEDULED' && !openCycleIds.has(resowing.cycleId)
      ? { ...resowing, status: 'CANCELED' as const } : resowing);
  const materialLots = planting.materialLots.map(lot => {
    const lotResowings = resowings.filter(record => record.materialLotId === lot.id);
    const consumedByResowings = lotResowings.reduce((sum, record) => sum + (record.replantedPlants ?? 0), 0);
    const reservedForResowings = lotResowings.reduce((sum, record) =>
      record.status === 'SCHEDULED' ? sum + record.plannedPlants : sum, 0);
    const lotPlans = plans.filter(plan => plan.materialLotId === lot.id).sort((a, b) => a.id - b.id);
    const quantityConsumed = lotPlans.reduce((sum, plan) => sum + plan.quantityConsumed, consumedByResowings);
    const quantityRemaining = (lot.quantityAccepted ?? 0) - quantityConsumed;
    let quantityAvailable = Math.max(0, quantityRemaining - reservedForResowings);
    let quantityReserved = reservedForResowings;
    for (const plan of lotPlans) {
      if (plan.status === 'APPROVED' && openCycleIds.has(plan.cycleId)) {
        const unspent = plan.quantityReserved ?? Math.max(0, plan.targetPlants - plan.quantityConsumed);
        plan.quantityReserved = Math.min(Math.floor(quantityAvailable), unspent);
        quantityAvailable -= plan.quantityReserved;
        quantityReserved += plan.quantityReserved;
      } else {
        plan.quantityReserved = 0;
      }
    }
    return { ...lot, quantityConsumed, quantityReserved, quantityAvailable, quantityRemaining };
  });
  return { ...planting, plans, materialLots, resowings };
}

export const plantingKey = 'planting-v2';
export const demoPlanting = (): PlantingData => ({
  cycles: [
    { id: 2, blockId: 1, code: 'CICLO-2026-2', crop: 'Banano', variety: 'Cavendish', status: 'DRAFT', currentStage: 'PLANNED', plannedPlantingFrom: localDate(), plannedPlantingTo: localDate(), expectedHarvestOn: '2027-01-15', version: 1 },
    { id: 1, blockId: 1, code: 'CICLO-2026-01', crop: 'Banano', variety: 'Cavendish', status: 'ESTABLISHING', currentStage: 'ESTABLISHMENT', plannedPlantingFrom: localDate(), plannedPlantingTo: localDate(), plantedOn: localDate(), expectedHarvestOn: '2027-01-15', version: 2, siteAssessment: { id: 1, status: 'APPROVED', version: 1, previous_use: 'Banano renovado', drainage: 'Canales funcionales', flooding_risk: 'Bajo' }, establishmentChecks: [{ id: 1, checkedOn: localDate(), plantsChecked: 1200, survivingPlants: 1168, deadPlants: 32, replacedPlants: 24, uniformity: 'Uniforme' }] },
  ],
  materialLots: [
    { id: 1, farmId: 1, cycleId: 1, materialType: 'IN_VITRO', crop: 'Banano', variety: 'Cavendish', supplier: 'Vivero certificado', sourceReference: 'REM-2026-001', certificationReference: 'ICA-SEM-001', quantityReceived: 1260, quantityAccepted: 1230, quantityRejected: 30, status: 'ACCEPTED', version: 1, healthInspection: 'Sin síntomas visibles; documentación revisada.', decisionReason: 'Lote conforme para establecimiento.' },
    { id: 2, farmId: 1, cycleId: 1, materialType: 'IN_VITRO', crop: 'Banano', variety: 'Cavendish', supplier: 'Vivero certificado', sourceReference: 'REM-2026-002', certificationReference: 'ICA-SEM-002', quantityReceived: 900, quantityAccepted: 900, quantityRejected: 0, status: 'ACCEPTED', version: 1, healthInspection: 'Material recibido en condiciones adecuadas.', decisionReason: 'Lote conforme para establecimiento.' },
    { id: 3, farmId: 1, cycleId: 1, materialType: 'COLINO', crop: 'Banano', variety: 'Cavendish', supplier: 'Vivero regional', sourceReference: 'REM-2026-003', certificationReference: 'ICA-SEM-003', quantityReceived: 450, quantityAccepted: 450, quantityRejected: 0, status: 'ACCEPTED', version: 1, healthInspection: 'Inspección visual sin novedades.', decisionReason: 'Lote conforme para establecimiento.' },
  ],
  plans: [
    { id: 1, cycleId: 1, materialLotId: 1, plannedAreaHa: 2.4, plantingSystem: 'Rectangular configurable', rowSpacingM: 3, plantSpacingM: 0.8, targetDensityHa: 500, targetPlants: 1200, windowFrom: localDate(), windowTo: localDate(), responsibleId: 1, technicalBasis: 'Densidad definida por protocolo del cultivo y área del bloque.', status: 'APPROVED', taskId: 'task-planting-demo', version: 2 },
    { id: 2, cycleId: 1, materialLotId: 2, plannedAreaHa: 28, plantingSystem: 'Rectangular configurable', rowSpacingM: 3, plantSpacingM: 0.8, targetDensityHa: 500, targetPlants: 14000, windowFrom: localDate(), windowTo: localDate(), responsibleId: 1, technicalBasis: 'Plan complementario para completar el área disponible del bloque.', status: 'DRAFT', version: 1 },
  ],
  executions: [{ id: 1, planId: 1, eventId: 10, executedOn: localDate(), areaHa: 2.4, plantsPlanted: 1200, plantsRejected: 30, locationDetails: 'Bloque A · sectores 1–4', operatorNotes: 'Establecimiento ejecutado sin novedades.' }],
});

export function readPlantingDemo(): PlantingData {
  try {
    const saved = localStorage.getItem(`agrovision.${plantingKey}.v1`);
    return refreshDemoPlanting(saved ? JSON.parse(saved) : demoPlanting());
  } catch {
    return refreshDemoPlanting(demoPlanting());
  }
}
