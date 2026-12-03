import { ApiError, request } from './api';
import { readDemo, saveDemo } from './demo';
import { demoFocusId } from './inspection-focus';
import { inspectionDemoKey, type Inspection } from './inspections';
import { readDemoReport } from './laboratory-report-files';
import { demoPhotoList } from './photos';
import type { Role, User } from './types';

export const noticeStatusLabels = {
  DRAFT: 'Borrador', RECOMMENDED: 'Recomendado', AUTHORIZED: 'Autorizado', SENT: 'Enviado · pendiente de radicado',
  ACKNOWLEDGED: 'Con radicado', DISMISSED: 'Descartado', CANCELED: 'Cancelado',
};
export const noticeActionLabels = {
  RECOMMEND: 'Recomendar notificación', DISMISS: 'Descartar aviso', AUTHORIZE: 'Autorizar aviso',
  SEND: 'Registrar envío', ACKNOWLEDGE: 'Registrar radicado', CANCEL: 'Cancelar aviso',
};
export const noticeEventLabels: Record<NoticeAction, string> = {
  RECOMMEND: 'Notificación recomendada', DISMISS: 'Aviso descartado', AUTHORIZE: 'Aviso autorizado',
  SEND: 'Envío registrado', ACKNOWLEDGE: 'Radicado registrado', CANCEL: 'Aviso cancelado',
};
export type NoticeStatus = keyof typeof noticeStatusLabels;
export type NoticeAction = keyof typeof noticeActionLabels;
export interface EvidenceRef { kind: 'PHOTO' | 'EVIDENCE' | 'LAB_RESULT'; sourceId: string }
export interface NoticeEvidence extends EvidenceRef { inspectionId: number; label: string }
export interface NoticeDraft {
  authority: string; cause: string; protocol: string; protocolVersion: string; evidence: EvidenceRef[];
}
export interface NoticeStep {
  action: NoticeAction; reason?: string | null; channel?: string | null; occurredAt?: string | null; receiptReference?: string | null;
}
export interface NoticeEvent extends NoticeStep {
  id: number; version: number; inspectionId: number; occurredAt: string; recordedAt: string; recordedByUserId: number; recordedByName: string;
}
export interface FocusNotice extends Omit<NoticeDraft, 'evidence'> {
  id: number; focusId: number; inspectionId: number; blockId: number; rowId: number | null; problemCode: string;
  focusRevisionId: number | null; focusRevisionVersion: number | null; status: NoticeStatus; version: number;
  createdAt: string; createdByUserId: number; createdByName: string; evidence: NoticeEvidence[]; events: NoticeEvent[];
}
const path = (inspectionId: number) => `/inspections/${inspectionId}/focus/notices`;
export const noticesApi = {
  list: (visitId: number) => request<FocusNotice[]>(path(visitId)),
  evidence: (visitId: number) => request<NoticeEvidence[]>(`${path(visitId)}/evidence-options`),
  draft: (visitId: number, draft: NoticeDraft, requestId: string) =>
    request<FocusNotice>(path(visitId), 'POST', { ...draft, requestId }),
  record: (visitId: number, notice: FocusNotice, step: NoticeStep, requestId: string) =>
    request<FocusNotice>(`${path(visitId)}/${notice.id}/events`, 'POST', { ...step, version: notice.version, requestId }),
};

export const canPrepareNotice = (visit: Inspection) =>
  !visit.canceledAt && !visit.resolved && visit.assessmentStatus === 'SUSPECTED';

const nextActions: Record<NoticeStatus, NoticeAction[]> = {
  DRAFT: ['RECOMMEND', 'DISMISS', 'CANCEL'], RECOMMENDED: ['AUTHORIZE', 'CANCEL'], AUTHORIZED: ['SEND', 'CANCEL'],
  SENT: ['ACKNOWLEDGE'], ACKNOWLEDGED: [], DISMISSED: [], CANCELED: [],
};
function permitsAction(role: Role, action: NoticeAction) {
  if (action === 'RECOMMEND' || action === 'DISMISS') return role !== 'WORKER';
  return role === 'ADMIN' || role === 'SUPERVISOR';
}
export function allowedNoticeActions(role: Role, status: NoticeStatus) {
  return nextActions[status].filter(action => permitsAction(role, action));
}

export function validateNoticeDraft(input: NoticeDraft) {
  if (!input.cause.trim() || !input.authority.trim() || !input.protocol.trim() || !input.protocolVersion.trim()) {
    throw new Error('Completa el motivo, la autoridad y el protocolo con su versión.');
  }
  if (input.evidence.length > 50) throw new Error('Selecciona hasta 50 evidencias por aviso.');
  if (input.cause.length > 2000 || input.authority.length > 250 || input.protocol.length > 250 || input.protocolVersion.length > 100) {
    throw new Error('Revisa la longitud del motivo, la autoridad y el protocolo.');
  }
  if (new Set(input.evidence.map(item => `${item.kind}:${item.sourceId}`)).size !== input.evidence.length) {
    throw new Error('Selecciona cada evidencia una sola vez.');
  }
}

export function validateNoticeStep(notice: FocusNotice, step: NoticeStep) {
  if (['RECOMMEND', 'DISMISS', 'CANCEL'].includes(step.action) && !step.reason?.trim()) throw new Error('Indica el motivo de la actuación.');
  if (step.action === 'SEND' && !step.channel?.trim()) throw new Error('Indica el canal utilizado para el envío.');
  if (step.action === 'ACKNOWLEDGE' && !step.receiptReference?.trim()) throw new Error('Introduce el número de radicado.');
  if ((step.reason?.length ?? 0) > 2000 || (step.channel?.length ?? 0) > 150 || (step.receiptReference?.length ?? 0) > 250) {
    throw new Error('Revisa la longitud del motivo, el canal y el número de radicado.');
  }
  if (step.occurredAt) {
    const previous = notice.events.at(-1)?.occurredAt ?? notice.createdAt;
    const date = Date.parse(step.occurredAt);
    if (!Number.isFinite(date) || date < Date.parse(previous) || date > Date.now()) {
      throw new Error('La fecha debe estar entre la actuación anterior y la hora actual.');
    }
  }
}

export const inspectionNoticesDemoKey = 'inspection-notices';
type DemoRequest = { requestId: string; userId: number; body: string };
interface DemoNotice extends FocusNotice { farmId: number; requests: DemoRequest[] }
const storedNotices = () => readDemo<DemoNotice[]>(inspectionNoticesDemoKey, []);

export function demoFocusNotices(farmId: number, focusId: number): FocusNotice[] {
  return storedNotices().filter(item => item.farmId === farmId && item.focusId === focusId).sort((a, b) => b.id - a.id);
}

export async function demoNoticeEvidence(visit: Inspection, related: Inspection[]): Promise<NoticeEvidence[]> {
  const focusId = demoFocusId(visit, related);
  const visits = related.filter(item => item.farmId === visit.farmId && demoFocusId(item, related) === focusId);
  const options = await Promise.all(visits.map(async item => {
    const [photos, results] = await Promise.all([demoPhotoList({ inspectionId: item.id }),
      Promise.all((item.laboratoryResults ?? []).map(async result => {
        const report = await readDemoReport([visit.farmId, item.id, result.id]);
        return { kind: 'LAB_RESULT' as const, sourceId: String(result.id), inspectionId: item.id,
          label: [result.sampleReference, result.laboratory, result.resultOn, report?.metadata.originalName].filter(Boolean).join(' · ') };
      }))]);
    return [
      ...photos.map(photo => ({ kind: 'PHOTO' as const, sourceId: photo.id, inspectionId: item.id, label: photo.originalName })),
      ...(item.evidence ?? []).map(file => ({ kind: 'EVIDENCE' as const, sourceId: String(file.id), inspectionId: item.id, label: file.s3Key })),
      ...results,
    ];
  }));
  return options.flat().sort((a, b) => a.inspectionId - b.inspectionId || a.kind.localeCompare(b.kind) || a.sourceId.localeCompare(b.sourceId));
}

type DemoMutation = { draft: NoticeDraft } | { noticeId: number; version: number; step: NoticeStep };

export function writeDemoNotice(visit: Inspection, related: Inspection[], mutation: DemoMutation, requestId: string, role: Role, user: User) {
  async function persist() {
    const visits = readDemo<Inspection[]>(inspectionDemoKey, related);
    const current = visits.find(item => item.id === visit.id && item.farmId === visit.farmId);
    if (!current) throw new ApiError('Inspección no encontrada.', 404);
    const focusId = demoFocusId(current, visits);
    const stored = storedNotices();
    const focus = stored.filter(item => item.farmId === current.farmId && item.focusId === focusId);
    if ('step' in mutation && !permitsAction(role, mutation.step.action)) throw new ApiError('Tu rol no permite registrar esta actuación.', 403);
    const previous = 'draft' in mutation ? focus.find(item => item.requests[0].requestId === requestId)
      : focus.find(item => item.id === mutation.noticeId);
    const requests = 'draft' in mutation ? previous?.requests.slice(0, 1) : previous?.requests.slice(1);
    const replay = requests?.find(entry => entry.requestId === requestId);
    const body = JSON.stringify({ inspectionId: visit.id, mutation });
    if (previous && replay) {
      if (replay.userId === user.id && replay.body === body) return previous;
      throw new ApiError('El identificador de la solicitud ya se usó para otra actuación.', 409);
    }
    if (current.canceledAt) throw new ApiError('La inspección está anulada.', 409);
    const request = { requestId, body, userId: user.id };
    let saved: DemoNotice;
    if ('draft' in mutation) {
      if (!canPrepareNotice(current)) throw new ApiError('Solo se puede abrir un aviso desde una sospecha activa.', 409);
      validateNoticeDraft(mutation.draft);
      const options = mutation.draft.evidence.length ? await demoNoticeEvidence(current, visits) : [];
      const evidence = mutation.draft.evidence.map(ref => {
        const item = options.find(option => option.kind === ref.kind && option.sourceId === ref.sourceId);
        if (!item) throw new ApiError('Selecciona evidencias disponibles en este foco.', 400);
        return item;
      });
      saved = { ...mutation.draft, evidence, id: stored.reduce((max, item) => Math.max(max, item.id), 0) + 1,
        farmId: current.farmId, focusId, inspectionId: current.id, blockId: current.blockId, rowId: current.rowId ?? null,
        problemCode: current.problemCode, focusRevisionId: null, focusRevisionVersion: null,
        createdAt: new Date().toISOString(), createdByName: user.name, createdByUserId: user.id,
        status: 'DRAFT', version: 0, requests: [request], events: [] };
    } else {
      const notice = previous;
      if (!notice) throw new ApiError('Aviso no encontrado en este foco.', 404);
      const { step } = mutation;
      if (notice.version !== mutation.version) throw new ApiError('El aviso cambió. Revisa el historial actualizado.', 409);
      if (!nextActions[notice.status].includes(step.action)) throw new ApiError('La actuación no corresponde al estado actual del aviso.', 409);
      validateNoticeStep(notice, step);
      const now = new Date().toISOString();
      const version = notice.version + 1;
      const entry = { ...step, id: version, version, inspectionId: current.id, occurredAt: step.occurredAt ?? now,
        recordedAt: now, recordedByUserId: user.id, recordedByName: user.name };
      const next: Record<NoticeAction, NoticeStatus> = { RECOMMEND: 'RECOMMENDED', DISMISS: 'DISMISSED', AUTHORIZE: 'AUTHORIZED',
        SEND: step.receiptReference ? 'ACKNOWLEDGED' : 'SENT', ACKNOWLEDGE: 'ACKNOWLEDGED', CANCEL: 'CANCELED' };
      saved = { ...notice, version, status: next[step.action], events: [...notice.events, entry], requests: [...notice.requests, request] };
    }
    if (!saveDemo(inspectionNoticesDemoKey, [saved, ...stored.filter(item => item.id !== saved.id)])) {
      throw new Error('No se pudo guardar el aviso en este navegador.');
    }
    return saved;
  }
  return navigator.locks ? navigator.locks.request(inspectionNoticesDemoKey, persist) : persist();
}
