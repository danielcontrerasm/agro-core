import { ApiError, request } from './api';
import { readDemo, saveDemo } from './demo';
import type { Inspection } from './inspections';
import type { User } from './types';

export type CustodyEventType = 'TRANSFERRED' | 'DISPATCHED' | 'RECEIVED';
export type SampleStatus = 'COLLECTED' | 'DISPATCHED' | 'RECEIVED';
export const sampleStatusLabels: Record<SampleStatus, string> = {
  COLLECTED: 'Tomada', DISPATCHED: 'En tránsito', RECEIVED: 'Recibida en laboratorio',
};
export const custodyEventLabels: Record<CustodyEventType, string> = {
  TRANSFERRED: 'Entrega de custodia', DISPATCHED: 'Envío al laboratorio', RECEIVED: 'Recepción en laboratorio',
};

export interface SampleCollection {
  reference: string; matrix: string; origin: string; collectedAt: string; collectedBy: string;
}
export interface CustodyEntry {
  type: CustodyEventType; occurredAt: string; recipient: string; notes?: string | null;
}
interface Recorded {
  id: number; inspectionId: number; version: number; recordedByUserId: number; recordedByName: string; recordedAt: string;
}
export interface CustodyEvent extends CustodyEntry, Recorded { sender: string }
export interface InspectionSample extends SampleCollection, Recorded {
  focusId: number; status: SampleStatus; currentHolder: string; events: CustodyEvent[];
}

const base = (inspectionId: number) => `/inspections/${inspectionId}/focus/samples`;
export const inspectionSamplesApi = {
  list: (id: number) => request<InspectionSample[]>(base(id)),
  collect: (id: number, input: SampleCollection, requestId: string) =>
    request<InspectionSample>(base(id), 'POST', { ...input, requestId }),
  recordEvent: (id: number, sample: InspectionSample, input: CustodyEntry, requestId: string) =>
    request<InspectionSample>(`${base(id)}/${sample.id}/custody-events`, 'POST', { ...input, version: sample.version, requestId }),
};

export function allowedCustodyEvents(status: SampleStatus): CustodyEventType[] {
  if (status === 'COLLECTED') return ['TRANSFERRED', 'DISPATCHED'];
  if (status === 'DISPATCHED') return ['TRANSFERRED', 'RECEIVED'];
  return [];
}

export const inspectionSamplesDemoKey = 'inspection-samples';
interface DemoSample extends InspectionSample { farmId: number }

function allDemoSamples() { return readDemo<DemoSample[]>(inspectionSamplesDemoKey, []); }
export function demoSamplesForFocus(farmId: number, focusId: number): InspectionSample[] {
  return allDemoSamples().filter(sample => sample.farmId === farmId && sample.focusId === focusId);
}

function writeDemoSample(build: (stored: DemoSample[]) => DemoSample): Promise<DemoSample> {
  const persist = () => {
    const stored = allDemoSamples();
    const sample = build(stored);
    if (!saveDemo(inspectionSamplesDemoKey, [sample, ...stored.filter(item => item.id !== sample.id)])) {
      throw new Error('No se pudo guardar la muestra en este navegador.');
    }
    return sample;
  };
  // A transfer reads its sender and version from the latest chain, also across tabs.
  return navigator.locks ? navigator.locks.request(inspectionSamplesDemoKey, persist) : Promise.resolve().then(persist);
}

export function collectDemoSample(visit: Inspection, focusId: number, input: SampleCollection, user: User) {
  return writeDemoSample(stored => {
    if (stored.some(s => s.farmId === visit.farmId && s.focusId === focusId && s.reference === input.reference)) {
      throw new Error('Ya existe una muestra con esa referencia en este foco.');
    }
    return {
      ...input, id: stored.reduce((max, s) => Math.max(max, s.id), 0) + 1, farmId: visit.farmId, focusId, inspectionId: visit.id,
      version: 0, status: 'COLLECTED', currentHolder: input.collectedBy, events: [],
      recordedAt: new Date().toISOString(), recordedByName: user.name, recordedByUserId: user.id,
    };
  });
}

export function recordDemoCustodyEvent(visit: Inspection, sample: InspectionSample, input: CustodyEntry, user: User) {
  return writeDemoSample(stored => {
    const current = stored.find(s => s.id === sample.id && s.farmId === visit.farmId && s.focusId === sample.focusId);
    if (!current || current.version !== sample.version || !allowedCustodyEvents(current.status).includes(input.type)) {
      throw new ApiError('La custodia de esta muestra cambió. Consulta la cadena actualizada.', 409);
    }
    const version = current.version + 1;
    const event: CustodyEvent = {
      ...input, id: version, version, sender: current.currentHolder, inspectionId: visit.id,
      recordedAt: new Date().toISOString(), recordedByName: user.name, recordedByUserId: user.id,
    };
    const status = input.type === 'TRANSFERRED' ? current.status : input.type;
    return { ...current, version, status, currentHolder: input.recipient, events: [...current.events, event] };
  });
}
