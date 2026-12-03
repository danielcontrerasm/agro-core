import type { Point, Polygon } from 'geojson';
import { request } from './api';
import { inspectionFocusIds, type Inspection } from './inspections';

export function demoFocusId(visit: Inspection, related: Inspection[]): number {
  return inspectionFocusIds(related.filter(item => item.farmId === visit.farmId)).get(visit.id) ?? visit.id;
}

export type FocusGeometry = Point | Polygon;
export type FocusVertex = [longitude: number, latitude: number];

export interface FocusRevision {
  id: number;
  focusId: number;
  inspectionId: number;
  blockId: number;
  rowId: number | null;
  problemCode: string;
  version: number;
  geometry: FocusGeometry;
  captureMethod: string;
  accuracyMeters: number | null;
  recordedAt: string;
  recordedByUserId: number;
  recordedByName: string;
}

export interface InspectionFocus {
  focusId: number;
  revisions: FocusRevision[];
}

export const focusHistory = (inspectionId: number) =>
  request<InspectionFocus>(`/inspections/${inspectionId}/focus`);

export const farmFocuses = (farmId: number) =>
  request<FocusRevision[]>(`/inspection-focuses?farmId=${farmId}`);

export function recordFocus(inspectionId: number, revision: {
  version: number; requestId: string; geometry: FocusGeometry; captureMethod: string; accuracyMeters: number | null;
}) {
  return request<FocusRevision>(`/inspections/${inspectionId}/focus/revisions`, 'POST', revision);
}
