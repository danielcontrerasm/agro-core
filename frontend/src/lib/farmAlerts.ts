import type { Analysis, InterpretationSummary } from './fertilization';
import { nutrientNames } from './fertilization.ts';
import type { MonitoringAlert } from './inspection-monitoring';
import type { Inspection, SanitaryProblem } from './inspections';
import type { IrrigationSector, IrrigationWaterBalance } from './irrigation';
import type { Page } from './types';

export type FarmAlertKind = 'DISEASE' | 'PEST' | 'NUTRIENT' | 'IRRIGATION' | 'HARVEST';
export type FarmAlertLevel = 'HIGH' | 'MEDIUM';

export interface FarmAlert {
  id: string;
  kind: FarmAlertKind;
  level: FarmAlertLevel;
  blockId?: number;
  blockCode: string;
  title: string;
  detail: string;
  recommendation: string;
  target: Page;
  occurredAt: string;
  /** Comes from a model estimate instead of a measured condition. */
  prediction?: boolean;
}

export interface FarmAlertSources {
  blocks: { id: number; code: string }[];
  problems: SanitaryProblem[];
  monitoringAlerts: MonitoringAlert[];
  inspections: Inspection[];
  analyses: Analysis[];
  interpret: (analysis: Analysis) => InterpretationSummary;
  sectors: IrrigationSector[];
  waterBalances: IrrigationWaterBalance[];
  today: string;
}

export const farmAlertKindLabels: Record<FarmAlertKind, string> = {
  DISEASE: 'Enfermedades', PEST: 'Plagas', NUTRIENT: 'Nutrientes', IRRIGATION: 'Riego', HARVEST: 'Cosecha',
};

// Findings older than this no longer describe the current state of the block.
const RECENT_FINDING_DAYS = 30;
const dayMs = 86_400_000;

const percent = (value: number) => `${Math.round(value * 10) / 10} %`;
const dayOf = (instant: string) => instant.slice(0, 10);

/**
 * Collects the sanitary, nutrient and irrigation conditions that need attention. Recommendations name the next
 * technical step only: doses and treatments must still come from a reviewed agronomic plan.
 */
export function buildFarmAlerts(sources: FarmAlertSources): FarmAlert[] {
  const blockCodes = new Map(sources.blocks.map(block => [block.id, block.code]));
  const blockCode = (blockId: number) => blockCodes.get(blockId) ?? `Bloque ${blockId}`;
  const problems = new Map(sources.problems.map(problem => [problem.code, problem]));
  const sanitaryKind = (code: string): FarmAlertKind => problems.get(code)?.category === 'PEST' ? 'PEST' : 'DISEASE';
  const problemName = (code: string, fallback?: string) => problems.get(code)?.name ?? fallback ?? code;
  const alerts: FarmAlert[] = [];

  const thresholdAlerts = sources.monitoringAlerts.filter(alert => alert.status === 'OPEN' && !alert.inspectionCanceledAt);
  const alertedPairs = new Set(thresholdAlerts.map(alert => `${alert.blockId}:${alert.problemCode}`));
  for (const alert of thresholdAlerts) {
    const kind = sanitaryKind(alert.problemCode);
    alerts.push({
      id: `monitoring-${alert.id}`, kind, level: 'HIGH', blockId: alert.blockId, blockCode: blockCode(alert.blockId),
      title: `${problemName(alert.problemCode)} sobre el umbral`,
      detail: `Incidencia de ${percent(alert.incidencePercent)} frente a un umbral de ${percent(alert.thresholdPercent)}.`,
      recommendation: kind === 'PEST'
        ? 'Confirma los conteos en una visita de seguimiento y registra la decisión técnica en la alerta antes de aplicar un control del plan aprobado.'
        : 'Programa una visita de seguimiento, confirma el diagnóstico y registra la decisión técnica en la alerta antes de aplicar un tratamiento del plan aprobado.',
      target: 'disease', occurredAt: alert.createdAt,
    });
  }

  const since = Date.parse(sources.today) - RECENT_FINDING_DAYS * dayMs;
  const latestFindings = new Map<string, Inspection>();
  for (const inspection of sources.inspections) {
    if (inspection.canceledAt || inspection.resolved || inspection.assessmentStatus === 'DISCARDED') continue;
    if (inspection.affectedPlants <= 0 || Date.parse(inspection.inspectedAt) < since) continue;
    const key = `${inspection.blockId}:${inspection.problemCode}`;
    const current = latestFindings.get(key);
    if (!current || inspection.inspectedAt > current.inspectedAt) latestFindings.set(key, inspection);
  }
  for (const [key, inspection] of latestFindings) {
    if (alertedPairs.has(key)) continue;
    const kind = sanitaryKind(inspection.problemCode);
    const confirmed = inspection.assessmentStatus === 'CONFIRMED';
    alerts.push({
      id: `inspection-${inspection.id}`, kind, level: 'MEDIUM', blockId: inspection.blockId, blockCode: blockCode(inspection.blockId),
      title: `${confirmed ? 'Hallazgo confirmado' : 'Sospecha'} de ${problemName(inspection.problemCode, inspection.problemName)}`,
      detail: `${inspection.affectedPlants} de ${inspection.inspectedPlants} plantas afectadas (${percent(inspection.incidencePercent)}) el ${dayOf(inspection.inspectedAt)}.`,
      recommendation: confirmed
        ? 'Mantén la visita de seguimiento programada y compara la incidencia antes de decidir un manejo del plan aprobado.'
        : 'Revisa la evidencia con el agrónomo para confirmar o descartar el diagnóstico en la próxima visita.',
      target: 'disease', occurredAt: inspection.inspectedAt,
    });
  }

  const latestAnalyses = new Map<number, Analysis>();
  for (const analysis of sources.analyses) {
    const current = latestAnalyses.get(analysis.blockId);
    if (!current || analysis.sampledOn > current.sampledOn || (analysis.sampledOn === current.sampledOn && analysis.id > current.id)) {
      latestAnalyses.set(analysis.blockId, analysis);
    }
  }
  for (const analysis of latestAnalyses.values()) {
    if (analysis.review?.decision === 'REJECTED') continue;
    const low = sources.interpret(analysis).interpretations.filter(item => item.status === 'LOW');
    if (!low.length) continue;
    alerts.push({
      id: `nutrient-${analysis.id}`, kind: 'NUTRIENT', level: 'MEDIUM', blockId: analysis.blockId, blockCode: blockCode(analysis.blockId),
      title: low.length === 1 ? `Posible deficiencia de ${nutrientNames[low[0].nutrient]}` : `Posible deficiencia de ${low.length} nutrientes`,
      detail: `${low.map(item => `${nutrientNames[item.nutrient]} ${item.value}`).join(', ')} por debajo del rango de referencia en el análisis del ${analysis.sampledOn}.`,
      recommendation: 'Revisa el análisis con el agrónomo y, si confirma la deficiencia, prepara un plan de fertilización revisado para el bloque.',
      target: 'fertilization', occurredAt: analysis.sampledOn,
    });
  }

  for (const sector of sources.sectors) {
    const below = sector.condition === 'BELOW_RANGE' || sector.sensorCondition === 'BELOW_RANGE';
    if (!below) continue;
    const reading = sector.latest ? ` Última lectura: ${sector.latest.value} el ${dayOf(sector.latest.recordedAt)}.` : '';
    alerts.push({
      id: `moisture-${sector.id}`, kind: 'IRRIGATION', level: 'HIGH', blockId: sector.blockId, blockCode: blockCode(sector.blockId),
      title: `Humedad bajo el rango en ${sector.name}`,
      detail: `La humedad está por debajo del límite configurado${sector.lowerBound == null ? '' : ` (${sector.lowerBound})`}.${reading}`,
      recommendation: 'Verifica la lectura en campo y programa un turno de riego para el sector si se confirma la falta de agua.',
      target: 'irrigation', occurredAt: sector.latest?.recordedAt ?? sources.today,
    });
  }

  const sectors = new Map(sources.sectors.map(sector => [sector.id, sector]));
  const latestBalances = new Map<number, IrrigationWaterBalance>();
  for (const balance of sources.waterBalances) {
    const current = latestBalances.get(balance.sectorId);
    if (!current || balance.balanceDate > current.balanceDate) latestBalances.set(balance.sectorId, balance);
  }
  for (const balance of latestBalances.values()) {
    if (balance.deficitMm == null || balance.deficitMm <= 0) continue;
    const sector = sectors.get(balance.sectorId);
    if (!sector) continue;
    alerts.push({
      id: `balance-${balance.id}`, kind: 'IRRIGATION', level: 'MEDIUM', blockId: sector.blockId, blockCode: blockCode(sector.blockId),
      title: `Déficit hídrico en ${sector.name}`,
      detail: `El balance del ${balance.balanceDate} registra un déficit de ${balance.deficitMm} mm.`,
      recommendation: 'Compara el déficit con la humedad medida y ajusta el próximo turno de riego del sector.',
      target: 'irrigation', occurredAt: balance.balanceDate,
    });
  }

  return sortFarmAlerts(alerts);
}

export function sortFarmAlerts(alerts: FarmAlert[]): FarmAlert[] {
  return [...alerts].sort((first, second) => first.level === second.level
    ? second.occurredAt.localeCompare(first.occurredAt)
    : first.level === 'HIGH' ? -1 : 1);
}
