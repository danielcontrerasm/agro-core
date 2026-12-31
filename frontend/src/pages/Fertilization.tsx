import { useEffect, useRef, useState } from 'react';
import type { FormEvent, ReactNode } from 'react';
import { ArrowRight, CalendarDays, ClipboardCheck, ClipboardList, Download, FilePlus2, FlaskConical, History, Layers3, LayoutDashboard, PackageCheck, Plus, Sprout } from 'lucide-react';
import { useApp } from '../context';
import { api, ApiError, request } from '../lib/api';
import { saveDemo } from '../lib/demo';
import { localDate, csvCell, number, statusLabels } from '../lib/domain';
import { farmBusinessTimeZone, farmDateTimeInput, farmInputInstant } from '../lib/farm-business-date';
import { nutrientNames, units, doseUnits, quantityUnit, coverageUnit, pendingFertilizerQuantity, totalQuantity, planLabels, recurrenceLabels, fertilizationKey, readFertilizationDemo, interpretAnalysis, nutrientStatusTones } from '../lib/fertilization';
import type { Analysis, FertilizerProduct, FertilizationPlan, FertilizationApplication, FertilizationData, FertilizationTask, SoilResult, Nutrient, NutrientInterpretation, NutrientReferenceProfile } from '../lib/fertilization';
import type { Member, PolygonGeometry, Task } from '../lib/types';
import { demoInspections, inspectionDemoKey } from '../lib/inspections';
import { readDemo } from '../lib/demo';
import { Badge, Modal, Notice, Panel } from '../components/ui';
import PhotoGallery from '../components/PhotoGallery';
import FertilizationContext from '../components/FertilizationContext';
import FertilizationOverview from '../components/FertilizationOverview';
import ApplicationLotSelect, { ApplicationProductSelect, useApplicationLots } from '../components/ApplicationLotSelect';
import FertilizationPlanCoverage, { FertilizationFarmCoverage } from '../components/FertilizationPlanCoverage';
import FertilizationOccurrenceForm, { type OccurrenceAction } from '../components/FertilizationOccurrenceForm';
import FertilizationCorrectionForm from '../components/FertilizationCorrectionForm';
import FertilizationApplicationCoverage, { FertilizationApplicationCoverageMap } from '../components/FertilizationApplicationCoverage';
import SampleLocationFields, { SampleLocationMap } from '../components/SampleLocationFields';
import '../fertilization.css';

type Editor = { kind: 'analysis' } | { kind: 'profile'; profile?: NutrientReferenceProfile } | { kind: 'product'; product?: FertilizerProduct } | { kind: 'review'; analysis: Analysis } | { kind: 'plan'; sample?: Analysis } | { kind: 'application' | 'approve' | 'cancel' | 'followup'; plan: FertilizationPlan };
type OccurrenceEditor = { planId: number; taskId: number; action: OccurrenceAction; version: number; operationId: string };
const empty: FertilizationData = { analyses: [], plans: [], applications: [] };
const fertilizationTabs = [
  { id: 'overview', label: 'Resumen', icon: LayoutDashboard },
  { id: 'analyses', label: 'Análisis', icon: FlaskConical },
  { id: 'plans', label: 'Planes', icon: ClipboardList },
  { id: 'applications', label: 'Aplicaciones', icon: Sprout },
] as const;
const editorTitles: Record<Editor['kind'], string> = {
  analysis: 'Nuevo análisis',
  profile: 'Nuevo perfil nutricional',
  product: 'Nuevo producto fertilizante',
  review: 'Revisión técnica del análisis',
  plan: 'Nuevo plan de fertilización',
  application: 'Registrar aplicación',
  followup: 'Seguimiento técnico',
  approve: 'Aprobar plan',
  cancel: 'Anular plan',
};
function isRejected(failure: unknown): failure is ApiError {
  return failure instanceof ApiError && failure.status >= 400 && failure.status < 500;
}
function editorTitle(editor: Editor) {
  if (editor.kind === 'profile' && editor.profile) return 'Editar perfil nutricional';
  if (editor.kind === 'product' && editor.product) return 'Editar producto fertilizante';
  return editorTitles[editor.kind];
}
const shortDate = (date: string, timeZone?: string) => new Date(date.length === 10 ? `${date}T00:00:00` : date).toLocaleDateString('es-CO', { day: 'numeric', month: 'short', year: 'numeric', timeZone });
const timeLabel = (date: string, timeZone?: string) => new Date(date).toLocaleTimeString('es-CO', { hour: '2-digit', minute: '2-digit', timeZone });
const formatCop = (amount: number) => `${number(amount, 2)} COP`;

function FormSection({ title, children }: { title: string; children: ReactNode }) {
  return <fieldset className="fertilization-form-section"><legend>{title}</legend><div className="fertilization-form-grid">{children}</div></fieldset>;
}

function RecordDetails({ entries }: { entries: [string, ReactNode][] }) {
  return <dl className="detail-list farm-work-details">{entries.map(([label, value]) => <div key={label}><dt>{label}</dt><dd>{value}</dd></div>)}</dl>;
}

function RecordNotes({ title, children }: { title: string; children: ReactNode }) {
  return <div className="fertilization-record-notes"><h4>{title}</h4><p>{children}</p></div>;
}

function RecordContext({ icon: Icon, title, subtitle, children }: { icon: typeof Sprout; title: string; subtitle: string; children?: ReactNode }) {
  return <div className="farm-work-context">
    <span className="farm-work-context-icon"><Icon size={24} /></span>
    <div className="fertilization-context-copy"><strong>{title}</strong><small>{subtitle}</small></div>
    {children && <div className="farm-work-context-amount">{children}</div>}
  </div>;
}

function PlanProgress({ plan }: { plan: FertilizationPlan }) {
  const progress = plan.totalQuantity > 0 ? Math.min(100, Math.round(plan.appliedQuantity / plan.totalQuantity * 100)) : 0;
  return <div className="fertilization-progress">
    <strong>{plan.totalQuantity} / {plan.appliedQuantity} {quantityUnit(plan.doseUnit)}</strong>
    <progress max={100} value={progress} aria-label="Porcentaje de la cantidad aplicada" />
    {Boolean(plan.canceledQuantity) && <small>{number(pendingFertilizerQuantity(plan), 6)} {quantityUnit(plan.doseUnit)} pendientes · {number(plan.canceledQuantity ?? 0, 6)} {quantityUnit(plan.doseUnit)} cancelados</small>}
  </div>;
}

function InterpretationBadge({ interpretation }: { interpretation: NutrientInterpretation }) {
  return <Badge tone={nutrientStatusTones[interpretation.status]}>{interpretation.label}</Badge>;
}

function AnalysisInterpretation({ analysis, crop, demo }: { analysis: Analysis; crop?: string; demo: boolean }) {
  const summary = interpretAnalysis(analysis, crop, demo);
  const profile = summary.interpretations.find(item => item.profileName);
  const detail = summary.attention ? `${summary.attention} resultado${summary.attention === 1 ? '' : 's'} por revisar` : `${summary.adequate} resultado${summary.adequate === 1 ? '' : 's'} en rango`;
  const representative = summary.interpretations.find(item => item.status === 'LOW' || item.status === 'HIGH') ?? summary.interpretations[0];
  return <div className="nutrient-interpretation-summary">{representative && <InterpretationBadge interpretation={representative} />}{summary.adequate + summary.attention > 0 && <span>{detail}</span>}{summary.unknown > 0 && <small>{summary.unknown} sin interpretar</small>}{profile && <small>{profile.profileName} · requiere revisión técnica</small>}</div>;
}

function AnalysisInterpretationDetails({ analysis, crop, demo, canReview, onReview }: { analysis: Analysis; crop?: string; demo: boolean; canReview: boolean; onReview: () => void }) {
  const summary = interpretAnalysis(analysis, crop, demo);
  const profile = summary.interpretations.find(item => item.profileName);
  return <Panel title="Interpretación preliminar" action={canReview && <button className="button small" onClick={onReview}>{analysis.review ? 'Actualizar revisión' : 'Registrar revisión'}</button>}>
    <p className="muted">{demo ? 'Interpretación con un perfil ilustrativo.' : 'Los estados interpretados usan el perfil nutricional de la finca.'}</p>
    <div className="table-wrap"><table>
      <thead><tr><th scope="col">Parámetro</th><th scope="col">Estado</th><th scope="col">Fundamento</th></tr></thead>
      <tbody>{summary.interpretations.map(interpretation => <tr key={interpretation.nutrient}>
        <td><strong>{nutrientNames[interpretation.nutrient]}</strong><small>{interpretation.value} {units[interpretation.unit]}</small></td>
        <td><InterpretationBadge interpretation={interpretation} /></td><td>{interpretation.reason}</td>
      </tr>)}</tbody>
    </table></div>
    {profile && <p className="muted">{profile.profileName} · {profile.profileVersion}. {profile.source}</p>}
    {analysis.review && <RecordNotes title={analysis.review.decision === 'CONFIRMED' ? 'Revisión confirmada' : analysis.review.decision === 'REJECTED' ? 'Revisión rechazada' : 'Requiere seguimiento'}>{analysis.review.notes} · Usuario #{analysis.review.reviewedBy}</RecordNotes>}
  </Panel>;
}

export default function Fertilization({ onHistory }: { onHistory: () => void }) {
  const app = useApp();
  const { mode, farmId, data, role, profile, notify } = app;
  const demo = mode === 'demo';
  const applicationTimeZone = demo ? undefined : farmBusinessTimeZone;
  const manager = role === 'ADMIN' || role === 'SUPERVISOR';
  const agronomic = role === 'ADMIN' || role === 'SUPERVISOR' || role === 'AGRONOMIST';
  const [records, setRecords] = useState<FertilizationData>(empty);
  const [referenceProfiles, setReferenceProfiles] = useState<NutrientReferenceProfile[]>([]);
  const [products, setProducts] = useState<FertilizerProduct[]>([]);
  const [members, setMembers] = useState<Member[]>([]);
  const [inspectionOptions, setInspectionOptions] = useState<{ id: number; blockId: number; problemCode: string }[]>([]);
  const [tab, setTab] = useState<typeof fertilizationTabs[number]['id']>('overview');
  const [blockFilter, setBlockFilter] = useState('');
  const [choosingApplication, setChoosingApplication] = useState(false);
  const [editor, setEditor] = useState<Editor>();
  const [occurrenceEditor, setOccurrenceEditor] = useState<OccurrenceEditor>();
  const [correctingId, setCorrectingId] = useState<number>();
  const [detail, setDetail] = useState<Analysis | FertilizationPlan | FertilizationApplication>();
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState('');
  const [photoBusy, setPhotoBusy] = useState(false);
  const [sampleBlockId, setSampleBlockId] = useState<number>();
  const [applicationInput, setApplicationInput] = useState<{
    occurredAt: string; lotId?: number; taskId?: number; operationId: string; coverageGeometry?: PolygonGeometry | null;
  }>({ occurredAt: '', operationId: '' });
  // Operations sent without a confirmed result. Sending one again recovers the record if it was saved.
  const unconfirmedOperations = useRef(new Map<number, string>());
  const planToApply = editor?.kind === 'application' ? editor.plan : undefined;
  const applicationLots = useApplicationLots(!demo && (planToApply || editor?.kind === 'plan') ? farmId : undefined, {
    productId: planToApply?.inventoryProductId,
    productName: planToApply?.product,
    unit: planToApply && quantityUnit(planToApply.doseUnit),
    appliedOn: applicationInput.occurredAt.slice(0, 10),
  });
  const selectedLot = applicationLots.lots.find(lot => lot.id === applicationInput.lotId);
  useEffect(() => {
    let active = true; setLoading(true); setError(''); setLoadError(''); setRecords(empty); setDetail(undefined); setEditor(undefined); setOccurrenceEditor(undefined); setChoosingApplication(false);
    const inspections = demo ? Promise.resolve(readDemo(inspectionDemoKey, demoInspections())) : api.inspections(farmId);
    const people = demo ? Promise.resolve([{ userId: 1, name: profile.user.name, email: profile.user.email, role: 'ADMIN' as const }, { userId: 2, name: 'María González', email: 'maria@demo.local', role: 'WORKER' as const }]) : manager ? api.members(farmId) : Promise.resolve([]);
    Promise.all([demo ? Promise.resolve(readFertilizationDemo()) : api.fertilization(farmId), people, inspections, demo ? Promise.resolve([] as NutrientReferenceProfile[]) : api.nutrientProfiles(farmId), demo ? Promise.resolve([] as FertilizerProduct[]) : api.fertilizerProducts(farmId)]).then(([result, users, inspections, profiles, products]) => {
      if (active) { setRecords(result); setMembers(users); setInspectionOptions(inspections.filter(inspection => !inspection.canceledAt)); setReferenceProfiles(profiles); setProducts(products); }
    }).catch(failure => { if (active) setLoadError(failure instanceof Error ? failure.message : 'No se pudo cargar la fertilización.'); }).finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [demo, farmId, manager, profile.user.id, profile.user.name, profile.user.email]);
  function persist(next: FertilizationData) {
    if (!saveDemo(fertilizationKey, next)) throw new Error('No se pudo guardar la demostración. Libera almacenamiento e inténtalo de nuevo.');
    setRecords(next);
  }
  async function reload() { if (!demo) setRecords(await api.fertilization(farmId)); }
  async function action(operation: () => Promise<void>) {
    setBusy(true); setError('');
    try { await operation(); setEditor(undefined); try { await reload(); } catch { throw new Error('El registro se guardó, pero no se pudo actualizar la vista. Recarga la página; no repitas la creación.'); } notify('Registro de fertilización guardado.'); }
    catch (failure) { setError(failure instanceof Error ? failure.message : 'No se pudo guardar.'); }
    finally { setBusy(false); }
  }
  async function toggleProduct(product: FertilizerProduct) {
    await action(async () => {
      const saved = await api.fertilizerAction<FertilizerProduct>(`products/${product.id}/${product.active ? 'deactivate' : 'activate'}`, { revision: product.revision });
      setProducts(previous => previous.map(item => item.id === saved.id ? saved : item));
    });
  }
  async function toggleProfile(item: NutrientReferenceProfile) {
    await action(async () => {
      const saved = await api.fertilizerAction<NutrientReferenceProfile>(`profiles/${item.id}/${item.active ? 'deactivate' : 'activate'}`, { revision: item.revision });
      setReferenceProfiles(previous => previous.map(profile => profile.id === saved.id ? saved : profile));
    });
  }
  async function saveCorrection(id: number, correction: Record<string, unknown>) {
    setBusy(true);
    setError('');
    try {
      setDetail(await api.fertilizerAction<FertilizationApplication>(`applications/${id}/corrections`, correction).catch(failure => {
        throw isRejected(failure) ? failure
          : new Error('No se pudo confirmar si la corrección quedó guardada. Vuelve a guardarla con los mismos datos: si ya se registró, se recupera el mismo registro.');
      }));
      setCorrectingId(undefined);
      notify('Corrección registrada.');
      const updates = await Promise.allSettled([reload(), app.refresh(true)]);
      if (updates.some(update => update.status === 'rejected')) setError('La corrección se guardó. Recarga la página para actualizar el plan y los saldos.');
    } finally {
      setBusy(false);
    }
  }
  async function saveApplication(planId: number, payload: { operationId: string } & Record<string, unknown>) {
    unconfirmedOperations.current.set(planId, payload.operationId);
    try {
      const saved = await api.fertilizerAction<FertilizationApplication>(`plans/${planId}/applications`, payload);
      unconfirmedOperations.current.delete(planId);
      return saved;
    } catch (failure) {
      if (isRejected(failure)) {
        // Other rejections, such as an expired session, do not tell whether an earlier attempt was saved.
        if (failure.status === 409) unconfirmedOperations.current.delete(planId);
        throw failure;
      }
      const current = await api.fertilization(farmId).catch(() => undefined);
      const saved = current?.applications.find(item => item.planId === planId && item.operationId === payload.operationId);
      if (saved) {
        unconfirmedOperations.current.delete(planId);
        return saved;
      }
      throw new Error('No se pudo confirmar si la aplicación quedó guardada. Vuelve a guardarla con los mismos datos: si ya se registró, se recupera el mismo registro.');
    }
  }
  const blockLabel = (id: number) => data.blocks.find(block => block.id === id)?.code ?? `Bloque #${id}`;
  const memberName = (id: number) => id === profile.user.id ? profile.user.name : members.find(member => member.userId === id)?.name ?? `Usuario #${id}`;
  const activeBlockFilter = data.blocks.some(block => String(block.id) === blockFilter) ? blockFilter : '';
  const selectedBlock = (id: number) => !activeBlockFilter || id === Number(activeBlockFilter);
  const analyses = records.analyses.filter(analysis => data.blocks.some(block => block.id === analysis.blockId));
  const plans = records.plans.filter(plan => data.blocks.some(block => block.id === plan.blockId));
  const applications = records.applications.filter(application => plans.some(plan => plan.id === application.planId));

  function remainingForTask(plan: FertilizationPlan, taskId?: number) {
    if (taskId == null) return pendingFertilizerQuantity(plan);
    const saved = plan.tasks?.find(task => task.taskId === taskId)?.pendingQuantity;
    if (saved != null) return saved;
    const occurrences = plan.tasks?.length ?? 0;
    const total = plan.recurrence && plan.recurrence !== 'NONE' && occurrences
      ? plan.totalQuantity / occurrences - applications.filter(item => item.planId === plan.id && item.taskId === taskId).reduce((sum, item) => sum + item.quantity, 0)
      : pendingFertilizerQuantity(plan);
    return Math.max(0, Number(total.toFixed(6)));
  }
  function taskCanApply(taskId: number) {
    return app.tasks.some(task => task.id === String(taskId) && !task.fertilizationCanceled
      && (manager || task.assigneeId === profile.user.id) && ['pending', 'progress'].includes(task.status));
  }
  function availableOccurrences(plan: FertilizationPlan) {
    return (plan.tasks ?? []).filter(task => !task.canceledQuantity && taskCanApply(task.taskId) && remainingForTask(plan, task.taskId) > 0);
  }
  const remaining = planToApply ? remainingForTask(planToApply, applicationInput.taskId) : 0;
  function exportCsv() {
    const rows = [['Plan', 'Bloque', 'Estado', 'Producto', 'Programado', 'Aplicado', 'Unidad', 'Seguimiento'], ...plans.filter(plan => selectedBlock(plan.blockId)).map(plan => [plan.id, blockLabel(plan.blockId), planLabels[plan.status], plan.product, plan.totalQuantity, plan.appliedQuantity, quantityUnit(plan.doseUnit), plan.followUpOn])];
    const url = URL.createObjectURL(new Blob(['\uFEFF' + rows.map(row => row.map(csvCell).join(',')).join('\r\n')], { type: 'text/csv;charset=utf-8' }));
    const anchor = document.createElement('a'); anchor.href = url; anchor.download = 'fertilizacion.csv'; anchor.click(); setTimeout(() => URL.revokeObjectURL(url), 1000);
  }
  function demoOccurrenceTasks(plan: FertilizationPlan) {
    const date = new Date(`${plan.scheduledOn}T00:00:00Z`);
    const last = plan.recurrenceUntil && plan.recurrenceUntil >= plan.scheduledOn ? plan.recurrenceUntil : plan.scheduledOn;
    const firstId = app.tasks.reduce((id, task) => Math.max(id, Number(task.id) + 1 || 0), Date.now());
    const quantity = totalQuantity(plan.dose, plan.coverage, plan.doseUnit);
    const tasks: Task[] = [];
    for (let occurrence = plan.scheduledOn; occurrence <= last && tasks.length < 106; occurrence = date.toISOString().slice(0, 10)) {
      tasks.push({ id: String(firstId + tasks.length), farmId, blockId: plan.blockId, assigneeId: plan.assigneeId,
        assignee: memberName(plan.assigneeId), title: `Fertilización #${plan.id} · ${plan.product}`,
        activity: 'fertilization', date: occurrence, time: plan.scheduledTime, priority: 'Media', status: 'pending', version: 0,
        instructions: `Plan aprobado #${plan.id}. ${plan.dose} ${doseUnits[plan.doseUnit]}; ${plan.coverage} ${coverageUnit(plan.doseUnit)}. Total ${quantity} ${quantityUnit(plan.doseUnit)}. ${plan.method}.` });
      if (plan.recurrence === 'MONTHLY') {
        const day = date.getUTCDate();
        date.setUTCMonth(date.getUTCMonth() + 1, 1);
        const end = new Date(date);
        end.setUTCMonth(end.getUTCMonth() + 1, 0);
        date.setUTCDate(Math.min(day, end.getUTCDate()));
      } else if (plan.recurrence === 'WEEKLY' || plan.recurrence === 'BIWEEKLY') {
        date.setUTCDate(date.getUTCDate() + (plan.recurrence === 'WEEKLY' ? 7 : 14));
      } else break;
    }
    return { tasks, plan: { ...plan, taskId: Number(tasks[0]?.id), version: plan.version + 1,
      tasks: tasks.map(task => ({ taskId: Number(task.id), occurrenceOn: task.date })), totalQuantity: quantity * tasks.length } };
  }
  async function generateTask(plan: FertilizationPlan) {
    await action(async () => {
      if (!demo) {
        const saved = await api.fertilizerAction<FertilizationPlan>(`plans/${plan.id}/task`);
        if (detail && 'product' in detail && detail.id === plan.id) setDetail(saved);
        await app.refresh(true);
        return;
      }
      if (plan.taskId) return;
      const { plan: saved, tasks } = demoOccurrenceTasks(plan);
      persist({ ...records, plans: records.plans.map(item => item.id === plan.id ? saved : item) });
      if (detail && 'product' in detail && detail.id === plan.id) setDetail(saved);
      app.setTasks(previous => [...previous, ...tasks]);
    });
  }
  async function assignOccurrence(event: FormEvent<HTMLFormElement>, plan: FertilizationPlan, task: Task) {
    event.preventDefault();
    if (busy || task.status !== 'pending') return;
    const assigneeId = Number(new FormData(event.currentTarget).get('assignee'));
    if (assigneeId === task.assigneeId) return;
    await action(async () => {
      if (!demo) {
        await request<void>(`/fertilization/plans/${plan.id}/tasks/${task.id}/assignment`, 'PATCH', { assigneeId, version: task.version ?? 0 });
        await app.refresh(true).catch(() => setError('La tarea se reasignó. Actualiza la finca para consultar el responsable.'));
        return;
      }
      app.setTasks(previous => previous.map(item => item.id === task.id
        ? { ...item, assigneeId, assignee: memberName(assigneeId), version: (item.version ?? 0) + 1 }
        : item));
    });
  }
  function editOccurrence(planId: number, task: FertilizationTask, action: OccurrenceAction) {
    if (task.version == null) return;
    setOccurrenceEditor({ planId, taskId: task.taskId, action, version: task.version, operationId: crypto.randomUUID() });
  }
  async function saveOccurrence(change: OccurrenceEditor, reason: string, scheduledOn?: string) {
    setBusy(true);
    setError('');
    try {
      const saved = await api.fertilizerAction<FertilizationTask>(
        `plans/${change.planId}/occurrences/${change.taskId}/${change.action}`,
        { operationId: change.operationId, version: change.version, reason, scheduledOn },
      );
      const updatePlan = (plan: FertilizationPlan) => {
        if (plan.id !== change.planId) return plan;
        const previous = plan.tasks?.find(task => task.taskId === saved.taskId);
        const canceledQuantity = Number(((plan.canceledQuantity ?? 0) + (saved.canceledQuantity ?? 0) - (previous?.canceledQuantity ?? 0)).toFixed(6));
        return {
          ...plan,
          tasks: plan.tasks?.map(task => task.taskId === saved.taskId ? saved : task),
          canceledQuantity,
          pendingQuantity: pendingFertilizerQuantity({ ...plan, canceledQuantity, pendingQuantity: undefined }),
        };
      };
      setRecords(current => ({ ...current, plans: current.plans.map(updatePlan) }));
      setDetail(current => current && 'product' in current ? updatePlan(current) : current);
      setOccurrenceEditor(undefined);
      notify(change.action === 'reschedule' ? 'Ocurrencia reprogramada.' : 'Saldo pendiente cancelado.');
      const [records, tasks] = await Promise.allSettled([api.fertilization(farmId), app.refresh(true)]);
      if (records.status === 'fulfilled') {
        const updated = records.value.plans.find(plan => plan.id === change.planId);
        setRecords(records.value);
        setDetail(current => updated && current && 'product' in current && current.id === updated.id ? updated : current);
      }
      if (records.status === 'rejected' || tasks.status === 'rejected') setError('El cambio se guardó. Recarga la vista para actualizar el plan y las tareas.');
    } finally {
      setBusy(false);
    }
  }
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); if (!editor || busy) return;
    const form = new FormData(event.currentTarget);
    const attachSample = (event.nativeEvent as SubmitEvent).submitter?.getAttribute('value') === 'sample-photos';
    const text = (key: string) => String(form.get(key) ?? '').trim();
    const numeric = (key: string) => Number(text(key));
    await action(async () => {
      if (editor.kind === 'profile') {
        const ranges = (Object.keys(nutrientNames) as Nutrient[]).filter(code => text(`lower-${code}`) !== '' || text(`upper-${code}`) !== '').map(code => ({ nutrient: code, unit: text(`unit-${code}`), method: text(`method-${code}`), lowerBound: numeric(`lower-${code}`), upperBound: numeric(`upper-${code}`) }));
        if (!ranges.length || ranges.some(range => range.lowerBound < 0 || range.upperBound <= range.lowerBound)) throw new Error('Agrega al menos un rango válido; el límite superior debe ser mayor.');
        if (ranges.some(range => !range.method)) throw new Error('Indica el método de laboratorio de cada rango. Solo se interpretan los resultados obtenidos con el mismo método.');
        if (demo) throw new Error('Los perfiles configurables requieren una finca conectada.');
        const payload = { name: text('name'), crop: text('crop'), variety: text('variety') || null, sampleType: text('sampleType'), version: text('version'), source: text('source'), ranges };
        if (editor.profile) {
          const saved = await request<NutrientReferenceProfile>(`/fertilization/profiles/${editor.profile.id}`, 'PUT', { ...payload, revision: editor.profile.revision });
          setReferenceProfiles(previous => previous.map(item => item.id === saved.id ? saved : item));
        } else {
          const created = await api.fertilizerAction<NutrientReferenceProfile>('profiles', { farmId, ...payload });
          setReferenceProfiles(previous => [created, ...previous]);
        }
      } else if (editor.kind === 'product') {
        if (demo) throw new Error('El catálogo de fertilizantes requiere una finca conectada.');
        const payload = { code: text('code'), name: text('name'), composition: text('composition'), defaultDoseUnit: text('defaultDoseUnit'), notes: text('notes') || null };
        const saved = editor.product
          ? await request<FertilizerProduct>(`/fertilization/products/${editor.product.id}`, 'PUT', { ...payload, revision: editor.product.revision })
          : await api.fertilizerAction<FertilizerProduct>('products', { farmId, ...payload });
        setProducts(previous => [...previous.filter(item => item.id !== saved.id), saved].sort((first, second) => first.name.localeCompare(second.name)));
      } else if (editor.kind === 'analysis') {
        const results: SoilResult[] = (Object.keys(nutrientNames) as Nutrient[]).filter(code => text(`value-${code}`) !== '').map(code => ({ nutrient: code, value: numeric(`value-${code}`), unit: text(`unit-${code}`) as SoilResult['unit'], method: text(`method-${code}`) }));
        if (!results.length || results.some(result => !result.method || result.value < 0 || (result.unit === 'PERCENT' && result.value > 100) || (result.nutrient === 'PH' && result.value > 14))) throw new Error('Indica resultados válidos y el método de cada medición.');
        if (!!text('latitude') !== !!text('longitude')) throw new Error('Indica ambas coordenadas o ninguna.');
        if (attachSample && !text('latitude')) throw new Error('Marca la ubicación de la muestra antes de adjuntar sus fotos.');
        const payload = { blockId: numeric('blockId'), sampleType: text('sampleType'), sampledOn: text('sampledOn'), laboratory: text('laboratory'), reference: text('reference'), depthCm: numeric('depthCm'), latitude: text('latitude') ? numeric('latitude') : null, longitude: text('longitude') ? numeric('longitude') : null, results, notes: text('notes') };
        const report = form.get('report') as File;
        if (report?.size && (report.size > 10 * 1024 * 1024 || new TextDecoder().decode((await report.arrayBuffer()).slice(0, 5)) !== '%PDF-')) throw new Error('Adjunta un PDF válido de hasta 10 MB.');
        let analysis: Analysis;
        if (demo) {
          analysis = { ...payload, id: Date.now(), createdBy: profile.user.id } as unknown as Analysis;
          if (report?.size) { analysis.reportData = await new Promise<string>((resolve, reject) => { const reader = new FileReader(); reader.onload = () => resolve(String(reader.result)); reader.onerror = reject; reader.readAsDataURL(report); }); analysis.hasReport = true; }
          persist({ ...records, analyses: [analysis, ...records.analyses] });
        } else {
          analysis = await api.fertilizerAction<Analysis>('analyses', payload);
          if (report?.size) {
            const upload = new FormData(); upload.append('file', report);
            try { await api.fertilizerAction(`analyses/${analysis.id}/report`, upload); }
            catch (failure) { setEditor(undefined); await reload(); throw new Error(`El análisis #${analysis.id} quedó guardado, pero falló el PDF: ${failure instanceof Error ? failure.message : 'Error de conexión'}. Puedes adjuntarlo desde su detalle.`); }
          }
        }
        if (attachSample) setDetail({ ...analysis, hasReport: analysis.hasReport || Boolean(report?.size) });
      } else if (editor.kind === 'review') {
        if (demo) throw new Error('La revisión persistida requiere una finca conectada.');
        await api.fertilizerAction(`analyses/${editor.analysis.id}/review`, { decision: text('decision'), notes: text('reason') });
      } else if (editor.kind === 'plan') {
        const doseUnit = text('doseUnit') as FertilizationPlan['doseUnit'];
        const payload = { blockId: numeric('blockId'), analysisId: numeric('analysisId'), inspectionId: text('inspectionId') ? numeric('inspectionId') : null, growthStage: text('growthStage'), diagnosis: text('diagnosis'), objective: text('objective'), product: text('product'), composition: text('composition'), dose: numeric('dose'), doseUnit, coverage: numeric('coverage'), method: text('method'), scheduledOn: text('scheduledOn'), scheduledTime: text('scheduledTime'), assigneeId: numeric('assigneeId'), followUpOn: text('followUpOn'), productId: text('productId') ? numeric('productId') : null, recurrence: text('recurrence') || 'NONE', recurrenceUntil: text('recurrenceUntil') || null,
          inventoryProductId: text('inventoryProductId') ? numeric('inventoryProductId') : undefined };
        const sample = analyses.find(analysis => analysis.id === payload.analysisId);
        if (!sample || sample.blockId !== payload.blockId) throw new Error('Selecciona un análisis del mismo bloque.');
        if (payload.inspectionId && !inspectionOptions.some(inspection => inspection.id === payload.inspectionId && inspection.blockId === payload.blockId)) throw new Error('La inspección debe pertenecer al mismo bloque.');
        if (payload.scheduledOn < sample.sampledOn || payload.followUpOn < payload.scheduledOn) throw new Error('Revisa las fechas del análisis, aplicación y seguimiento.');
        if (payload.recurrence === 'NONE' && payload.recurrenceUntil) throw new Error('Una aplicación única no puede tener fecha de recurrencia.');
        if (payload.recurrence !== 'NONE') {
          const limit = new Date(`${payload.scheduledOn}T00:00:00Z`);
          limit.setUTCFullYear(limit.getUTCFullYear() + 2);
          if (!payload.recurrenceUntil || payload.recurrenceUntil < payload.scheduledOn || payload.recurrenceUntil > limit.toISOString().slice(0, 10)) {
            throw new Error('La recurrencia debe terminar entre la fecha programada y dos años después.');
          }
        }
        if (coverageUnit(doseUnit) === 'plantas' ? !Number.isInteger(payload.coverage) : payload.coverage > (data.blocks.find(block => block.id === payload.blockId)?.areaHa ?? Infinity)) throw new Error('La cobertura debe respetar el área del bloque o ser un número entero de plantas.');
        if (demo) persist({ ...records, plans: [{ ...payload, id: Date.now(), totalQuantity: totalQuantity(payload.dose, payload.coverage, doseUnit), appliedQuantity: 0, status: 'DRAFT', version: 0, createdBy: profile.user.id, followups: [] } as FertilizationPlan, ...records.plans] });
        else await api.fertilizerAction('plans', payload);
        setTab('plans');
      } else {
        const plan = editor.plan;
        if (editor.kind === 'approve' || editor.kind === 'cancel') {
          if (demo) {
            const decided: FertilizationPlan = { ...plan, status: editor.kind === 'approve' ? 'APPROVED' : 'CANCELED',
              version: plan.version + 1, decisionReason: text('reason'), approvedBy: profile.user.id, approvedAt: new Date().toISOString() };
            const generated = decided.status === 'APPROVED' && decided.recurrence && decided.recurrence !== 'NONE' ? demoOccurrenceTasks(decided) : undefined;
            persist({ ...records, plans: records.plans.map(item => item.id === plan.id ? generated?.plan ?? decided : item) });
            if (generated) app.setTasks(previous => [...previous, ...generated.tasks]);
          }
          else {
            await api.fertilizerAction(`plans/${plan.id}/${editor.kind}`, { version: plan.version, reason: text('reason') });
            if (editor.kind === 'approve' && plan.recurrence && plan.recurrence !== 'NONE') {
              await app.refresh(true).catch(() => setError('El plan se aprobó. Actualiza la finca para consultar sus tareas recurrentes.'));
            }
          }
        } else if (editor.kind === 'application') {
          const occurredAt = text('occurredAt');
          const payload = { occurredAt: demo ? new Date(occurredAt).toISOString() : farmInputInstant(occurredAt), quantity: numeric('quantity'), coverage: numeric('coverage'), method: text('method'), notes: text('notes'), taskId: text('taskId') ? numeric('taskId') : null };
          const taskId = payload.taskId ?? plan.taskId;
          if (!taskId || !taskCanApply(taskId)) throw new Error('La tarea debe estar pendiente o en progreso.');
          if (payload.quantity > remainingForTask(plan, taskId) + 1e-7 || payload.coverage > plan.coverage) throw new Error('La aplicación supera la cantidad o cobertura aprobada.');
          if (new Date(payload.occurredAt).getTime() > Date.now()) throw new Error('La aplicación no puede estar en el futuro.');
          const sample = analyses.find(item => item.id === plan.analysisId);
          if (sample && occurredAt.slice(0, 10) < sample.sampledOn) throw new Error('La aplicación no puede ser anterior a la muestra del plan.');
          if (coverageUnit(plan.doseUnit) === 'plantas' && !Number.isInteger(payload.coverage)) throw new Error('Indica un número entero de plantas.');
          let application: FertilizationApplication;
          if (demo) {
            const eventId = await app.create('events', { eventType: 'FERTILIZER_APPLICATION', blockId: plan.blockId, occurredAt: payload.occurredAt, notes: `Plan #${plan.id} · ${plan.product} · ${payload.quantity} ${quantityUnit(plan.doseUnit)} · ${payload.notes}` });
            const id = Date.now(); application = { ...payload, lot: text('lot'), taskId, id, planId: plan.id, eventId, createdBy: profile.user.id };
            persist({ ...records, applications: [application, ...records.applications], plans: records.plans.map(item => item.id === plan.id ? { ...item, appliedQuantity: item.appliedQuantity + payload.quantity } : item) });
            app.setTasks(previous => previous.map(item => item.id === String(taskId) && item.status === 'pending' ? { ...item, status: 'progress', version: (item.version ?? 0) + 1 } : item));
          } else {
            if (!selectedLot || selectedLot.id !== numeric('inventoryLotId')) throw new Error('Selecciona un lote compatible del inventario.');
            if (payload.quantity > selectedLot.balance + 1e-7) throw new Error('La cantidad supera las existencias del lote.');
            if (applicationInput.coverageGeometry === null) throw new Error('Cierra el perímetro o cancela el dibujo antes de guardar.');
            application = await saveApplication(plan.id, {
              ...payload, inventoryLotId: selectedLot.id, operationId: applicationInput.operationId, coverageGeometry: applicationInput.coverageGeometry,
            });
            await app.refresh(true).catch(() => setError('La aplicación se guardó. Actualiza la finca para consultar la tarea y el evento.'));
          }
          setDetail(application); setTab('applications');
        } else {
          const payload = { analysisId: text('analysisId') ? numeric('analysisId') : null, observations: text('observations') };
          if (payload.analysisId && !analyses.some(sample => sample.id === payload.analysisId && sample.blockId === plan.blockId && sample.sampledOn >= plan.scheduledOn)) throw new Error('Selecciona una muestra posterior a la fecha programada, del mismo bloque.');
          if (demo) persist({ ...records, plans: records.plans.map(item => item.id === plan.id ? { ...item, followups: [{ id: Date.now(), ...payload, reviewedBy: profile.user.id, reviewedAt: new Date().toISOString() } as unknown as FertilizationPlan['followups'][number], ...item.followups] } : item) });
          else await api.fertilizerAction(`plans/${plan.id}/followups`, payload);
        }
      }
    });
  }
  const open = (next: Editor) => {
    if (next.kind === 'analysis') setSampleBlockId(Number(activeBlockFilter) || data.blocks[0]?.id);
    if (next.kind === 'application') {
      const today = demo ? localDate() : farmDateTimeInput().slice(0, 10);
      setApplicationInput({ occurredAt: `${today}T08:00`, operationId: demo ? '' : unconfirmedOperations.current.get(next.plan.id) ?? crypto.randomUUID() });
    }
    setDetail(undefined); setError(''); setEditor(next);
  };
  const input = (label: string, name: string, options: { type?: string; value?: string | number; required?: boolean; min?: number | string; max?: number | string; step?: string; fullWidth?: boolean; maxLength?: number } = {}) =>
    <label className={options.fullWidth ? 'full-span' : undefined}>{label}<input name={name} type={options.type ?? 'text'} defaultValue={options.value} required={options.required ?? true} min={options.min} max={options.max} step={options.step} maxLength={options.maxLength ?? (name === 'composition' || name === 'method' ? 1000 : 150)} /></label>;
  const planSample = editor?.kind === 'plan' ? editor.sample : undefined;
  const blockSelect = <label>Bloque<select name="blockId" required defaultValue={planSample?.blockId ?? (activeBlockFilter || data.blocks[0]?.id)} onChange={editor?.kind === 'analysis' ? event => setSampleBlockId(Number(event.target.value)) : undefined}>{data.blocks.map(block => <option value={block.id} key={block.id}>{block.code} · {block.field.name}{block.areaHa != null && ` · ${number(block.areaHa, 2)} ha`}</option>)}</select></label>;
  const analysisSelect = (required = true) => <label>{required ? 'Análisis de referencia' : 'Nuevo análisis de seguimiento (opcional)'}<select name="analysisId" required={required} defaultValue={planSample?.id ?? ''}><option value="">Seleccionar</option>{analyses.map(sample => <option key={sample.id} value={sample.id}>#{sample.id} · {blockLabel(sample.blockId)} · {sample.sampledOn} · {sample.reference}</option>)}</select></label>;
  const activeProducts = products.filter(product => product.active);
  const productSelect = <><label>Producto del catálogo (opcional)<select name="productId" defaultValue=""><option value="">Usar producto escrito en el plan</option>{activeProducts.map(product => <option key={product.id} value={product.id}>{product.code} · {product.name} · {doseUnits[product.defaultDoseUnit]}</option>)}</select></label>{activeProducts.length > 0 && <Notice>Al seleccionar un producto, el sistema valida la unidad estándar y conserva su composición registrada.</Notice>}</>;
  const recurrenceFields = <><label>Frecuencia de aplicación<select name="recurrence" defaultValue="NONE">{Object.entries(recurrenceLabels).map(([key, label]) => <option key={key} value={key}>{label}</option>)}</select></label>{input('Fecha final de recurrencia (opcional)', 'recurrenceUntil', { type: 'date', required: false })}</>;
  const editedProduct = editor?.kind === 'product' ? editor.product : undefined;
  const editedProfile = editor?.kind === 'profile' ? editor.profile : undefined;
  const profileRange = (code: Nutrient) => editedProfile?.ranges.find(range => range.nutrient === code);
  const productFields = <><Notice>Registra la composición y la unidad estándar para reutilizar el producto en planes y evitar variaciones de captura.</Notice>{editedProduct && <Notice>Los planes ya creados conservan el nombre, la composición y la unidad con los que se registraron.</Notice>}{input('Código interno', 'code', { value: editedProduct?.code, maxLength: 80 })}{input('Nombre comercial', 'name', { value: editedProduct?.name, maxLength: 200 })}{input('Composición declarada (N-P-K y otros)', 'composition', { value: editedProduct?.composition })}<label>Unidad estándar de dosis<select name="defaultDoseUnit" defaultValue={editedProduct?.defaultDoseUnit}>{Object.entries(doseUnits).map(([key, label]) => <option key={key} value={key}>{label}</option>)}</select></label><label>Notas (opcional)<textarea name="notes" maxLength={4000} defaultValue={editedProduct?.notes ?? ''} /></label></>;
  const profileFields = <><Notice>Configura rangos validados por el laboratorio o agrónomo responsable. No conviertas estos rangos en una recomendación automática.</Notice>{editedProfile && <Notice>Los análisis ya interpretados conservan su lectura. Para cambiar el cultivo, la variedad, el tipo de muestra, la fuente o los rangos, indica una versión nueva.</Notice>}{input('Nombre del perfil', 'name', { value: editedProfile?.name })}{input('Cultivo', 'crop', { value: editedProfile?.crop, maxLength: 100 })}{input('Variedad (opcional)', 'variety', { value: editedProfile?.variety, required: false, maxLength: 100 })}<label>Tipo de muestra<select name="sampleType" defaultValue={editedProfile?.sampleType}><option value="SOIL">Suelo</option><option value="FOLIAR">Foliar</option></select></label>{input('Versión', 'version', { value: editedProfile?.version ?? 'v1', maxLength: 50 })}{input('Fuente técnica', 'source', { value: editedProfile?.source, maxLength: 1000 })}<p>Completa los límites de los nutrientes que este perfil soporte.</p><div className="soil-result-grid">{(Object.entries(nutrientNames) as [Nutrient, string][]).map(([code, label]) => <fieldset key={code}><legend>{label}</legend><label>Unidad<select name={`unit-${code}`} defaultValue={profileRange(code)?.unit ?? (code === 'PH' ? 'PH' : code === 'N' || code === 'OM' ? 'PERCENT' : 'MG_KG')}>{Object.entries(units).filter(([key]) => code === 'PH' ? key === 'PH' : key !== 'PH').map(([key, unit]) => <option key={key} value={key}>{unit}</option>)}</select></label>{input('Método de laboratorio', `method-${code}`, { value: profileRange(code)?.method ?? undefined, required: false, maxLength: 150 })}{input('Límite inferior', `lower-${code}`, { value: profileRange(code)?.lowerBound, type: 'number', min: 0, step: 'any', required: false })}{input('Límite superior', `upper-${code}`, { value: profileRange(code)?.upperBound, type: 'number', min: 0, step: 'any', required: false })}</fieldset>)}</div></>;
  const reviewFields = editor?.kind === 'review' ? <><Notice>La revisión queda registrada a nombre de {profile.user.name} y puede actualizarse con nueva evidencia.</Notice><label>Decisión<select name="decision" defaultValue={editor.analysis.review?.decision ?? 'CONFIRMED'}><option value="CONFIRMED">Confirmar interpretación</option><option value="REQUIRES_FOLLOWUP">Requiere seguimiento</option><option value="REJECTED">Rechazar interpretación</option></select></label><label>Notas técnicas<textarea name="reason" required maxLength={4000} defaultValue={editor.analysis.review?.notes ?? ''} /></label></> : null;
  const visibleAnalyses = analyses.filter(sample => selectedBlock(sample.blockId));
  const visiblePlans = plans.filter(plan => selectedBlock(plan.blockId));
  const plansById = new Map(visiblePlans.map(plan => [plan.id, plan]));
  const visibleApplications = applications
    .flatMap(application => {
      const plan = plansById.get(application.planId);
      return plan ? [{ application, plan }] : [];
    })
    .sort((first, second) => Date.parse(second.application.occurredAt) - Date.parse(first.application.occurredAt));
  const approved = visiblePlans.filter(plan => plan.status === 'APPROVED');
  const withTask = approved.filter(plan => plan.taskId);
  const canApply = (plan: FertilizationPlan) => plan.status === 'APPROVED' && plan.taskId
    && remainingForTask(plan) > 0
    && (plan.recurrence && plan.recurrence !== 'NONE' ? availableOccurrences(plan).length > 0 : taskCanApply(plan.taskId));
  const readyToApply = withTask.filter(canApply);
  const latestApplication = visibleApplications[0];
  const isOverview = tab === 'overview';
  const recordsTab = tab === 'overview' ? 'analyses' : tab;
  const amounts = visibleApplications.reduce((total, { application, plan }) => {
    total[quantityUnit(plan.doseUnit)] += application.quantity;
    return total;
  }, { kg: 0, L: 0 });
  const appliedAmount = (['kg', 'L'] as const).filter(unit => amounts[unit] > 0)
    .map(unit => `${number(amounts[unit], 6)} ${unit}`).join(' · ');
  const readings = visibleAnalyses.reduce((totals, analysis) => {
    const interpreted = interpretAnalysis(analysis, data.blocks.find(block => block.id === analysis.blockId)?.crop, demo);
    totals.low += interpreted.low;
    totals.high += interpreted.high;
    totals.adequate += interpreted.adequate;
    totals.unknown += interpreted.unknown;
    if (interpreted.attention) totals.samplesWithAttention++;
    return totals;
  }, { low: 0, high: 0, adequate: 0, unknown: 0, samplesWithAttention: 0 });
  const nutrientBands = [
    { name: 'Por debajo del rango', value: readings.low, tone: 'low' },
    { name: 'En rango', value: readings.adequate, tone: 'adequate' },
    { name: 'Por encima del rango', value: readings.high, tone: 'high' },
    { name: 'Sin interpretar', value: readings.unknown, tone: 'unknown' },
  ];
  const nutrientCount = nutrientBands.reduce((total, band) => total + band.value, 0);
  const draftCount = visiblePlans.filter(plan => plan.status === 'DRAFT').length;
  const applicationBlockCount = new Set(visibleApplications.map(({ plan }) => plan.blockId)).size;
  const summary = {
    analyses: [
      { label: 'Muestras registradas', value: visibleAnalyses.length, note: 'Análisis de suelo y foliares', icon: FlaskConical, tone: 'teal' },
      { label: 'Bloques muestreados', value: new Set(visibleAnalyses.map(sample => sample.blockId)).size, note: 'Con resultados de laboratorio', icon: Layers3, tone: 'blue' },
      { label: 'Muestras fuera de rango', value: readings.samplesWithAttention, note: 'Con algún resultado alto o bajo', icon: ClipboardList, tone: 'gold' },
      { label: 'Planes aprobados', value: approved.length, note: 'Con revisión técnica', icon: ClipboardCheck, tone: 'green' },
    ],
    plans: [
      { label: 'Planes en borrador', value: draftCount, note: 'Pendientes de aprobación', icon: ClipboardList, tone: 'gold' },
      { label: 'Planes aprobados', value: approved.length, note: 'Con revisión técnica', icon: ClipboardCheck, tone: 'green' },
      { label: 'Con tarea vinculada', value: withTask.length, note: 'Planes aprobados con tarea', icon: CalendarDays, tone: 'blue' },
      { label: 'Con aplicación registrada', value: new Set(visibleApplications.map(({ plan }) => plan.id)).size, note: 'Seguimiento en campo', icon: Sprout, tone: 'teal' },
    ],
    applications: [
      { label: 'Aplicaciones registradas', value: visibleApplications.length, note: 'Incluye aplicaciones parciales', icon: Sprout, tone: 'green' },
      { label: 'Cantidad aplicada', value: appliedAmount || '—', note: 'Según la unidad de cada plan', icon: PackageCheck, tone: 'gold' },
      { label: 'Bloques atendidos', value: applicationBlockCount, note: 'Con aplicación registrada', icon: Layers3, tone: 'teal' },
      { label: 'Última aplicación', value: latestApplication ? shortDate(latestApplication.application.occurredAt, applicationTimeZone) : '—', note: latestApplication ? blockLabel(latestApplication.plan.blockId) : 'Pendiente de registro', icon: CalendarDays, tone: 'blue' },
    ],
  }[recordsTab];
  const hasRecords = tab === 'analyses' ? visibleAnalyses.length > 0 : tab === 'plans' ? visiblePlans.length > 0 : visibleApplications.length > 0;
  const canCreate = tab === 'analyses' || (tab === 'plans' && manager);
  const emptyText = {
    analyses: ['Aún no hay análisis en esta selección', 'Registra la muestra y sus resultados de laboratorio para consultar su interpretación.'],
    plans: ['Aún no hay planes en esta selección', 'Usa un análisis de referencia para definir el producto, la dosis y la fecha de aplicación.'],
    applications: ['Aún no hay aplicaciones en esta selección', 'Selecciona un plan aprobado con una tarea para registrar la cantidad, la cobertura y el lote aplicado.'],
  }[recordsTab];
  const activeTab = fertilizationTabs.find(item => item.id === tab) ?? fertilizationTabs[0];
  const applicationPlan = detail && 'eventId' in detail ? plans.find(plan => plan.id === detail.planId) : undefined;
  const detailBlock = detail && 'blockId' in detail ? data.blocks.find(block => block.id === detail.blockId) : undefined;
  const newAnalysis = () => { setTab('analyses'); open({ kind: 'analysis' }); };
  const beginApplication = () => {
    if (readyToApply.length === 1) open({ kind: 'application', plan: readyToApply[0] });
    else setChoosingApplication(true);
  };
  const viewRecord = (record: Analysis | FertilizationPlan | FertilizationApplication) => { setError(''); setOccurrenceEditor(undefined); setCorrectingId(undefined); setDetail(record); };
  const currentOccurrence = occurrenceEditor && detail && 'product' in detail && detail.id === occurrenceEditor.planId
    ? detail.tasks?.find(task => task.taskId === occurrenceEditor.taskId) : undefined;
  const hasRescheduledOccurrences = detail && 'product' in detail && detail.tasks?.some(task =>
    task.originalOccurrenceOn && task.originalOccurrenceOn !== task.occurrenceOn);
  const occurrenceHistory = detail && 'product' in detail ? (detail.tasks ?? []).flatMap(task =>
    (task.history ?? []).map(change => ({ ...change, taskId: task.taskId }))).sort((first, second) => Date.parse(second.changedAt) - Date.parse(first.changedAt)) : [];

  return <>
    <section className="fertilization-workspace" aria-label="Proceso de fertilización">
      <header className="fertilization-title">
        <div>
          <h1>Fertilización</h1>
          <p>Planifica y da seguimiento a la nutrición del cultivo. Consulta nutrientes, planes y aplicaciones por bloque.</p>
        </div>
        <div className="fertilization-heading-actions">
          {isOverview ? <>
            {manager && <button className="button secondary" type="button" disabled={loading || !analyses.length} onClick={() => open({ kind: 'plan' })}><FilePlus2 size={17} />Crear plan de fertilización</button>}
            {(manager || readyToApply.length > 0) && <button className="button" type="button" disabled={loading || !!loadError} onClick={beginApplication}><Plus size={18} />Registrar aplicación</button>}
          </> : <>
            {canCreate && <button className="button fertilization-primary" type="button"
              disabled={loading || !!loadError || !data.blocks.length || (tab === 'plans' && !analyses.length)}
              onClick={() => open({ kind: tab === 'analyses' ? 'analysis' : 'plan' })}>
              <Plus size={17} />{tab === 'analyses' ? 'Nuevo análisis' : 'Nuevo plan'}
            </button>}
            {tab === 'applications' && (manager || readyToApply.length > 0) && <button className="button" type="button" disabled={loading || !!loadError} onClick={beginApplication}><Plus size={18} />Registrar aplicación</button>}
            {tab === 'plans' && <button className="button secondary" type="button" disabled={loading || !!loadError} onClick={exportCsv}><Download size={16} />Exportar planes CSV</button>}
          </>}
        </div>
      </header>
      <div className="fertilization-controls">
        <div className="module-tabs" aria-label="Secciones de fertilización">
          {fertilizationTabs.map(item => (
            <button type="button" key={item.id} aria-pressed={tab === item.id} className={tab === item.id ? 'active' : ''} onClick={() => setTab(item.id)}>
              <item.icon size={16} />{item.label}
            </button>
          ))}
          <button type="button" onClick={onHistory}><History size={16} />Historial anterior</button>
        </div>
        <div className="fertilization-controls-actions">
          {isOverview && <button className="outline-action" type="button" disabled={loading || !!loadError || !data.blocks.length} onClick={newAnalysis}><FlaskConical size={14} />Nuevo análisis</button>}
          <label>Filtrar bloque<select className="compact-select" value={activeBlockFilter} onChange={event => setBlockFilter(event.target.value)}>
            <option value="">Todos los bloques</option>{data.blocks.map(block => <option key={block.id} value={block.id}>{block.code}</option>)}
          </select></label>
        </div>
      </div>
      {error && !editor && !detail && <p className="form-error" role="alert">{error}</p>}
      {loadError ? <p className="form-error" role="alert">{loadError}</p> : isOverview ? loading ? <p role="status">Cargando fertilización…</p> : <><FertilizationOverview key={`${farmId}-${activeBlockFilter}`}
        data={data} demo={demo} blockFilter={activeBlockFilter} analyses={visibleAnalyses} approvedPlans={approved}
        applications={visibleApplications} amount={appliedAmount} onTab={setTab} onAnalysis={viewRecord} onApplication={viewRecord}
        onPlan={manager ? sample => open({ kind: 'plan', sample }) : undefined} />
        <FertilizationFarmCoverage plans={plans} applications={applications} blocks={data.blocks} fields={data.fields} demo={demo} onPlan={viewRecord} />
      </> : <>
      <div className="fertilization-summary">
        {summary.map(item => <article className="module-kpi" key={item.label}>
          <span className={`module-kpi-icon ${item.tone}`}><item.icon size={22} /></span>
          <div><small>{item.label}</small><strong>{loading ? '—' : item.value}</strong><span>{item.note}</span></div>
        </article>)}
      </div>
      {loading ? <p role="status">Cargando fertilización…</p> : <div className="fertilization-body">
        <Panel className="fertilization-records" title={tab === 'analyses' ? 'Análisis de suelo y foliares' : tab === 'plans' ? 'Planes y seguimiento' : 'Historial de aplicaciones'}>
          {hasRecords ? <div className="table-wrap"><table className="farm-record-table" role="table"><thead role="rowgroup"><tr role="row">{(tab === 'analyses'
            ? ['Bloque / muestra', 'Fecha / laboratorio', 'Resultados', 'Interpretación', 'Detalle']
            : tab === 'plans' ? ['Bloque / producto', 'Estado', 'Previsto / aplicado', 'Seguimiento', 'Acciones']
              : ['Producto / bloque', 'Fecha / operador', 'Cantidad / cobertura', 'Lote / método', 'Detalle'])
            .map(header => <th scope="col" key={header}>{header}</th>)}</tr></thead><tbody role="rowgroup">
            {tab === 'analyses' && visibleAnalyses.map(sample => <tr role="row" key={sample.id}>
              <td role="cell"><strong>{blockLabel(sample.blockId)}</strong><small>{sample.reference} · {sample.sampleType === 'SOIL' ? 'Suelo' : 'Foliar'}</small></td>
              <td role="cell" data-label="Fecha y laboratorio"><time dateTime={sample.sampledOn}>{shortDate(sample.sampledOn)}</time><small>{sample.laboratory}</small></td>
              <td role="cell" data-label="Resultados"><div className="fertilization-result-chips">{sample.results.slice(0, 4).map(result =>
                <span title={nutrientNames[result.nutrient]} key={result.nutrient}><b>{result.nutrient === 'PH' ? 'pH' : result.nutrient}</b> {result.value} {units[result.unit]}</span>
              )}</div></td>
              <td role="cell" data-label="Interpretación" className="farm-record-full"><AnalysisInterpretation analysis={sample} crop={data.blocks.find(block => block.id === sample.blockId)?.crop} demo={demo} /></td>
              <td role="cell"><button className="outline-action" aria-label={`Ver análisis ${sample.id}`} onClick={() => viewRecord(sample)}>Ver análisis</button></td>
            </tr>)}
            {tab === 'plans' && visiblePlans.map(plan => <tr role="row" key={plan.id}>
              <td role="cell"><strong>{plan.product}</strong><small>{blockLabel(plan.blockId)}</small></td>
              <td role="cell" data-label="Estado"><Badge tone={plan.status === 'APPROVED' ? 'green' : plan.status === 'DRAFT' ? 'gold' : 'neutral'}>{planLabels[plan.status]}</Badge></td>
              <td role="cell" data-label="Previsto / aplicado"><PlanProgress plan={plan} /><small>{shortDate(plan.scheduledOn)}</small></td>
              <td role="cell" data-label="Seguimiento"><time dateTime={plan.followUpOn}>{shortDate(plan.followUpOn)}</time><small>{plan.followups.length ? `${plan.followups.length} revisiones` : plan.followUpOn <= localDate() && plan.status === 'APPROVED' ? 'Revisión pendiente' : 'Sin revisión'}</small></td>
              <td role="cell"><div className="farm-record-actions">
                <button className="outline-action" aria-label={`Ver plan ${plan.id}`} onClick={() => viewRecord(plan)}>Ver plan</button>
                {manager && plan.status === 'DRAFT' && <button className="text-button" disabled={busy} onClick={() => open({ kind: 'approve', plan })}>Aprobar</button>}
                {manager && !plan.taskId && plan.status !== 'CANCELED' && <button className="text-button" onClick={() => open({ kind: 'cancel', plan })}>Anular</button>}
                {manager && plan.status === 'APPROVED' && !plan.taskId && <button className="text-button" disabled={busy} onClick={() => void generateTask(plan)}>Generar tarea</button>}
                {canApply(plan) && <button className="text-button" onClick={() => open({ kind: 'application', plan })}>Registrar aplicación</button>}
                {manager && plan.status === 'APPROVED' && <button className="text-button" onClick={() => open({ kind: 'followup', plan })}>Registrar seguimiento</button>}
              </div></td>
            </tr>)}
            {tab === 'applications' && visibleApplications.map(({ application, plan }) => <tr role="row" key={application.id}>
              <td role="cell"><strong>{plan.product}</strong><small>{blockLabel(plan.blockId)}</small></td>
              <td role="cell" data-label="Fecha / operador"><time dateTime={application.occurredAt}>{shortDate(application.occurredAt, applicationTimeZone)} · {timeLabel(application.occurredAt, applicationTimeZone)}</time><small>{memberName(application.createdBy)}</small></td>
              <td role="cell" data-label="Cantidad / cobertura"><strong>{number(application.quantity, 6)} {quantityUnit(plan.doseUnit)}</strong><small>{number(application.coverage, 6)} {coverageUnit(plan.doseUnit)}</small></td>
              <td role="cell" data-label="Lote / método">{application.lot}<small>{application.method}</small>{application.inventoryMovementId != null && <small>Salida de inventario #{application.inventoryMovementId}</small>}</td>
              <td role="cell"><button className="outline-action" aria-label={`Ver aplicación ${application.id}`} onClick={() => viewRecord(application)}>Ver aplicación</button></td>
            </tr>)}
          </tbody></table></div> : <div className="farm-record-empty">
            <span className="module-kpi-icon green"><activeTab.icon size={26} /></span>
            <div><h4>{emptyText[0]}</h4><p>{emptyText[1]}</p></div>
            {tab === 'applications' && <button className="button secondary" onClick={() => setTab('plans')}>Ver planes <ArrowRight size={16} /></button>}
            {tab === 'plans' && !analyses.length && <button className="button secondary" onClick={() => setTab('analyses')}>Ver análisis <ArrowRight size={16} /></button>}
          </div>}
        </Panel>
        <aside className="fertilization-insights">
          {tab === 'analyses' && <Panel className="fertilization-insight" title="Valores de laboratorio">
            <div className="fertilization-insight-total"><FlaskConical size={21} /><strong>{number(nutrientCount)}</strong><span>resultados medidos</span></div>
            {nutrientCount > 0 && <div className="nutrient-distribution" aria-hidden="true">{nutrientBands.filter(band => band.value > 0).map(band =>
              <span className={band.tone} key={band.tone} style={{ flex: band.value }} />
            )}</div>}
            <ul className="nutrient-distribution-key">{nutrientBands.map(band =>
              <li key={band.tone}><i className={band.tone} />{band.name}<strong>{number(band.value)}</strong></li>
            )}</ul>
            <p>Los rangos de referencia requieren revisión técnica.</p>
          </Panel>}
          {tab === 'plans' && <Panel className="fertilization-insight" title="Del análisis a la aplicación">
            <ul className="fertilization-plan-checklist">
              <li><FlaskConical size={17} /><span>Análisis de referencia</span><strong>{visibleAnalyses.length}</strong></li>
              <li><ClipboardCheck size={17} /><span>Planes aprobados</span><strong>{approved.length}</strong></li>
              <li><CalendarDays size={17} /><span>Con tarea vinculada</span><strong>{withTask.length}</strong></li>
            </ul>
            <p>Al vincular una tarea puedes registrar aplicaciones totales o parciales desde el plan.</p>
          </Panel>}
          {tab === 'applications' && latestApplication && <Panel className="fertilization-insight" title="Última aplicación registrada">
            <div className="fertilization-latest">
              <span className="module-kpi-icon teal"><Sprout size={20} /></span>
              <div><strong>{latestApplication.plan.product}</strong><small>{blockLabel(latestApplication.plan.blockId)} · {shortDate(latestApplication.application.occurredAt, applicationTimeZone)}</small></div>
            </div>
            <dl className="fertilization-latest-detail">
              <div><dt>Cantidad</dt><dd>{number(latestApplication.application.quantity, 6)} {quantityUnit(latestApplication.plan.doseUnit)}</dd></div>
              <div><dt>Lote</dt><dd>{latestApplication.application.lot}</dd></div>
              <div><dt>Método</dt><dd>{latestApplication.application.method}</dd></div>
            </dl>
          </Panel>}
          {tab === 'applications' && (!latestApplication || readyToApply.length > 0) && <Panel className="fertilization-insight" title="Planes listos para aplicar">
            {readyToApply.length > 0 ? <ul className="fertilization-ready-list">{readyToApply.slice(0, 3).map(plan =>
              <li key={plan.id}><div><strong>{plan.product}</strong><small>{blockLabel(plan.blockId)}</small></div><button className="outline-action" onClick={() => open({ kind: 'application', plan })}>Registrar</button></li>
            )}</ul> : <p>Los planes aprobados con una tarea y saldo pendiente aparecen aquí.</p>}
            {readyToApply.length > 3 && <button className="text-button" onClick={() => setTab('plans')}>Ver todos los planes <ArrowRight size={14} /></button>}
          </Panel>}
        </aside>
      </div>}
      {agronomic && !loading && !demo && <aside className="fertilization-catalogs"><Panel title="Perfiles de referencia" action={<button className="button small secondary" onClick={() => open({ kind: 'profile' })}>Nuevo perfil</button>}><p className="muted">Los perfiles se aplican por finca, cultivo, variedad y tipo de muestra. La variedad vacía funciona como perfil general del cultivo.</p>{referenceProfiles.length ? <div className="stack-list">{referenceProfiles.map(item => <div className="list-card" key={item.id}><strong>{item.name}</strong><small>{item.crop}{item.variety ? ` · ${item.variety}` : ''} · {item.sampleType} · {item.version} · {item.ranges.length} rangos</small><small>{item.source}</small>{item.active === false && <Badge tone="neutral">Inactivo</Badge>}<div className="farm-record-actions">
        <button type="button" className="text-button" disabled={busy} aria-label={`Editar perfil ${item.name}`} onClick={() => open({ kind: 'profile', profile: item })}>Editar</button>
        <button type="button" className="text-button" disabled={busy} aria-label={`${item.active ? 'Desactivar' : 'Activar'} perfil ${item.name}`} onClick={() => void toggleProfile(item)}>{item.active ? 'Desactivar' : 'Activar'}</button>
      </div></div>)}</div> : <p className="muted">No hay perfiles configurados; los análisis aparecerán sin interpretar.</p>}</Panel><Panel title="Catálogo de fertilizantes" action={<button className="button small secondary" onClick={() => open({ kind: 'product' })}>Nuevo producto</button>}><p className="muted">Productos con composición y unidad estándar para planes repetibles. Los inactivos no se ofrecen en planes nuevos.</p>{products.length ? <div className="stack-list">{products.map(product => <div className="list-card" key={product.id}><strong>{product.code} · {product.name}</strong><small>{product.composition} · {doseUnits[product.defaultDoseUnit]}</small>{product.notes && <small>{product.notes}</small>}{!product.active && <Badge tone="neutral">Inactivo</Badge>}<div className="farm-record-actions">
        <button type="button" className="text-button" disabled={busy} aria-label={`Editar producto ${product.code}`} onClick={() => open({ kind: 'product', product })}>Editar</button>
        <button type="button" className="text-button" disabled={busy} aria-label={`${product.active ? 'Desactivar' : 'Activar'} producto ${product.code}`} onClick={() => void toggleProduct(product)}>{product.active ? 'Desactivar' : 'Activar'}</button>
      </div></div>)}</div> : <p className="muted">No hay productos configurados; los planes pueden usar captura libre.</p>}</Panel></aside>}
      {tab !== 'applications' && <Notice>{demo ? 'Los datos iniciales y el perfil de referencia son de demostración.' : 'La interpretación requiere un perfil de referencia activo para el cultivo y el tipo de muestra.'}</Notice>}
      </>}
    </section>
    {choosingApplication && <Modal className="farm-work-modal fertilization-modal" title="Seleccionar plan de aplicación" onClose={() => setChoosingApplication(false)}>
      {readyToApply.length ? <div className="fertilization-plan-picker">
        {readyToApply.map(plan => <button className="button secondary" type="button" key={plan.id} onClick={() => { setChoosingApplication(false); open({ kind: 'application', plan }); }}>
          <Sprout size={18} /><span><strong>{plan.product}</strong><small>{blockLabel(plan.blockId)} · {number(pendingFertilizerQuantity(plan), 6)} {quantityUnit(plan.doseUnit)} pendientes</small></span><ArrowRight size={15} />
        </button>)}
      </div> : <div className="fertilization-plan-picker">
        <p>Los planes aprobados con tarea y cantidad pendiente están disponibles para registrar aplicaciones.</p>
        <button className="button" type="button" onClick={() => { setChoosingApplication(false); setTab('plans'); }}>Ver planes <ArrowRight size={15} /></button>
      </div>}
    </Modal>}
    {editor && <Modal className="farm-work-modal fertilization-modal" title={editorTitle(editor)}
      onClose={() => { if (!busy) setEditor(undefined); }} wide={['analysis', 'profile', 'plan', 'application'].includes(editor.kind)}>
      <form onSubmit={submit} className="fertilization-form">
        <fieldset disabled={busy} className="fertilization-editor">
          {error && <p className="form-error" role="alert">{error}</p>}
          {editor.kind === 'profile' && <FormSection title="Perfil y rangos de referencia">{profileFields}</FormSection>}
          {editor.kind === 'product' && <FormSection title="Identificación del producto">{productFields}</FormSection>}
          {editor.kind === 'review' && <FormSection title="Decisión técnica">{reviewFields}</FormSection>}
          {editor.kind === 'analysis' && <>
            <FormSection title="Datos de la muestra">
              {blockSelect}
              <label>Tipo de muestra<select name="sampleType"><option value="SOIL">Suelo</option><option value="FOLIAR">Foliar</option></select></label>
              {input('Fecha de muestreo', 'sampledOn', { type: 'date', value: localDate(), max: localDate() })}
              {input('Laboratorio', 'laboratory')}
              {input('Referencia de muestra', 'reference')}
              {input('Profundidad (cm; 0 para foliar)', 'depthCm', { type: 'number', min: 0, max: 300, step: 'any', value: 20 })}
            </FormSection>
            <FormSection title="Ubicación de la muestra">
              <SampleLocationFields block={data.blocks.find(block => block.id === sampleBlockId)} />
              <p className="full-span muted">Usa «Guardar y adjuntar fotos» para dejar evidencia de campo con la ubicación de esta muestra.</p>
            </FormSection>
            <FormSection title="Resultados de laboratorio">
              <p className="muted">Completa los parámetros medidos y deja vacíos los que no se midieron.</p>
              <div className="soil-result-grid">{(Object.entries(nutrientNames) as [Nutrient, string][]).map(([code, label]) => <fieldset key={code}>
                <legend>{label}</legend>
                {input(`Valor ${code}`, `value-${code}`, { type: 'number', min: 0, max: code === 'PH' ? 14 : 1000000, step: 'any', required: false })}
                <label>Unidad {code}<select name={`unit-${code}`} defaultValue={code === 'PH' ? 'PH' : code === 'N' || code === 'OM' ? 'PERCENT' : 'MG_KG'}>
                  {Object.entries(units).filter(([key]) => code === 'PH' ? key === 'PH' : key !== 'PH').map(([key, unit]) => <option key={key} value={key}>{unit}</option>)}
                </select></label>
                {input(`Método ${code}`, `method-${code}`, { required: false })}
              </fieldset>)}</div>
            </FormSection>
            <FormSection title="Informe y observaciones">
              <label className="full-span">Informe de laboratorio PDF (opcional; 10 MB)<input type="file" name="report" accept="application/pdf" /></label>
              <label className="full-span">Observaciones<textarea name="notes" maxLength={4000} /></label>
            </FormSection>
          </>}
          {editor.kind === 'plan' && <>
            <FormSection title="Bloque y diagnóstico">
              {blockSelect}
              {analysisSelect()}
              <label>Inspección sanitaria relacionada (opcional)<select name="inspectionId">
                <option value="">Ninguna</option>
                {inspectionOptions.map(inspection => <option key={inspection.id} value={inspection.id}>#{inspection.id} · {blockLabel(inspection.blockId)} · {inspection.problemCode}</option>)}
              </select></label>
              {input('Etapa de crecimiento', 'growthStage')}
              <label className="full-span">Diagnóstico y justificación técnica<textarea name="diagnosis" required maxLength={4000} placeholder="Interpretación de resultados, deficiencias confirmadas y otros factores evaluados" /></label>
              <label className="full-span">Objetivo agronómico<textarea name="objective" required maxLength={2000} /></label>
            </FormSection>
            <FormSection title="Producto, dosis y método">
              {productSelect}
              {!demo && <ApplicationProductSelect {...applicationLots} label="Producto de inventario (opcional)" emptyLabel="Elegir por nombre al registrar la aplicación" />}
              {input('Producto', 'product', { required: demo, maxLength: 250 })}
              {input('Composición declarada (N-P-K y otros)', 'composition')}
              {input('Dosis definida por el técnico', 'dose', { type: 'number', min: '0.000001', max: 1000000, step: 'any' })}
              <label>Unidad de dosis<select name="doseUnit">{Object.entries(doseUnits).map(([key, label]) => <option key={key} value={key}>{label}</option>)}</select></label>
              {input('Cobertura (ha o plantas según unidad de dosis)', 'coverage', { type: 'number', min: '0.000001', max: 10000000, step: 'any' })}
              {input('Método e instrucciones de aplicación', 'method')}
              <Notice>kg/ha × ha = kg. g/planta × plantas ÷ 1000 = kg. El mismo cálculo se aplica a L/ha y mL/planta. El plan fija la cantidad máxima aprobada.</Notice>
            </FormSection>
            <FormSection title="Programación y seguimiento">
              {input('Fecha programada', 'scheduledOn', { type: 'date', value: localDate() })}
              {input('Hora programada', 'scheduledTime', { type: 'time', value: '08:00' })}
              <label>Responsable<select name="assigneeId" required>{members.map(member => <option key={member.userId} value={member.userId}>{member.name}</option>)}</select></label>
              {input('Fecha de seguimiento', 'followUpOn', { type: 'date', value: localDate() })}
              {recurrenceFields}
            </FormSection>
          </>}
          {editor.kind === 'application' && <>
            <RecordContext icon={Sprout} title={editor.plan.product} subtitle={blockLabel(editor.plan.blockId)}>
              <small>Cantidad pendiente</small>
              <strong>{number(remaining, 6)} {quantityUnit(editor.plan.doseUnit)}</strong>
            </RecordContext>
            <FormSection title="Datos de la aplicación">
              <label>Fecha y hora reales<input name="occurredAt" type="datetime-local" required value={applicationInput.occurredAt} aria-describedby={demo ? undefined : 'fertilization-application-time-zone'}
                onChange={event => setApplicationInput({ ...applicationInput, occurredAt: event.target.value })} /></label>
              {!demo && <small id="fertilization-application-time-zone" className="muted">Hora de Colombia (UTC−05:00).</small>}
              {editor.plan.recurrence && editor.plan.recurrence !== 'NONE' && <label>Ocurrencia de aplicación<select name="taskId" required value={applicationInput.taskId ?? ''}
                onChange={event => setApplicationInput({ ...applicationInput, taskId: Number(event.target.value) || undefined })}>
                <option value="">Seleccionar tarea</option>
                {availableOccurrences(editor.plan).map(task => <option key={task.taskId} value={task.taskId}>{task.occurrenceOn} · Tarea #{task.taskId}</option>)}
              </select></label>}
              {demo ? input('Lote del producto', 'lot') : <ApplicationLotSelect {...applicationLots} value={selectedLot?.id}
                onChange={lot => setApplicationInput({ ...applicationInput, lotId: lot?.id })} />}
              {input(`Cantidad aplicada (${quantityUnit(editor.plan.doseUnit)})`, 'quantity', { type: 'number', min: '0.000001', max: Math.min(remaining, selectedLot?.balance ?? Infinity), step: '0.000001' })}
              {input(`Cobertura real (${coverageUnit(editor.plan.doseUnit)})`, 'coverage', { type: 'number', min: '0.000001', max: editor.plan.coverage, step: 'any' })}
              {!demo && <FertilizationApplicationCoverage block={data.blocks.find(block => block.id === editor.plan.blockId)}
                value={applicationInput.coverageGeometry} disabled={busy}
                onChange={coverageGeometry => setApplicationInput(current => ({ ...current, coverageGeometry }))} />}
              {input('Método real', 'method', { value: editor.plan.method, fullWidth: true })}
              <label className="full-span">Observaciones de campo<textarea name="notes" maxLength={4000} /></label>
              <Notice>{demo ? 'Las fotos se adjuntan después de guardar.' : 'Al guardar se descuenta la cantidad del lote. Puedes adjuntar las fotos después.'}</Notice>
            </FormSection>
          </>}
          {editor.kind === 'followup' && <FormSection title="Revisión del plan">
            {analysisSelect(false)}
            <label className="full-span">Observaciones y conclusión técnica<textarea name="observations" required maxLength={4000} placeholder="Describe la aplicación y los cambios observados en el cultivo." /></label>
          </FormSection>}
          {(editor.kind === 'approve' || editor.kind === 'cancel') && <FormSection title="Justificación">
            <Notice>Decisión registrada a nombre de {profile.user.name}. Confirma la revisión técnica del análisis, dosis, producto y método.</Notice>
            <label className="full-span">Justificación de la decisión<textarea name="reason" required maxLength={4000} /></label>
          </FormSection>}
          <div className="form-actions">
            <button type="button" className="button secondary" onClick={() => setEditor(undefined)}>Cancelar</button>
            <button className="button" type="submit" disabled={editor.kind === 'application' && !demo && (!selectedLot || applicationInput.coverageGeometry === null)}>{busy ? 'Guardando…' : editor.kind === 'profile' ? 'Guardar perfil' : editor.kind === 'product' ? 'Guardar producto' : editor.kind === 'review' ? 'Guardar revisión' : 'Guardar'}</button>
            {editor.kind === 'analysis' && <button type="submit" value="sample-photos" className="button secondary">Guardar y adjuntar fotos</button>}
          </div>
        </fieldset>
      </form>
    </Modal>}
    {detail && !editor && <Modal className="farm-work-modal fertilization-modal" title={'results' in detail ? `Análisis #${detail.id}` : 'product' in detail ? `Plan #${detail.id}` : `Aplicación #${detail.id}`} onClose={() => { if (!photoBusy && !busy) { setDetail(undefined); setOccurrenceEditor(undefined); } }} wide>
      <div className="fertilization-record-detail">
        {error && <p className="form-error" role="alert">{error}</p>}
        {'results' in detail ? <>
          <RecordContext icon={FlaskConical} title={detail.reference}
            subtitle={`${blockLabel(detail.blockId)} · ${detail.sampleType === 'SOIL' ? 'Muestra de suelo' : 'Muestra foliar'}`} />
          <Panel title="Datos de la muestra">
            <RecordDetails entries={[
              ['Fecha de muestreo', shortDate(detail.sampledOn)], ['Laboratorio', detail.laboratory],
              ['Profundidad', `${detail.depthCm} cm`], ['Autor', memberName(detail.createdBy)],
              ...(detail.latitude != null && detail.longitude != null ? [['Coordenadas', `${detail.latitude}, ${detail.longitude}`] as [string, string]] : []),
            ]} />
            {detail.notes && <RecordNotes title="Observaciones">{detail.notes}</RecordNotes>}
            {detail.hasReport ? <a className="button secondary" href={demo ? detail.reportData : `/api/v1/fertilization/analyses/${detail.id}/report`} download={`laboratorio-${detail.id}.pdf`}>
              <Download size={16} />Descargar informe PDF
            </a> : !demo && (manager || detail.createdBy === profile.user.id) && <label className="form-label">Adjuntar informe PDF
              <input type="file" accept="application/pdf" disabled={busy} onChange={event => {
                const input = event.currentTarget;
                const file = input.files?.[0];
                input.value = '';
                if (file) void action(async () => {
                  const form = new FormData();
                  form.append('file', file);
                  await api.fertilizerAction(`analyses/${detail.id}/report`, form);
                  setDetail({ ...detail, hasReport: true });
                });
              }} />
            </label>}
          </Panel>
          {detail.latitude != null && detail.longitude != null
            ? <SampleLocationMap latitude={detail.latitude} longitude={detail.longitude} block={detailBlock} />
            : <Notice>Muestra sin ubicación registrada.</Notice>}
          <PhotoGallery target={{ analysisId: detail.id }} readOnly={!demo && !agronomic && detail.createdBy !== profile.user.id}
            onBusyChange={setPhotoBusy} emptyMessage="Esta muestra todavía no tiene evidencia fotográfica." />
          <Panel title="Resultados de laboratorio">
            <div className="table-wrap"><table>
              <thead><tr><th scope="col">Parámetro</th><th scope="col">Valor</th><th scope="col">Unidad</th><th scope="col">Método</th></tr></thead>
              <tbody>{detail.results.map(result => <tr key={result.nutrient}><td>{nutrientNames[result.nutrient]}</td><td>{result.value}</td><td>{units[result.unit]}</td><td>{result.method}</td></tr>)}</tbody>
            </table></div>
          </Panel>
          <AnalysisInterpretationDetails analysis={detail} crop={detailBlock?.crop} demo={demo} canReview={agronomic && !demo} onReview={() => open({ kind: 'review', analysis: detail })} />
        </> : 'product' in detail ? <>
          <RecordContext icon={ClipboardList} title={detail.product}
            subtitle={[blockLabel(detail.blockId), detailBlock?.crop, detailBlock?.variety, detail.growthStage].filter(Boolean).join(' · ')}>
            <Badge tone={detail.status === 'APPROVED' ? 'green' : detail.status === 'DRAFT' ? 'gold' : 'neutral'}>{planLabels[detail.status]}</Badge>
          </RecordContext>
          <Panel title="Producto y aplicación">
            <RecordDetails entries={[
              ['Dosis prevista', `${detail.dose} ${doseUnits[detail.doseUnit]}`],
              ['Cobertura prevista', `${detail.coverage} ${coverageUnit(detail.doseUnit)}`],
              ['Cantidad programada', `${detail.totalQuantity} ${quantityUnit(detail.doseUnit)}`],
              ['Cantidad aplicada', `${detail.appliedQuantity} ${quantityUnit(detail.doseUnit)}`],
              ...(detail.status === 'APPROVED' ? [['Cantidad pendiente', `${number(pendingFertilizerQuantity(detail), 6)} ${quantityUnit(detail.doseUnit)}`] as [string, string]] : []),
              ...(detail.canceledQuantity ? [['Cantidad cancelada', `${number(detail.canceledQuantity, 6)} ${quantityUnit(detail.doseUnit)}`] as [string, string]] : []),
              ['Plantas estimadas del bloque', number(data.rows.filter(row => row.block.id === detail.blockId).reduce((sum, row) => sum + (row.plantsEstimated ?? 0), 0))],
            ]} />
            <RecordNotes title="Composición">{detail.composition}</RecordNotes>
            <RecordNotes title="Método">{detail.method}</RecordNotes>
          </Panel>
          <FertilizationPlanCoverage plan={detail} applications={applications} blocks={data.blocks} fields={data.fields} demo={demo} />
          <Panel title="Tareas y distribución del trabajo">
            {!detail.taskId && !detail.tasks?.length ? <>
              <p>{detail.status === 'DRAFT' ? 'El plan debe aprobarse antes de generar tareas.' : 'Este plan todavía no tiene tareas generadas.'}</p>
              {manager && detail.status === 'APPROVED' && <button className="button secondary" disabled={busy} onClick={() => void generateTask(detail)}>Generar tarea</button>}
            </> : <>
              <p>Cada tarea tiene el bloque del plan, una fecha y un responsable. Las tareas pendientes pueden repartirse entre integrantes de la finca.</p>
              <div className="table-wrap">
                <table className="farm-record-table" role="table" aria-label="Tareas de fertilización del plan">
                  <thead role="rowgroup"><tr role="row"><th scope="col">Tarea y fecha</th><th scope="col">Responsable</th><th scope="col">Estado</th><th scope="col">Aplicado / pendiente</th>{manager && <th scope="col">Acciones</th>}</tr></thead>
                  <tbody role="rowgroup">{(detail.tasks?.length ? detail.tasks : detail.taskId ? [{ taskId: detail.taskId, occurrenceOn: detail.scheduledOn }] : []).map(occurrence => {
                    const task = app.tasks.find(item => item.id === String(occurrence.taskId) && item.farmId === farmId);
                    const applied = occurrence.appliedQuantity ?? applications.filter(item => item.planId === detail.id && (item.taskId === occurrence.taskId || (!item.taskId && detail.taskId === occurrence.taskId))).reduce((sum, item) => sum + item.quantity, 0);
                    const canceled = occurrence.canceledQuantity ?? 0;
                    const status = occurrence.taskStatus ?? task?.status;
                    const unit = quantityUnit(detail.doseUnit);
                    return <tr role="row" key={occurrence.taskId}>
                      <td role="cell"><strong>#{occurrence.taskId}</strong><small><time dateTime={occurrence.occurrenceOn}>{shortDate(occurrence.occurrenceOn)}</time> · {task?.time ?? detail.scheduledTime}</small></td>
                      <td role="cell" data-label="Responsable">{task?.assignee ?? 'Sin acceso al responsable'}</td>
                      <td role="cell" data-label="Estado">{canceled > 0 && applied === 0 ? 'Cancelada' : status ? statusLabels[status] : 'Sin detalle disponible'}</td>
                      <td role="cell" data-label="Aplicado / pendiente">{number(applied, 6)} / {number(remainingForTask(detail, occurrence.taskId), 6)} {unit}
                        {canceled > 0 && <small>{number(canceled, 6)} {unit} cancelados</small>}
                      </td>
                      {manager && <td role="cell" data-label="Acciones">{status === 'pending' && task && members.length > 1 && <form key={task.version} className="farm-record-actions" onSubmit={event => void assignOccurrence(event, detail, task)}>
                        <label>Reasignar tarea #{task.id}<select name="assignee" defaultValue={task.assigneeId}>{members.map(member => <option key={member.userId} value={member.userId}>{member.name}</option>)}</select></label>
                        <button className="button secondary small" disabled={busy}>Guardar responsable</button>
                      </form>}
                      {!demo && (occurrence.canReschedule || occurrence.canCancelBalance) && <div className="farm-record-actions">
                        {occurrence.canReschedule && <button type="button" className="text-button" disabled={busy} onClick={() => editOccurrence(detail.id, occurrence, 'reschedule')}>Reprogramar</button>}
                        {occurrence.canCancelBalance && <button type="button" className="text-button" disabled={busy} onClick={() => editOccurrence(detail.id, occurrence, 'cancel-balance')}>Cancelar saldo pendiente</button>}
                      </div>}</td>}
                    </tr>;
                  })}</tbody>
                </table>
              </div>
              {currentOccurrence && occurrenceEditor && <FertilizationOccurrenceForm key={occurrenceEditor.operationId}
                action={occurrenceEditor.action} occurrence={currentOccurrence} unit={quantityUnit(detail.doseUnit)} busy={busy}
                onClose={() => setOccurrenceEditor(undefined)} onSave={(reason, scheduledOn) => saveOccurrence(occurrenceEditor, reason, scheduledOn)} />}
              <button type="button" className="text-button" onClick={() => app.navigate('tasks')}>Ver en Mi trabajo de hoy</button>
            </>}
          </Panel>
          {occurrenceHistory.length > 0 && <Panel title="Historial de ocurrencias">
            <ul aria-label="Historial de ocurrencias" className="fertilization-occurrence-history">{occurrenceHistory.map(change => {
              const unit = quantityUnit(detail.doseUnit);
              return <li key={`${change.taskId}:${change.operationId}`}>
                <RecordNotes title={`${change.action === 'RESCHEDULE' ? 'Reprogramación' : 'Cancelación de saldo'} · Tarea #${change.taskId}`}>
                  {change.reason}
                  <small>{memberName(change.changedBy)} · <time dateTime={change.changedAt}>{shortDate(change.changedAt, farmBusinessTimeZone)} · {timeLabel(change.changedAt, farmBusinessTimeZone)}</time></small>
                  {change.action === 'RESCHEDULE' && <small>Fecha anterior {shortDate(change.previousOccurrenceOn)} · Nueva fecha {shortDate(change.occurrenceOn)}</small>}
                  <small>Aplicado {number(change.appliedQuantity, 6)} {unit} · Saldo anterior {number(change.previousPendingQuantity, 6)} {unit} · Saldo actual {number(change.pendingQuantity, 6)} {unit}
                    {change.canceledQuantity > 0 && ` · Saldo cancelado ${number(change.canceledQuantity, 6)} ${unit}`}</small>
                </RecordNotes>
              </li>;
            })}</ul>
          </Panel>}
          <Panel title="Aplicaciones y fotos del plan">
            {applications.filter(item => item.planId === detail.id).length ? <ul>
              {applications.filter(item => item.planId === detail.id).map(item => <li key={item.id}>
                <button type="button" className="text-button" onClick={() => viewRecord(item)}>{shortDate(item.occurredAt, applicationTimeZone)} · {number(item.quantity, 6)} {quantityUnit(detail.doseUnit)} · Ver aplicación y fotos #{item.id}</button>
              </li>)}
            </ul> : <p>El plan aún no tiene aplicaciones registradas.</p>}
          </Panel>
          <Panel title="Programación y seguimiento">
            <RecordDetails entries={[
              [hasRescheduledOccurrences ? 'Fecha y hora originales del plan' : 'Fecha y hora programadas', `${shortDate(detail.scheduledOn)} · ${detail.scheduledTime}`],
              ['Responsable', memberName(detail.assigneeId)],
              ['Fecha de seguimiento', shortDate(detail.followUpOn)],
              ['Tarea vinculada', detail.taskId ? `#${detail.taskId}` : 'Sin generar'],
              ...(detail.recurrence && detail.recurrence !== 'NONE'
                ? [[hasRescheduledOccurrences ? 'Frecuencia original' : 'Frecuencia', `${recurrenceLabels[detail.recurrence]} · ${detail.tasks?.length ?? 0} ocurrencias hasta ${detail.recurrenceUntil ?? '—'}`] as [string, string]] : []),
            ]} />
            {detail.followups.map(followup => <RecordNotes key={followup.id} title={`Revisión del ${shortDate(followup.reviewedAt)} · ${memberName(followup.reviewedBy)}`}>
              {followup.observations}
              {followup.analysisId && <small>Análisis de seguimiento #{followup.analysisId}</small>}
            </RecordNotes>)}
          </Panel>
          <Panel title="Diagnóstico y aprobación">
            <RecordDetails entries={[
              ['Análisis de referencia', analyses.find(sample => sample.id === detail.analysisId)?.reference ?? `#${detail.analysisId}`],
              ['Inspección vinculada', detail.inspectionId ? `#${detail.inspectionId}` : 'Sin vincular'],
              ['Autor', memberName(detail.createdBy)],
              ['Aprobación', detail.approvedBy ? [memberName(detail.approvedBy), detail.approvedAt && shortDate(detail.approvedAt)].filter(Boolean).join(' · ') : 'Pendiente'],
            ]} />
            <RecordNotes title="Diagnóstico">{detail.diagnosis}</RecordNotes>
            <RecordNotes title="Objetivo agronómico">{detail.objective}</RecordNotes>
            {detail.decisionReason && <RecordNotes title="Justificación de la decisión">{detail.decisionReason}</RecordNotes>}
          </Panel>
          <FertilizationContext plan={detail} analyses={analyses} data={data} />
        </> : <>
          <RecordContext icon={Sprout} title={applicationPlan?.product ?? `Plan #${detail.planId}`}
            subtitle={[applicationPlan && blockLabel(applicationPlan.blockId), shortDate(detail.occurredAt, applicationTimeZone), timeLabel(detail.occurredAt, applicationTimeZone)].filter(Boolean).join(' · ')}>
            <small>Cantidad aplicada</small>
            <strong>{number(detail.quantity, 6)} {applicationPlan && quantityUnit(applicationPlan.doseUnit)}</strong>
          </RecordContext>
          <Panel title="Datos de la aplicación">
            <RecordDetails entries={[
              ['Operador', memberName(detail.createdBy)], ['Cobertura declarada', `${number(detail.coverage, 6)} ${applicationPlan ? coverageUnit(applicationPlan.doseUnit) : ''}`],
              ['Lote del producto', detail.lot], ['Método', detail.method],
              ['Plan de fertilización', `#${detail.planId}`],
              ...(detail.inventoryMovementId != null ? [['Salida de inventario', `#${detail.inventoryMovementId}`] as [string, string]] : []),
              ...(role === 'ADMIN' && detail.costCop != null ? [['Costo contabilizado', formatCop(detail.costCop)] as [string, string]] : []),
              ...(detail.taskId ? [['Tarea vinculada', `#${detail.taskId}`] as [string, string]] : []),
            ]} />
            {detail.notes && <RecordNotes title="Observaciones de campo">{detail.notes}</RecordNotes>}
            {manager && !demo && applicationPlan && detail.inventoryMovementId != null && (correctingId === detail.id
              ? <FertilizationCorrectionForm key={detail.version} application={detail} unit={quantityUnit(applicationPlan.doseUnit)} busy={busy}
                onClose={() => setCorrectingId(undefined)} onSave={correction => saveCorrection(detail.id, correction)} />
              : <button type="button" className="button secondary" disabled={busy} onClick={() => setCorrectingId(detail.id)}>Corregir cantidad</button>)}
          </Panel>
          {Boolean(detail.corrections?.length) && <Panel title="Historial de correcciones">
            <ul aria-label="Historial de correcciones" className="fertilization-occurrence-history">{detail.corrections?.map(correction => {
              const unit = applicationPlan ? quantityUnit(applicationPlan.doseUnit) : '';
              return <li key={correction.id}>
                <RecordNotes title={`${number(correction.previousQuantity, 6)} → ${number(correction.quantity, 6)} ${unit}`}>
                  {correction.reason}
                  <small>{memberName(correction.correctedBy)} · <time dateTime={correction.correctedAt}>{shortDate(correction.correctedAt, farmBusinessTimeZone)} · {timeLabel(correction.correctedAt, farmBusinessTimeZone)}</time></small>
                  <small>Ajuste de inventario #{correction.inventoryMovementId}</small>
                  {role === 'ADMIN' && correction.costCop != null && correction.previousCostCop != null && <small>Costo {formatCop(correction.previousCostCop)} → {formatCop(correction.costCop)}</small>}
                </RecordNotes>
              </li>;
            })}</ul>
          </Panel>}
          {detail.coverageGeometry && <Panel title="Zona registrada en esta aplicación">
            <FertilizationApplicationCoverageMap block={data.blocks.find(block => block.id === applicationPlan?.blockId)}
              geometry={detail.coverageGeometry} />
          </Panel>}
          <PhotoGallery target={{ eventId: detail.eventId }} onBusyChange={setPhotoBusy} />
        </>}
      </div>
    </Modal>}
  </>;
}
