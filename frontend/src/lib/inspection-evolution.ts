import { request } from './api';
import { demoSamplesForFocus, type InspectionSample } from './inspection-samples';
import { inspectionFocusIds, type Inspection, type InspectionTreatment } from './inspections';

export type EvolutionVisit = Pick<Inspection, 'parentInspectionId' | 'inspectedAt' | 'inspectedPlants'
  | 'affectedPlants' | 'incidencePercent' | 'severityPercent' | 'severityMethod' | 'affectedAreaHa'
  | 'assessmentStatus' | 'resolved' | 'canceledAt'> & {
  inspectionId: number;
  samples: Pick<InspectionSample, 'id' | 'reference' | 'matrix' | 'collectedAt'>[];
  treatments: Pick<InspectionTreatment, 'id' | 'occurredAt' | 'description' | 'product'>[];
};

export interface FocusEvolution {
  focusId: number;
  visits: EvolutionVisit[];
}

export const loadFocusEvolution = (inspectionId: number) =>
  request<FocusEvolution>(`/inspections/${inspectionId}/focus/evolution`);

export function demoFocusEvolution(inspection: Inspection, records: Inspection[]): FocusEvolution {
  const farmVisits = records.filter(visit => visit.farmId === inspection.farmId);
  const roots = inspectionFocusIds(farmVisits);
  const focusId = roots.get(inspection.id) ?? inspection.id;
  const samples = demoSamplesForFocus(inspection.farmId, focusId);
  const visits = farmVisits.filter(visit => roots.get(visit.id) === focusId)
    .sort((a, b) => Date.parse(a.inspectedAt) - Date.parse(b.inspectedAt) || a.id - b.id)
    .map(visit => ({
      ...visit, inspectionId: visit.id,
      samples: samples.filter(sample => sample.inspectionId === visit.id)
        .sort((a, b) => Date.parse(a.collectedAt) - Date.parse(b.collectedAt) || a.id - b.id),
      treatments: [...visit.treatments ?? []]
        .sort((a, b) => Date.parse(a.occurredAt) - Date.parse(b.occurredAt) || a.id - b.id),
    }));
  return { focusId, visits };
}
