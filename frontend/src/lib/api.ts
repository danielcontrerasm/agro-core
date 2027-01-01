import type { Profile, Farm, Field, Block, Row, Member, MemberAccessAction, MemberChange, DiseaseLayer, AnalyticsLayer, DashboardAnalytics, Task } from './types';
import type { Inspection, NewInspection, InspectionReview, InspectionReviewEntry, SanitaryProblem, InspectionTreatment, InspectionEvidence, NewTreatment, NewEvidence } from './inspections';
import { photoQuery } from './photos';
import type { Photo, PhotoTarget } from './photos';
import type { CatalogChange, CatalogUpdate, CropCatalog, CropVariety } from './catalog';
import type { GeometryChange, GeometryUpdate, LocationResource } from './location-geometry';
import type { CalendarRule, CalendarSuggestion, CalendarRequest } from './calendar';
import type { PreventiveMeasureTemplate, PreventiveAssignment, PreventiveEvidence, PreventiveAssignmentStatus, PreventiveAssigneeChange } from './preventive';
import type { HarvestCorrection, HarvestForecast, ProductionRecord, ProductionUnit } from './production';
import type { WaterUsageReport } from './analytics';
import { eventHistoryQuery, type EventFilters, type EventPage } from './event-history';
import { reportQuery, type FarmReport, type FinanceReport, type ReportFilters } from './farm-report';
import type { BlockSheet } from './block-sheet';
import type { InventoryReport, NutritionReport } from './input-reports';

export class ApiError extends Error {
  constructor(message: string, public status: number) { super(message); }
}

let csrf: { token: string; headerName: string } | undefined;

async function token() {
  const response = await fetch('/api/v1/auth/csrf', { credentials: 'include' });
  if (!response.ok) throw new ApiError('No se pudo preparar una sesión segura. Revisa la conexión al servidor.', response.status);
  csrf = await response.json();
  return csrf!;
}

export async function request<T>(path: string, method = 'GET', payload?: unknown, retry = true): Promise<T> {
  const headers: Record<string, string> = { Accept: 'application/json' };
  if (payload !== undefined && !(payload instanceof FormData)) headers['Content-Type'] = 'application/json';
  if (method !== 'GET') { const protection = csrf ?? await token(); headers[protection.headerName] = protection.token; }
  let response: Response;
  try {
    response = await fetch(`/api/v1${path}`, { method, credentials: 'include', headers, body: payload === undefined ? undefined : payload instanceof FormData ? payload : JSON.stringify(payload) });
  } catch { throw new ApiError('No hay conexión con el servidor. Tus cambios no se han guardado.', 0); }
  if (response.status === 403 && method !== 'GET' && retry) {
    await token();
    return request<T>(path, method, payload, false);
  }
  if (!response.ok) {
    const detail = await response.json().catch(() => ({}));
    const fallback: Record<number, string> = {
      400: 'Revisa los datos del formulario.', 401: 'La sesión expiró o las credenciales no son correctas.',
      403: 'No tienes permisos para realizar esta acción.', 404: 'No se encontró el recurso solicitado.',
      409: 'Ya existe un registro con estos datos.',
    };
    throw new ApiError(detail.detail || detail.message || fallback[response.status] || 'El servidor no pudo completar la solicitud.', response.status);
  }
  if (response.status === 204 || response.headers.get('content-length') === '0') return undefined as T;
  const text = await response.text();
  return text ? JSON.parse(text) as T : undefined as T;
}

function requireReport<T extends { farmId: number; from: string; until: string }>(report: T, farmId: number, { from, until }: ReportFilters) {
  if (report?.farmId !== farmId || report.from !== from || report.until !== until) {
    throw new Error('El servidor no devolvió el reporte de la finca y el periodo solicitados.');
  }
  return report;
}

function irrigationPageQuery(farmId: number, sectorId: string, limit: number, cursor?: string) {
  return new URLSearchParams({ farmId: String(farmId), limit: String(limit), ...(sectorId && { sectorId }), ...(cursor && { cursor }) });
}

export const api = {
  // With summaryDate, plans and executions carry only what the summary of that day needs, not the whole history.
  irrigation: (farmId: number, summaryDate: string) =>
    request<import('./irrigation').IrrigationData>(`/irrigation?farmId=${farmId}&summaryDate=${summaryDate}`),
  irrigationDay: (farmId: number, summaryDate: string) => request<Pick<import('./irrigation').IrrigationData, 'plans' | 'executions'>>(
    `/irrigation?farmId=${farmId}&include=PLANS,EXECUTIONS&summaryDate=${summaryDate}`),
  irrigationPlans: (farmId: number, sectorId: string, limit: number, cursor?: string) =>
    request<import('./irrigation').IrrigationPlanPage>(`/irrigation/plans?${irrigationPageQuery(farmId, sectorId, limit, cursor)}`),
  irrigationPlan: (planId: number) => request<import('./irrigation').IrrigationPlan>(`/irrigation/plans/${planId}`),
  irrigationExecutions: (farmId: number, sectorId: string, limit: number, cursor?: string) =>
    request<import('./irrigation').IrrigationExecutionPage>(`/irrigation/executions?${irrigationPageQuery(farmId, sectorId, limit, cursor)}`),
  // The full listing carries the whole irrigation history. The alerts only need these two collections.
  irrigationAlertSources: (farmId: number) => request<Pick<import('./irrigation').IrrigationData, 'sectors' | 'waterBalances'>>(
    `/irrigation?farmId=${farmId}&include=SECTORS,WATER_BALANCES`),
  irrigationReschedules: (planId: number) => request<import('./irrigation').IrrigationReschedule[]>(`/irrigation/plans/${planId}/reschedules`),
  irrigationAction: <T,>(path: string, payload?: unknown) => request<T>(`/irrigation/${path}`, 'POST', payload),
  irrigationUpdate: <T,>(path: string, payload: unknown) => request<T>(`/irrigation/${path}`, 'PATCH', payload),
  fertilization: (farmId: number) => request<import('./fertilization').FertilizationData>(`/fertilization?farmId=${farmId}`),
  fertilizerAction: <T,>(path: string, payload?: unknown) => request<T>(`/fertilization/${path}`, 'POST', payload),
  nutrientProfiles: (farmId: number) => request<import('./fertilization').NutrientReferenceProfile[]>(`/fertilization/profiles?farmId=${farmId}&includeInactive=true`),
  fertilizerProducts: (farmId: number) => request<import('./fertilization').FertilizerProduct[]>(`/fertilization/products?farmId=${farmId}&includeInactive=true`),
  planting: (farmId: number) => request<import('./planting').PlantingData>(`/planting?farmId=${farmId}`),
  plantingTimeline: (cycleId: number) => request<import('./planting-timeline').TimelineEntry[]>(`/planting/cycles/${cycleId}/timeline`),
  plantingPreparation: (cycleId: number) => request<import('./planting').Preparation>(`/planting/cycles/${cycleId}/preparation-task`),
  plantingAssignees: (farmId: number) => request<Pick<Member, 'userId' | 'name'>[]>(`/tasks/assignees?farmId=${farmId}`),
  productionRecords: (farmId: number, params = '') => request<ProductionRecord[]>(`/monitoring-records?farmId=${farmId}&recordType=HARVEST${params}`),
  sensorReadings: (deviceId: number, from: string) =>
    request<{ recordedAt: string; soilTemperature: number | null }[]>(`/sensors/${deviceId}/readings?${new URLSearchParams({ from })}`),
  harvestForecast: (farmId: number, crop: string, yieldUnit: ProductionUnit) =>
    request<HarvestForecast>(`/analytics/harvest-forecasts?${new URLSearchParams({ farmId: String(farmId), crop, yieldUnit })}`),
  createProductionRecord: (payload: unknown) => request<ProductionRecord>('/monitoring-records', 'POST', payload),
  updateProductionRecord: (id: number, payload: unknown) => request<ProductionRecord>(`/monitoring-records/${id}`, 'PATCH', payload),
  harvestCorrections: (id: number) => request<HarvestCorrection[]>(`/monitoring-records/${id}/corrections`),
  plantingAction: <T,>(path: string, payload?: unknown) => request<T>(`/planting/${path}`, 'POST', payload),
  photos: (target: PhotoTarget) => request<Photo[]>(`/photos?${photoQuery(target)}`),
  uploadPhoto: (target: PhotoTarget, blob: Blob, name: string) => {
    const form = new FormData(); form.append('file', blob, name);
    return request<Photo>(`/photos?${photoQuery(target)}`, 'POST', form);
  },
  sanitaryProblems: (farmId: number, includeInactive = false) => request<SanitaryProblem[]>(`/phytosanitary-problems?farmId=${farmId}${includeInactive ? '&includeInactive=true' : ''}`),
  createSanitaryProblem: (payload: unknown) => request<SanitaryProblem>('/phytosanitary-problems', 'POST', payload),
  updateSanitaryProblem: (code: string, payload: unknown) => request<SanitaryProblem>(`/phytosanitary-problems/${encodeURIComponent(code)}`, 'PATCH', payload),
  inspections: (farmId: number) => request<Inspection[]>(`/inspections?farmId=${farmId}`),
  inspection: (id: number) => request<Inspection>(`/inspections/${id}`),
  createInspection: (payload: NewInspection) => request<Inspection>('/inspections', 'POST', payload),
  inspectionReviews: (id: number) => request<InspectionReviewEntry[]>(`/inspections/${id}/reviews`),
  reviewInspection: (id: number, payload: InspectionReview) => request<Inspection>(`/inspections/${id}`, 'PATCH', payload),
  cancelInspection: (id: number, reason: string, version: number) => request<Inspection>(`/inspections/${id}/cancel`, 'POST', { reason, version }),
  inspectionTreatments: (id: number) => request<InspectionTreatment[]>(`/inspections/${id}/treatments`),
  addInspectionTreatment: (id: number, payload: NewTreatment) => request<InspectionTreatment>(`/inspections/${id}/treatments`, 'POST', payload),
  inspectionEvidence: (id: number) => request<InspectionEvidence[]>(`/inspections/${id}/evidence`),
  addInspectionEvidence: (id: number, payload: NewEvidence) => request<InspectionEvidence>(`/inspections/${id}/evidence`, 'POST', payload),
  preventiveMeasures: (farmId: number) => request<PreventiveMeasureTemplate[]>(`/preventive-measures?farmId=${farmId}`),
  createPreventiveMeasure: (payload: unknown) => request<PreventiveMeasureTemplate>('/preventive-measures', 'POST', payload),
  updatePreventiveMeasure: (id: number, payload: unknown) => request<PreventiveMeasureTemplate>(`/preventive-measures/${id}`, 'PUT', payload),
  deactivatePreventiveMeasure: (id: number) => request<void>(`/preventive-measures/${id}`, 'DELETE'),
  preventiveAssignments: (farmId: number, status?: PreventiveAssignmentStatus) => request<PreventiveAssignment[]>(`/preventive-assignments?farmId=${farmId}${status ? `&status=${status}` : ''}`),
  createPreventiveAssignment: (payload: unknown) => request<PreventiveAssignment>('/preventive-assignments', 'POST', payload),
  updatePreventiveAssignment: (id: number, payload: unknown) => request<PreventiveAssignment>(`/preventive-assignments/${id}`, 'PATCH', payload),
  changePreventiveAssignee: (id: number, assignedToUserId: number, version: number) => request<PreventiveAssignment>(`/preventive-assignments/${id}/assignee`, 'PUT', { assignedToUserId, version }),
  preventiveAssigneeChanges: (id: number) => request<PreventiveAssigneeChange[]>(`/preventive-assignments/${id}/assignee-changes`),
  preventiveEvidence: (id: number) => request<PreventiveEvidence[]>(`/preventive-assignments/${id}/evidence`),
  addPreventiveEvidence: (id: number, payload: unknown) => request<PreventiveEvidence>(`/preventive-assignments/${id}/evidence`, 'POST', payload),
  me: () => request<Profile>('/auth/me'),
  login: async (email: string, password: string) => { const profile = await request<Profile>('/auth/login', 'POST', { email, password }); csrf = undefined; return profile; },
  register: (name: string, email: string, password: string) => request('/auth/register', 'POST', { name, email, password }),
  // The server renews the session and its CSRF token.
  changePassword: async (currentPassword: string, newPassword: string) => {
    await request<void>('/auth/password', 'PUT', { currentPassword, newPassword }); csrf = undefined;
  },
  logout: async () => { await request('/auth/logout', 'POST'); csrf = undefined; },
  farms: () => request<Farm[]>('/farms'), fields: () => request<Field[]>('/fields'),
  blocks: () => request<Block[]>('/blocks'), rows: () => request<Row[]>('/rows'),
  cropCatalog: (farmId: number) => request<CropCatalog[]>(`/catalog/crops?farmId=${farmId}`),
  createCrop: (payload: unknown) => request<CropCatalog>('/catalog/crops', 'POST', payload),
  createVariety: (cropId: number, payload: unknown) => request<CropVariety>(`/catalog/crops/${cropId}/varieties`, 'POST', payload),
  updateCatalogEntry: (cropId: number, varietyId: number | null, payload: CatalogUpdate & { revision: number }) =>
    request<CropCatalog | CropVariety>(`/catalog/crops/${cropId}${varietyId == null ? '' : `/varieties/${varietyId}`}`, 'PUT', payload),
  catalogChanges: (cropId: number) => request<CatalogChange[]>(`/catalog/crops/${cropId}/changes`),
  plantingCalendars: (farmId: number) => request<CalendarRule[]>(`/planting-calendars?farmId=${farmId}`),
  plantingCalendarSuggestions: (farmId: number, cropId: number, varietyId?: number) => request<CalendarSuggestion[]>(`/planting-calendars/suggestions?farmId=${farmId}&cropId=${cropId}${varietyId ? `&varietyId=${varietyId}` : ''}`),
  createPlantingCalendar: (payload: CalendarRequest) => request<CalendarRule>('/planting-calendars', 'POST', payload),
  updatePlantingCalendar: (id: number, payload: CalendarRequest) => request<CalendarRule>(`/planting-calendars/${id}`, 'PUT', payload),
  deactivatePlantingCalendar: (id: number) => request<void>(`/planting-calendars/${id}`, 'DELETE'),
  eventHistory: (farmId: number, filters: EventFilters, limit: number, cursor?: string) =>
    request<EventPage>(`/events/history?${eventHistoryQuery(farmId, filters, limit, cursor)}`),
  tasks: () => request<Task[]>('/tasks'),
  updateTask: (task: Task, status: Task['status'], notes: string) => request<Task>(`/tasks/${task.id}`, 'PATCH', { status, notes, version: task.version }),
  taskChanges: (id: string) => request<import('./task-changes').TaskChangeHistory>(`/tasks/${id}/changes`),
  replanTask: (task: Task, { date, time, assigneeId, fieldId, blockId }: import('./task-changes').TaskPlan, reason: string) =>
    request<Task>(`/tasks/${task.id}/changes`, 'POST', { date, time, assigneeId, fieldId, blockId, reason, version: task.version }),
  cancelTask: (task: Task, reason: string) => request<Task>(`/tasks/${task.id}/cancel`, 'POST', { reason, version: task.version }),
  create: <T,>(resource: string, payload: unknown) => request<T>(`/${resource}`, 'POST', payload),
  reshape: (resource: LocationResource, id: number, payload: GeometryUpdate) => request<void>(`/${resource}/${id}/geometry`, 'PUT', payload),
  geometryChanges: (resource: LocationResource, id: number) => request<GeometryChange[]>(`/${resource}/${id}/geometry-changes`),
  remove: (resource: string, id: number) => request(`/${resource}/${id}`, 'DELETE'),
  members: (farmId: number) => request<Member[]>(`/farms/${farmId}/members`),
  team: (farmId: number) => request<Member[]>(`/farms/${farmId}/members?includeSuspended=true`),
  changeMemberAccess: (farmId: number, userId: number, action: MemberAccessAction) => request<Member>(`/farms/${farmId}/members/${userId}/${action}`, 'POST'),
  memberChanges: (farmId: number, beforeId?: number) => request<{ entries: MemberChange[]; nextBeforeId: number | null }>(
    `/farms/${farmId}/members/changes${beforeId ? `?beforeId=${beforeId}` : ''}`),
  assign: (farmId: number, email: string, role: string) => request<Member>(`/farms/${farmId}/members`, 'PUT', { email, role }),
  disease: (farmId: number) => request<DiseaseLayer>(`/map/rows/disease?farmId=${farmId}`),
  analyticsMap: (farmId: number, layer = 'conditions') => request<AnalyticsLayer>(`/analytics/map?farmId=${farmId}&layer=${layer}`),
  dashboardAnalytics: (farmId: number) => request<DashboardAnalytics>(`/analytics/dashboard?farmId=${farmId}`),
  waterUsageAnalytics: (farmId: number, from: string, until: string) => request<WaterUsageReport>(`/analytics/water-usage?farmId=${farmId}&from=${encodeURIComponent(from)}&until=${encodeURIComponent(until)}`),
  farmReport: async (farmId: number, filters: ReportFilters) =>
    requireReport(await request<FarmReport>(`/analytics/farm-report?${reportQuery(farmId, filters)}`), farmId, filters),
  financeReport: async (farmId: number, filters: ReportFilters) =>
    requireReport(await request<FinanceReport>(`/finances/report?${reportQuery(farmId, filters)}`), farmId, filters),
  nutritionReport: async (farmId: number, filters: ReportFilters) =>
    requireReport(await request<NutritionReport>(`/analytics/nutrition-report?${reportQuery(farmId, filters)}`), farmId, filters),
  inventoryReport: async (farmId: number, filters: ReportFilters) =>
    requireReport(await request<InventoryReport>(`/analytics/inventory-report?${reportQuery(farmId, { ...filters, fieldId: 0, blockId: 0 })}`), farmId, filters),
  blockSheet: async (farmId: number, blockId: number) => {
    const sheet = await request<BlockSheet>(`/analytics/block-sheet?farmId=${farmId}&blockId=${blockId}`);
    if (sheet?.farmId !== farmId || sheet.block?.blockId !== blockId) throw new Error('El servidor no devolvió la ficha del bloque solicitado.');
    return sheet;
  },
  sensorDevices: (farmId: number) => request('/sensors?farmId=' + farmId),
  alerts: (farmId: number, status = 'OPEN') => request('/alerts?farmId=' + farmId + '&status=' + status),
  media: (eventId: number) => request<{ id: number; kind: string; s3Key: string; contentType?: string }[]>(`/media?eventId=${eventId}`),
};
