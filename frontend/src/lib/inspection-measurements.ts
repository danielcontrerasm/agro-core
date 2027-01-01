import { request } from './api';
import type { Inspection } from './inspections';

export type ObservationUnit = 'LEAVES' | 'TRAPS' | 'AREA';
export interface NewMeasurement {
  unit: ObservationUnit; observedAmount: number | null; evaluatedAmount: number | null;
  pendingTraps: number | null; method: string;
}
export interface InspectionMeasurement extends NewMeasurement {
  id: number; inspectionId: number; value: number | null; valueUnit: 'PERCENT' | 'CAPTURES_PER_TRAP';
  measuredAt: string; createdByUserId: number; authorName: string;
}

export const observationUnits: Record<ObservationUnit, { title: string; observed: string; evaluated: string; value: string }> = {
  LEAVES: { title: 'Hojas', observed: 'Hojas afectadas', evaluated: 'Hojas evaluadas', value: '% por hojas' },
  TRAPS: { title: 'Trampas', observed: 'Capturas en trampas revisadas', evaluated: 'Trampas revisadas', value: 'capturas por trampa revisada' },
  AREA: { title: 'Área', observed: 'Área afectada (ha)', evaluated: 'Área evaluada (ha)', value: '% por área' },
};

const path = (inspectionId: number) => `/inspections/${inspectionId}/measurements`;
export const measurementsApi = {
  list: (inspectionId: number) => request<InspectionMeasurement[]>(path(inspectionId)),
  record: (inspectionId: number, input: NewMeasurement) => request<InspectionMeasurement>(path(inspectionId), 'POST', input),
};

/** Rounds an area to the six decimals that a measurement admits, as the server does. */
export function measurableArea(areaHa: number) {
  return Number(areaHa.toFixed(6));
}

/** Applies the rules that depend on several fields; the inputs already limit each one. */
export function checkMeasurement({ unit, observedAmount, evaluatedAmount, pendingTraps }: NewMeasurement) {
  if (unit !== 'TRAPS') {
    if (observedAmount == null) throw new Error('Indica la cantidad afectada.');
    if (evaluatedAmount != null && observedAmount > evaluatedAmount) throw new Error('La cantidad afectada no puede superar la evaluada.');
  } else if (observedAmount == null) {
    if (evaluatedAmount != null) throw new Error('Indica las capturas de las trampas revisadas, incluso si son cero.');
    if (pendingTraps == null) throw new Error('Indica las capturas o las trampas sin revisión.');
  }
}

export function demoMeasurement(inspection: Inspection, input: NewMeasurement, author: { id: number; name: string }): InspectionMeasurement {
  const saved = inspection.measurements ?? [];
  if (saved.some(item => item.unit === input.unit && item.method === input.method)) {
    throw new Error('La visita ya tiene una medición con esa unidad y ese método.');
  }
  const { observedAmount, evaluatedAmount, unit } = input;
  return {
    ...input, id: Math.max(0, ...saved.map(item => item.id)) + 1, inspectionId: inspection.id,
    value: observedAmount == null || evaluatedAmount == null ? null : observedAmount * (unit === 'TRAPS' ? 1 : 100) / evaluatedAmount,
    valueUnit: unit === 'TRAPS' ? 'CAPTURES_PER_TRAP' : 'PERCENT',
    measuredAt: inspection.inspectedAt, createdByUserId: author.id, authorName: author.name,
  };
}
