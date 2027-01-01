import type { FarmAlert } from './farmAlerts';
import type { Inspection } from './inspections';
import type { MonitoringPlanSettings } from './inspection-monitoring';
import type { IrrigationSector } from './irrigation';
import type { HarvestForecast } from './production';

const MIN_VALIDATION_WEEKS = 8;
// Smaller changes do not alter crews or transport, even when they exceed the usual error.
const MIN_HARVEST_CHANGE = 0.1;
// Mean absolute error of the moisture model in its trial, in percentage points.
const MOISTURE_ERROR = 0.0866;
export const sigatokaCode = 'SIGATOKA';

const amount = (value: number) => value.toLocaleString('es-CO', { maximumFractionDigits: 1 });
const moistureText = (value: number) => value.toLocaleString('es-CO', { maximumFractionDigits: 2 });

export interface MoistureEstimate {
  sector: IrrigationSector;
  moisture: number;
  soilTemp: number;
  predicted: number;
}

export interface BlockPriority {
  blockId: number;
  incidence: number;
  threshold: number;
  margin: number;
  inspectedAt: string;
}

/** Compares next week with the recent average. The week in progress is skipped because its harvest already started. */
export function findHarvestChange(forecast: HarvestForecast) {
  const week = forecast.weeks[1];
  const average = forecast.recentWeeklyAverage;
  if (!week || week.mae == null || week.validationWeeks < MIN_VALIDATION_WEEKS || !average) return null;
  const change = week.quantity - average;
  if (Math.abs(change) <= week.mae || Math.abs(change) / average < MIN_HARVEST_CHANGE) return null;
  return { week, average, percent: Math.round(change / average * 100) };
}

export function buildHarvestAlerts(forecasts: HarvestForecast[]): FarmAlert[] {
  return forecasts.flatMap(forecast => {
    const change = findHarvestChange(forecast);
    if (!change) return [];
    const { week, average, percent } = change;
    const falls = percent < 0;
    const unit = forecast.yieldUnit;
    return [{
      id: `harvest-${forecast.crop}-${unit}-${week.weekStart}`, kind: 'HARVEST' as const, level: 'MEDIUM' as const, prediction: true,
      blockCode: 'Toda la finca', title: `${falls ? 'Menos' : 'Más'} cosecha de ${forecast.crop.toLowerCase()} la próxima semana`,
      detail: `Se esperan ${amount(week.quantity)} ${unit}, un ${Math.abs(percent)} % ${falls ? 'menos' : 'más'} que el promedio de las últimas cuatro semanas (${amount(average)} ${unit}). Error habitual: ${amount(week.mae!)} ${unit}. Datos hasta el ${forecast.historyThrough}.`,
      recommendation: falls
        ? 'Confirma en campo los racimos listos para corte y revisa cuadrillas, compromisos de venta y transporte.'
        : 'Confirma en campo los racimos listos para corte y revisa si alcanzan las cuadrillas, las cajas y el transporte.',
      target: 'harvest' as const, occurredAt: forecast.historyThrough,
    }];
  });
}

/** Only announces a crossing that has not been measured yet: a low reading already has its own alert. */
export function buildMoistureAlerts(estimates: MoistureEstimate[], blockCode: (id: number) => string): FarmAlert[] {
  return estimates.flatMap(({ sector, moisture, predicted }) => {
    if (sector.lowerBound == null || moisture < sector.lowerBound || sector.lowerBound - predicted <= MOISTURE_ERROR) return [];
    return [{
      id: `moisture-forecast-${sector.id}`, kind: 'IRRIGATION' as const, level: 'MEDIUM' as const, prediction: true,
      blockId: sector.blockId, blockCode: blockCode(sector.blockId),
      title: `La humedad de ${sector.name} bajaría del límite en una semana`,
      detail: `Estimación de ${moistureText(predicted)} % frente a un límite de ${moistureText(sector.lowerBound)} %. Hoy mide ${moistureText(moisture)} %. Modelo experimental, sin validar a campo abierto.`,
      recommendation: 'Mide de nuevo en campo antes de cambiar el riego. Esta estimación no indica cuánto ni cuándo regar.',
      target: 'irrigation' as const, occurredAt: sector.latest!.recordedAt,
    }];
  });
}

/** Orders the blocks to visit by how far the latest Sigatoka incidence is from the threshold of its plan. */
export function prioritizeSigatoka(plans: MonitoringPlanSettings[], inspections: Inspection[]): BlockPriority[] {
  return plans.flatMap(plan => {
    if (!plan.active || plan.problemCode !== sigatokaCode || plan.incidenceThresholdPercent == null) return [];
    const latest = inspections
      .filter(item => item.blockId === plan.blockId && item.problemCode === sigatokaCode && !item.canceledAt && item.assessmentStatus !== 'DISCARDED')
      .sort((first, second) => Date.parse(second.inspectedAt) - Date.parse(first.inspectedAt) || second.id - first.id)[0];
    if (!latest) return [];
    return [{
      blockId: plan.blockId, incidence: latest.incidencePercent, threshold: plan.incidenceThresholdPercent,
      margin: latest.incidencePercent - plan.incidenceThresholdPercent, inspectedAt: latest.inspectedAt,
    }];
  }).sort((first, second) => second.margin - first.margin);
}
