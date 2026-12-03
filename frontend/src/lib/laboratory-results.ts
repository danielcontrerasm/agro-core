import { request } from './api';
import { validateReport } from './laboratory-report-files';

export const laboratoryOutcomes = {
  CONFIRMED: 'Confirmado por laboratorio',
  NOT_DETECTED: 'No detectado',
  INCONCLUSIVE: 'No concluyente',
} as const;

export type LaboratoryOutcome = keyof typeof laboratoryOutcomes;

export interface LaboratoryResultInput {
  sampleReference: string;
  laboratory: string;
  sampledOn: string;
  resultOn: string;
  outcome: LaboratoryOutcome;
  notes?: string | null;
  reportReference?: string | null;
}

export interface LaboratoryReport {
  originalName: string;
  sizeBytes: number;
  uploadedAt: string;
  uploadedByName: string;
  uploadedByUserId: number;
}

export interface LaboratoryResult extends LaboratoryResultInput {
  sampleId?: number | null;
  report?: LaboratoryReport | null;
  id: number;
  inspectionId: number;
  createdByUserId: number;
  createdByName: string;
  createdAt: string;
}

const sampleResultsPath = (inspectionId: number, sampleId: number) =>
  `/inspections/${inspectionId}/focus/samples/${sampleId}/laboratory-results`;
const resultPath = (result: LaboratoryResult) => `/inspections/${result.inspectionId}/laboratory-results/${result.id}`;

export const laboratoryResultsApi = {
  get: (result: LaboratoryResult) => request<LaboratoryResult>(resultPath(result)),
  forSample: (visitId: number, sampleId: number) => request<LaboratoryResult[]>(sampleResultsPath(visitId, sampleId)),
  recordForSample: (visitId: number, sampleId: number, result: Omit<LaboratoryResultInput, 'sampleReference' | 'sampledOn'> & {requestId: string}) =>
    request<LaboratoryResult>(sampleResultsPath(visitId, sampleId), 'POST', result),
  linkSample: (result: LaboratoryResult, sampleId: number) =>
    request<LaboratoryResult>(`${resultPath(result)}/sample`, 'PUT', { sampleId }),
  uploadReport: async (result: LaboratoryResult, file: File) => {
    const { name } = await validateReport(file);
    const form = new FormData();
    form.append('file', file, name);
    return request<LaboratoryResult>(`${resultPath(result)}/report`, 'POST', form);
  },
  downloadReport: async (result: LaboratoryResult) => {
    const response = await fetch(`/api/v1${resultPath(result)}/report`, { credentials: 'include' });
    if (!response.ok || response.headers.get('content-type')?.split(';')[0] !== 'application/pdf') {
      throw new Error('No se pudo descargar el informe. Comprueba la sesión y los permisos sobre la finca.');
    }
    return response.blob();
  },
  list: (inspectionId: number) =>
    request<LaboratoryResult[]>(`/inspections/${inspectionId}/laboratory-results`),
  record: (inspectionId: number, result: LaboratoryResultInput & { requestId: string }) =>
    request<LaboratoryResult>(`/inspections/${inspectionId}/laboratory-results`, 'POST', result),
};
