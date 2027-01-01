import { useEffect, useMemo, useRef, useState } from 'react';
import type { FormEvent, ReactNode } from 'react';
import type { LucideIcon } from 'lucide-react';
import {
  Activity,
  ArrowRight,
  CalendarDays,
  Check,
  CheckCircle2,
  ChevronRight,
  ClipboardCheck,
  ClipboardList,
  Download,
  FileText,
  History,
  Home,
  ListChecks,
  MapPin,
  MoreHorizontal,
  PackageCheck,
  Play,
  Plus,
  RefreshCw,
  Ruler,
  Sprout,
  Users,
} from 'lucide-react';
import { useApp } from '../context';
import { api, ApiError } from '../lib/api';
import { readCatalogForFarm, selectActiveCatalog, type CropCatalog } from '../lib/catalog';
import { demoSuggestions, readCalendarsForFarm, type CalendarSuggestion } from '../lib/calendar';
import {
  plantingKey,
  readPlantingDemo,
  refreshDemoPlanting,
  summarizePlanting,
  hasVarietyName,
  stageDate,
  matchesCycleMaterial,
  type Cycle,
  type MaterialLot,
  type PlantingData,
  type PlantingAssignee,
  type PlantingExecution,
  type PlantingPlan,
} from '../lib/planting';
import { csvCell, localDate } from '../lib/domain';
import PlantingFollowup from '../components/PlantingFollowup';
import PlantingPreparation from '../components/PlantingPreparation';
import PlantingTimeline from '../components/PlantingTimeline';
import FarmMap from '../components/FarmMap';
import PhotoGallery from '../components/PhotoGallery';
import { Badge, Empty, Loading, Modal, Notice } from '../components/ui';
import '../planting.css';

const statusLabels: Record<string, string> = {
  DRAFT: 'Planeación',
  PLANNED: 'Planeación',
  ESTABLISHING: 'Establecimiento',
  ACTIVE: 'Activo',
  CLOSED: 'Cerrado',
  CANCELED: 'Cancelado',
  APPROVED: 'Aprobado',
  RECEIVED: 'Recibido',
  ACCEPTED: 'Aceptado',
  REJECTED: 'Rechazado',
};

const stageLabels: Record<string, string> = {
  PLANNED: 'Planificación',
  ESTABLISHMENT: 'Establecimiento',
  VEGETATIVE: 'Vegetativo',
  FLOWERING: 'Floración',
  FILLING: 'Llenado',
  HARVEST: 'Cosecha',
  RENEWAL: 'Renovación',
  CLOSED: 'Cerrado',
};

const materialTypeLabels: Record<string, string> = {
  IN_VITRO: 'In vitro',
  CORM: 'Cormo',
  COLINO: 'Colino',
  OTHER: 'Otro',
};

const statusTone = (status: string) => {
  if (['REJECTED', 'CANCELED', 'CLOSED'].includes(status)) return 'red';
  if (status === 'RECEIVED') return 'neutral';
  if (status === 'ESTABLISHING') return 'blue';
  if (['DRAFT', 'PLANNED', 'APPROVED'].includes(status)) return 'green';
  return 'green';
};

const dateLabel = (value?: string | null) => {
  if (!value) return 'Sin fecha';
  const date = new Date(value + (value.length === 10 ? 'T12:00:00' : ''));
  return Number.isNaN(date.getTime()) ? value : date.toLocaleDateString('es-CO', { day: '2-digit', month: 'short', year: 'numeric' });
};

const numberLabel = (value: number | undefined, digits = 0) => new Intl.NumberFormat('es-CO', { maximumFractionDigits: digits }).format(Number(value ?? 0));
const emptyPlanting: PlantingData = { cycles: [], materialLots: [], plans: [], executions: [] };

type ExecutionSubmission = {
  requestId: string;
  executedOn: string;
  areaHa: number;
  plantsPlanted: number;
  plantsRejected: number;
  locationDetails: string | null;
  operatorNotes: string | null;
};

type ModalName = 'cycle' | 'assessment' | 'material' | 'materialDecision' | 'plan' | 'planDecision' | 'execution' | 'establishment' | 'stage' | null;
type DetailTab = 'summary' | 'material' | 'plan' | 'execution' | 'followup' | 'timeline' | 'files';
type DemoUpdate = (current: PlantingData) => PlantingData;

const tabs: { id: DetailTab; label: string; icon: LucideIcon }[] = [
  { id: 'summary', label: 'Resumen', icon: Activity },
  { id: 'material', label: 'Material vegetal', icon: PackageCheck },
  { id: 'plan', label: 'Plan de siembra', icon: ClipboardList },
  { id: 'execution', label: 'Ejecución', icon: Play },
  { id: 'followup', label: 'Seguimiento', icon: ListChecks },
  { id: 'timeline', label: 'Historial', icon: History },
  { id: 'files', label: 'Archivos', icon: FileText },
];

function readLinkedCheck() {
  const [page, query] = window.location.hash.slice(1).split('?');
  if (page !== 'planting' || !query) return null;
  const params = new URLSearchParams(query);
  const cycleId = Number(params.get('cycle'));
  const checkId = Number(params.get('check'));
  return Number.isSafeInteger(cycleId) && cycleId > 0 && Number.isSafeInteger(checkId) && checkId > 0
    ? { cycleId, checkId } : null;
}

function lastObservationDate(cycle: Cycle) {
  if (cycle.status === 'CANCELED') return null;
  if (cycle.status !== 'CLOSED') return localDate();
  if (!cycle.closedOn) return null;
  const previousDay = new Date(cycle.closedOn + 'T12:00:00');
  previousDay.setDate(previousDay.getDate() - 1);
  return localDate(previousDay);
}

export default function Planting() {
  const app = useApp();
  const { mode, farmId, data, profile, role, notify } = app;
  const canManage = role !== 'WORKER';
  const [planting, setPlanting] = useState<PlantingData>(() => mode === 'demo' ? readPlantingDemo() : emptyPlanting);
  const [catalog, setCatalog] = useState<CropCatalog[]>(() => mode === 'demo' ? selectActiveCatalog(readCatalogForFarm(farmId)) : []);
  const [members, setMembers] = useState<PlantingAssignee[]>([]);
  const [loading, setLoading] = useState(mode === 'live');
  const [loadError, setLoadError] = useState('');
  const [busy, setBusy] = useState(false);
  const [actionMenu, setActionMenu] = useState(false);
  const [modal, setModal] = useState<ModalName>(null);
  const [activePlan, setActivePlan] = useState<PlantingPlan | null>(null);
  const executionRequestId = useRef('');
  const executionInFlight = useRef(false);
  const unconfirmedExecutions = useRef(new Map<string, ExecutionSubmission>());
  const [pendingExecution, setPendingExecution] = useState<ExecutionSubmission | null>(null);
  const [activeMaterial, setActiveMaterial] = useState<MaterialLot | null>(null);
  const [selectedCycleId, setSelectedCycleId] = useState<number | undefined>();
  const [detailTab, setDetailTab] = useState<DetailTab>('summary');
  const [linkedCheck, setLinkedCheck] = useState(readLinkedCheck);
  const [focusCheckId, setFocusCheckId] = useState<number | null>(null);
  const [cycleFilter, setCycleFilter] = useState('all');
  const [cycleCropId, setCycleCropId] = useState('');
  const [cycleVarietyId, setCycleVarietyId] = useState('');
  const [calendarSuggestion, setCalendarSuggestion] = useState<CalendarSuggestion | null>(null);
  const [cycleFrom, setCycleFrom] = useState(localDate());
  const [cycleTo, setCycleTo] = useState(localDate());

  const cycleCrop = catalog.find(crop => String(crop.id) === cycleCropId);
  const cycleVarieties = useMemo(() => cycleCrop?.varieties ?? [], [cycleCrop]);
  const cycleVariety = cycleVarieties.find(variety => String(variety.id) === cycleVarietyId);
  const blocks = data.blocks.filter(block => block.field.farm.id === farmId);
  const visibleCycles = planting.cycles.filter(cycle => cycleFilter === 'all' || String(cycle.blockId) === cycleFilter);
  const selectedCycle = visibleCycles.find(cycle => cycle.id === selectedCycleId) ?? visibleCycles[0];
  const cycleOpen = !!selectedCycle && !['CLOSED', 'CANCELED'].includes(selectedCycle.status);
  const maxObservationDate = selectedCycle && lastObservationDate(selectedCycle);
  const cycleVarietyName = hasVarietyName(selectedCycle?.variety) ? selectedCycle.variety?.trim() : undefined;
  const selectedBlock = blocks.find(block => block.id === selectedCycle?.blockId);
  const selectedField = selectedBlock?.field;
  const selectedPlans = planting.plans.filter(plan => Number(plan.cycleId) === selectedCycle?.id);
  const cycleResowings = (planting.resowings ?? []).filter(record => record.cycleId === selectedCycle?.id);
  const cyclePlanLotIds = new Set([...selectedPlans, ...cycleResowings].map(record => record.materialLotId));
  const linkedCycle = linkedCheck && planting.cycles.find(cycle => cycle.id === linkedCheck.cycleId
    && blocks.some(block => block.id === cycle.blockId)
    && cycle.establishmentChecks?.some(check => check.id === linkedCheck.checkId));
  const cycleRows = data.rows.filter(row => row.block.id === selectedCycle?.blockId && (!selectedCycle?.rowId || row.id === selectedCycle.rowId));
  const cycleMaterials = planting.materialLots.filter(material => material.farmId === farmId &&
    (material.cycleId === selectedCycle?.id || cyclePlanLotIds.has(material.id)));
  const eligibleLots = planting.materialLots.filter(material => material.farmId === farmId
    && material.status === 'ACCEPTED' && (material.cycleId == null || material.cycleId === selectedCycle?.id));
  const planMaterialOptions = selectedCycle ? eligibleLots.filter(lot => matchesCycleMaterial(lot, selectedCycle)) : [];
  const canCreatePlan = cycleOpen && canManage && selectedCycle.siteAssessment?.status === 'APPROVED' && planMaterialOptions.length > 0;
  const acceptedMaterials = cycleMaterials.filter(material => material.status === 'ACCEPTED');
  const selectedExecutions = planting.executions.filter(execution => selectedPlans.some(plan => plan.id === Number(execution.planId)));
  const summary = selectedCycle?.summary ?? summarizePlanting(selectedPlans, selectedExecutions, selectedCycle?.establishmentChecks);
  const approvedPlan = selectedPlans.find(plan => plan.status === 'APPROVED');
  const executionPlan = selectedPlans.find(canOpenExecution);
  const plannedArea = planting.plans.reduce((total, plan) => plan.status === 'APPROVED' ? total + Number(plan.plannedAreaHa) : total, 0);
  const activeMaterialLot = planting.materialLots.find(lot => lot.id === activePlan?.materialLotId);
  const activePlanSummary = activePlan && summarizePlanting([activePlan], selectedExecutions.filter(execution => execution.planId === activePlan.id));
  const totalArea = blocks.reduce((total, block) => total + Number(block.areaHa || 0), 0);
  const progressFlags = [
    selectedCycle?.siteAssessment?.status === 'APPROVED',
    acceptedMaterials.length > 0,
    Boolean(approvedPlan),
    selectedExecutions.length > 0 && summary.remainingAreaHa <= 0 && summary.remainingPlants <= 0,
    selectedCycle?.status === 'CLOSED',
  ];
  const progress = Math.round(progressFlags.filter(Boolean).length / progressFlags.length * 100);
  const nextStep = selectedCycle?.status === 'CLOSED' ? 'Ciclo cerrado' : !selectedCycle?.siteAssessment
    ? 'Evaluar el lote'
    : selectedCycle.siteAssessment.status !== 'APPROVED'
      ? 'Aprobar la evaluación'
      : !planMaterialOptions.length
        ? 'Aceptar material vegetal'
        : !selectedPlans.length
          ? 'Crear el plan de siembra'
          : !selectedExecutions.length
            ? 'Generar tarea y ejecutar'
            : summary.remainingPlants > 0 && summary.remainingAreaHa > 0 && approvedPlan
              ? 'Continuar las jornadas de siembra'
            : !summary.lastCheckOn
              ? 'Registrar seguimiento'
              : 'Mantener el seguimiento';

  useEffect(() => {
    const onHashChange = () => setLinkedCheck(readLinkedCheck());
    window.addEventListener('hashchange', onHashChange);
    return () => window.removeEventListener('hashchange', onHashChange);
  }, []);

  useEffect(() => {
    if (loading || !linkedCheck || !linkedCycle) return;
    setCycleFilter('all');
    setModal(null);
    setActionMenu(false);
    setSelectedCycleId(linkedCycle.id);
    setDetailTab('followup');
    setFocusCheckId(linkedCheck.checkId);
    setLinkedCheck(null);
  }, [linkedCheck, linkedCycle, loading]);

  useEffect(() => {
    if (focusCheckId == null || detailTab !== 'followup') return;
    const control = document.getElementById('establishment-check-' + focusCheckId);
    if (control) {
      control.focus({ preventScroll: true });
      control.scrollIntoView({ block: 'center' });
      setFocusCheckId(null);
    }
  }, [focusCheckId, detailTab, loading]);

  async function reload(isActive = () => true) {
    setLoading(true);
    setLoadError('');
    try {
      if (mode === 'live') {
        const people = canManage
          ? api.plantingAssignees(farmId)
          : Promise.resolve([{ userId: profile.user.id, name: profile.user.name }]);
        const [savedPlanting, savedCatalog, savedMembers] = await Promise.all([api.planting(farmId), api.cropCatalog(farmId), people]);
        if (!isActive()) return;
        setPlanting(savedPlanting);
        setCatalog(selectActiveCatalog(savedCatalog));
        setMembers(savedMembers);
        setSelectedCycleId(current => savedPlanting.cycles.some(cycle => cycle.id === current) ? current : savedPlanting.cycles[0]?.id);
      } else {
        const saved = readPlantingDemo();
        setPlanting(saved);
        setCatalog(selectActiveCatalog(readCatalogForFarm(farmId)));
        setMembers([
          { userId: profile.user.id, name: profile.user.name },
          { userId: 2, name: 'María González' },
        ]);
        setSelectedCycleId(current => saved.cycles.some(cycle => cycle.id === current) ? current : saved.cycles[0]?.id);
      }
    } catch (failure) {
      if (isActive()) setLoadError(failure instanceof Error ? failure.message : 'No se pudo cargar siembra y ciclos.');
    } finally {
      if (isActive()) setLoading(false);
    }
  }

  useEffect(() => {
    let active = true;
    setModal(null);
    setActionMenu(false);
    setCycleFilter('all');
    setPendingExecution(null);
    if (mode === 'live') {
      setPlanting(emptyPlanting);
      setCatalog([]);
      setMembers([]);
    }
    void reload(() => active);
    return () => { active = false; };
  }, [farmId, mode, canManage, profile.user.email, profile.user.id, profile.user.name, role]);

  useEffect(() => {
    if (mode !== 'demo') return;
    try {
      localStorage.setItem('agrovision.' + plantingKey + '.v1', JSON.stringify(planting));
    } catch {
      notify('No se pudo guardar el cambio local de siembra.', true);
    }
  }, [mode, planting, notify]);

  useEffect(() => {
    if (!catalog.length) {
      setCycleCropId('');
      setCycleVarietyId('');
      return;
    }
    setCycleCropId(current => catalog.some(crop => String(crop.id) === current) ? current : String(catalog[0].id));
  }, [catalog]);

  useEffect(() => {
    setCycleVarietyId(current => cycleVarieties.some(variety => String(variety.id) === current) ? current : cycleVarieties[0] ? String(cycleVarieties[0].id) : '');
  }, [cycleVarieties]);

  useEffect(() => {
    setCalendarSuggestion(null);
    if (modal !== 'cycle' || !cycleCropId) return;
    const cropId = Number(cycleCropId);
    const varietyId = cycleVarietyId ? Number(cycleVarietyId) : undefined;
    const suggestions = mode === 'live'
      ? api.plantingCalendarSuggestions(farmId, cropId, varietyId)
      : Promise.resolve(demoSuggestions(readCalendarsForFarm(farmId), cropId, varietyId));
    let active = true;
    void suggestions.then(result => {
      if (!active) return;
      const suggestion = result[0] ?? null;
      setCalendarSuggestion(suggestion);
      if (suggestion?.windowFrom) setCycleFrom(suggestion.windowFrom);
      if (suggestion?.windowTo) setCycleTo(suggestion.windowTo);
    }).catch(() => {
      if (active) setCalendarSuggestion(null);
    });
    return () => { active = false; };
  }, [modal, farmId, mode, cycleCropId, cycleVarietyId]);

  function applyDemo(update: DemoUpdate) {
    setPlanting(current => refreshDemoPlanting(update(current)));
  }

  async function refreshTasks() {
    try {
      await app.refresh(true);
    } catch {
      notify('Cambio guardado. Recarga la página para actualizar la lista de tareas.', true);
    }
  }

  async function post<T extends { id: number }>(path: string, payload: unknown, demoUpdate: DemoUpdate | undefined,
    message: string | ((saved?: T) => string), close = true) {
    setBusy(true);
    try {
      let saved;
      if (mode === 'live') {
        saved = await api.plantingAction<T>(path, payload);
        await reload();
      } else if (demoUpdate) {
        applyDemo(demoUpdate);
      }
      if (close) setModal(null);
      notify(typeof message === 'function' ? message(saved) : message);
      return saved;
    } catch (failure) {
      notify(failure instanceof Error ? failure.message : 'No se pudo guardar el registro.', true);
    } finally {
      setBusy(false);
    }
  }

  function formText(form: FormData, key: string) {
    return String(form.get(key) ?? '').trim();
  }

  function nextId(values: { id: number }[]) {
    return Math.max(0, ...values.map(value => value.id)) + 1;
  }

  function openNewCycle() {
    setActionMenu(false);
    setCycleFrom(localDate());
    setCycleTo(localDate());
    setCalendarSuggestion(null);
    setModal('cycle');
  }

  async function createCycle(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    const blockId = Number(formText(form, 'blockId'));
    if (!cycleCrop) return;
    const crop = cycleCrop.name;
    const variety = cycleVariety?.name;
    const payload = {
      blockId,
      rowId: null,
      cropId: cycleCrop ? Number(cycleCrop.id) : null,
      varietyId: cycleVariety ? Number(cycleVariety.id) : null,
      code: formText(form, 'code'),
      crop,
      variety,
      plannedPlantingFrom: formText(form, 'plannedPlantingFrom'),
      plannedPlantingTo: formText(form, 'plannedPlantingTo'),
      expectedHarvestOn: formText(form, 'expectedHarvestOn') || null,
      notes: formText(form, 'notes') || null,
    };
    if (!payload.code || !payload.plannedPlantingFrom || !payload.plannedPlantingTo) {
      notify('Completa el código y la ventana de siembra.', true);
      return;
    }
    if (payload.plannedPlantingTo < payload.plannedPlantingFrom) {
      notify('La fecha final debe ser posterior a la fecha inicial.', true);
      return;
    }
    let createdId;
    if (mode === 'demo') {
      const id = nextId(planting.cycles);
      const cycle: Cycle = {
        id,
        blockId,
        cropId: payload.cropId ?? undefined,
        varietyId: payload.varietyId ?? undefined,
        code: payload.code,
        crop,
        variety,
        status: 'DRAFT',
        currentStage: 'PLANNED',
        plannedPlantingFrom: payload.plannedPlantingFrom,
        plannedPlantingTo: payload.plannedPlantingTo,
        expectedHarvestOn: payload.expectedHarvestOn ?? undefined,
        notes: payload.notes ?? undefined,
        version: 0,
        siteAssessment: null,
        stageHistory: [{ id: 1, stage: 'PLANNED', observedOn: payload.plannedPlantingFrom, notes: 'Ciclo creado' }],
        establishmentChecks: [],
      };
      applyDemo(current => ({ ...current, cycles: [cycle, ...current.cycles] }));
      createdId = id;
      setModal(null);
      notify('Ciclo creado en la demostración.');
    } else {
      const created = await post('cycles', payload, undefined, 'Ciclo creado.');
      if (!created) return;
      createdId = created.id;
    }
    if (cycleFilter !== 'all') setCycleFilter(String(blockId));
    setSelectedCycleId(createdId);
    setDetailTab('summary');
  }

  async function createAssessment(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!selectedCycle) return;
    const form = new FormData(event.currentTarget);
    const payload = {
      previousUse: formText(form, 'previousUse'),
      neighboringUses: formText(form, 'neighboringUses') || null,
      slope: formText(form, 'slope') || null,
      drainage: formText(form, 'drainage'),
      floodingRisk: formText(form, 'floodingRisk'),
      windRisk: formText(form, 'windRisk') || null,
      contaminationRisk: formText(form, 'contaminationRisk') || null,
      phytosanitaryRisk: formText(form, 'phytosanitaryRisk') || null,
      environmentalRestrictions: formText(form, 'environmentalRestrictions') || null,
      evidenceNotes: formText(form, 'evidenceNotes') || null,
    };
    await post(
      'cycles/' + selectedCycle.id + '/site-assessment',
      payload,
      current => ({
        ...current,
        cycles: current.cycles.map(cycle => cycle.id === selectedCycle.id
          ? {
              ...cycle,
              siteAssessment: {
                id: nextId(current.cycles.flatMap(item => item.siteAssessment ? [item.siteAssessment] : [])),
                status: 'DRAFT',
                version: 0,
                previous_use: payload.previousUse,
                neighboring_uses: payload.neighboringUses ?? undefined,
                slope: payload.slope ?? undefined,
                drainage: payload.drainage,
                flooding_risk: payload.floodingRisk,
                wind_risk: payload.windRisk ?? undefined,
                contamination_risk: payload.contaminationRisk ?? undefined,
                phytosanitary_risk: payload.phytosanitaryRisk ?? undefined,
                environmental_restrictions: payload.environmentalRestrictions ?? undefined,
                evidence_notes: payload.evidenceNotes ?? undefined,
              },
            }
          : cycle),
      }),
      'Evaluación de lote registrada.',
    );
  }

  async function decideAssessment(approve: boolean) {
    if (!selectedCycle?.siteAssessment) return;
    const reason = approve ? 'Evaluación revisada y aprobada para continuar con la planeación.' : 'Evaluación requiere ajustes antes de continuar.';
    const path = 'cycles/' + selectedCycle.id + '/site-assessment/' + (approve ? 'approve' : 'reject');
    await post(
      path,
      { version: selectedCycle.siteAssessment.version, reason },
      current => ({
        ...current,
        cycles: current.cycles.map(cycle => cycle.id === selectedCycle.id
          ? { ...cycle, siteAssessment: cycle.siteAssessment ? { ...cycle.siteAssessment, status: approve ? 'APPROVED' : 'REJECTED', version: cycle.siteAssessment.version + 1, decision_reason: reason } : cycle.siteAssessment }
          : cycle),
      }),
      approve ? 'Evaluación aprobada.' : 'Evaluación rechazada.',
      false,
    );
  }

  async function createMaterial(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!selectedCycle) return;
    const form = new FormData(event.currentTarget);
    const payload = {
      farmId,
      cycleId: selectedCycle.id,
      cropId: selectedCycle.cropId ?? null,
      varietyId: selectedCycle.varietyId ?? null,
      materialType: formText(form, 'materialType'),
      crop: selectedCycle.crop,
      variety: cycleVarietyName ?? formText(form, 'variety'),
      supplier: formText(form, 'supplier'),
      sourceReference: formText(form, 'sourceReference'),
      certificationReference: formText(form, 'certificationReference') || null,
      quantityReceived: Number(formText(form, 'quantityReceived')),
      healthInspection: formText(form, 'healthInspection'),
    };
    if (!hasVarietyName(payload.variety)) {
      notify('Indica la variedad real del material vegetal.', true);
      return;
    }
    if (!payload.quantityReceived || payload.quantityReceived < 0) {
      notify('Registra una cantidad recibida válida.', true);
      return;
    }
    const materialId = nextId(planting.materialLots);
    await post(
      'material-lots',
      payload,
      current => ({
        ...current,
        materialLots: [{
          id: materialId,
          ...payload,
          cropId: payload.cropId ?? undefined,
          varietyId: payload.varietyId ?? undefined,
          materialType: payload.materialType,
          crop: payload.crop,
          variety: payload.variety,
          quantityReceived: payload.quantityReceived,
          quantityAccepted: 0,
          quantityRejected: 0,
          status: 'RECEIVED',
          version: 0,
          healthInspection: payload.healthInspection,
          sourceReference: payload.sourceReference,
          certificationReference: payload.certificationReference ?? undefined,
        }, ...current.materialLots],
      }),
      'Material vegetal recibido.',
    );
  }

  function openMaterialDecision(material: MaterialLot) {
    setActiveMaterial(material);
    setModal('materialDecision');
  }

  async function decideMaterial(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!activeMaterial) return;
    const form = new FormData(event.currentTarget);
    const status = formText(form, 'status');
    const accepted = Number(formText(form, 'quantityAccepted') || 0);
    const rejectedInput = Number(formText(form, 'quantityRejected') || 0);
    const rejected = status === 'REJECTED' ? Math.max(rejectedInput, activeMaterial.quantityReceived) : rejectedInput;
    const reason = formText(form, 'reason');
    if (status === 'ACCEPTED' && accepted <= 0) {
      notify('Un lote aceptado debe tener cantidad aceptada.', true);
      return;
    }
    if (accepted + rejected > activeMaterial.quantityReceived) {
      notify('La cantidad aceptada y rechazada no puede superar la recibida.', true);
      return;
    }
    await post(
      'material-lots/' + activeMaterial.id + '/decision',
      { version: activeMaterial.version, status, quantityAccepted: accepted, quantityRejected: rejected, reason },
      current => ({
        ...current,
        materialLots: current.materialLots.map(material => material.id === activeMaterial.id
          ? { ...material, status, quantityAccepted: accepted, quantityRejected: rejected, version: material.version + 1, decisionReason: reason }
          : material),
      }),
      status === 'ACCEPTED' ? 'Material vegetal aceptado.' : 'Material vegetal rechazado.',
    );
  }

  async function createPlan(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!selectedCycle) return;
    const form = new FormData(event.currentTarget);
    const payload = {
      cycleId: selectedCycle.id,
      materialLotId: Number(formText(form, 'materialLotId')),
      plannedAreaHa: Number(formText(form, 'plannedAreaHa')),
      plantingSystem: formText(form, 'plantingSystem'),
      rowSpacingM: Number(formText(form, 'rowSpacingM')),
      plantSpacingM: Number(formText(form, 'plantSpacingM')),
      targetDensityHa: Number(formText(form, 'targetDensityHa')),
      targetPlants: Number(formText(form, 'targetPlants')),
      windowFrom: formText(form, 'windowFrom'),
      windowTo: formText(form, 'windowTo'),
      responsibleId: Number(formText(form, 'responsibleId')),
      technicalBasis: formText(form, 'technicalBasis'),
    };
    if (!payload.plannedAreaHa || !payload.targetDensityHa || !payload.targetPlants || !payload.windowFrom || !payload.windowTo) {
      notify('Completa el área, densidad, plantas y ventana del plan.', true);
      return;
    }
    const planId = nextId(planting.plans);
    await post(
      'plans',
      payload,
      current => ({
        ...current,
        plans: [{
          id: planId,
          ...payload,
          status: 'DRAFT',
          taskId: undefined,
          version: 0,
        }, ...current.plans],
      }),
      'Plan de siembra creado.',
    );
  }

  function openPlanDecision(plan: PlantingPlan) {
    setActivePlan(plan);
    setModal('planDecision');
  }

  async function decidePlan(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!activePlan) return;
    const form = new FormData(event.currentTarget);
    const status = formText(form, 'status');
    const reason = formText(form, 'reason');
    const approve = status === 'APPROVED';
    if (approve && !planMaterialOptions.some(lot => lot.id === activePlan.materialLotId)) {
      notify('El lote de material no corresponde al cultivo y la variedad del ciclo.', true);
      return;
    }
    if (mode === 'demo' && approve && activePlan.targetPlants > (activeMaterialLot?.quantityAvailable ?? 0)) {
      notify('El saldo disponible del lote es insuficiente para reservar las plantas objetivo.', true);
      return;
    }
    await post(
      'plans/' + activePlan.id + '/' + (approve ? 'approve' : 'cancel'),
      { version: activePlan.version, reason },
      current => ({
        ...current,
        plans: current.plans.map(plan => plan.id === activePlan.id ? { ...plan, status, quantityReserved: approve ? plan.targetPlants : 0, version: plan.version + 1 } : plan),
        cycles: approve ? current.cycles.map(cycle => cycle.id === activePlan.cycleId && cycle.status === 'DRAFT' ? { ...cycle, status: 'PLANNED', version: cycle.version + 1 } : cycle) : current.cycles,
      }),
      approve ? 'Plan aprobado.' : 'Plan cancelado.',
    );
  }

  async function generateTask(plan: PlantingPlan) {
    if (!canManage || !cycleOpen || plan.taskId) return;
    if (mode === 'live') {
      const saved = await post('plans/' + plan.id + '/task', undefined, undefined, 'Tarea generada para Mi trabajo de hoy.');
      if (saved) await refreshTasks();
      return;
    }
    const taskId = 'task-planting-' + Date.now();
    applyDemo(current => ({ ...current, plans: current.plans.map(item => item.id === plan.id ? { ...item, taskId, version: item.version + 1 } : item) }));
    const block = blocks.find(item => item.id === selectedCycle?.blockId);
    const responsible = members.find(member => member.userId === plan.responsibleId);
    app.setTasks(previous => [...previous, {
      id: taskId,
      farmId,
      blockId: block?.id,
      assigneeId: plan.responsibleId,
      title: 'Siembra · ' + (selectedCycle?.code ?? 'ciclo'),
      activity: 'planting',
      date: plan.windowFrom,
      time: '07:00',
      assignee: responsible?.name ?? 'Responsable',
      priority: 'Media',
      status: 'pending',
      plantingClosed: false,
      plantingHasExecution: false,
      version: 0,
      instructions: 'Ejecuta el plan de siembra aprobado. Registra ubicación, conteos y novedades del material vegetal.',
    }]);
    notify('Tarea generada para Mi trabajo de hoy.');
  }

  function executionStorageKey(planId: number) {
    return `agrovision.planting.pending.${profile.user.id}.${farmId}.${planId}`;
  }

  function rememberExecution(key: string, submission: ExecutionSubmission | null) {
    if (submission) unconfirmedExecutions.current.set(key, submission);
    else unconfirmedExecutions.current.delete(key);
    try {
      if (submission) sessionStorage.setItem(key, JSON.stringify(submission));
      else sessionStorage.removeItem(key);
    } catch {
      // The in-memory copy also supports retrying when session storage is unavailable.
    }
  }

  function readPendingExecution(plan: PlantingPlan) {
    const key = executionStorageKey(plan.id);
    let pending = mode === 'live' ? unconfirmedExecutions.current.get(key) ?? null : null;
    if (mode === 'live' && !pending) {
      try {
        const stored = JSON.parse(sessionStorage.getItem(key) ?? 'null');
        if (stored?.requestId && stored?.executedOn) pending = stored;
      } catch {
        pending = null;
      }
    }
    return pending;
  }

  function canOpenExecution(plan: PlantingPlan) {
    return plan.status === 'APPROVED' && !!plan.taskId && (canManage || plan.responsibleId === profile.user.id)
      && (cycleOpen || !!readPendingExecution(plan));
  }

  function openExecution(plan: PlantingPlan) {
    const pending = readPendingExecution(plan);
    if (!cycleOpen && !pending) return;
    executionRequestId.current = pending?.requestId ?? crypto.randomUUID();
    setPendingExecution(pending);
    setActivePlan(plan);
    setModal('execution');
  }

  async function createExecution(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!selectedCycle || !activePlan || !activePlanSummary || executionInFlight.current) return;
    const form = new FormData(event.currentTarget);
    const payload = pendingExecution ?? {
      requestId: executionRequestId.current,
      executedOn: formText(form, 'executedOn'),
      areaHa: Number(formText(form, 'areaHa')),
      plantsPlanted: Number(formText(form, 'plantsPlanted')),
      plantsRejected: Number(formText(form, 'plantsRejected') || 0),
      locationDetails: formText(form, 'locationDetails') || null,
      operatorNotes: formText(form, 'operatorNotes') || null,
    };
    if (!payload.executedOn || payload.areaHa <= 0 || payload.plantsPlanted <= 0) {
      notify('Completa la fecha, el área y el conteo de plantas.', true);
      return;
    }
    if (!pendingExecution && !cycleOpen) {
      notify('El ciclo está cerrado o cancelado.', true);
      return;
    }
    if (!pendingExecution && !planMaterialOptions.some(lot => lot.id === activePlan.materialLotId)) {
      notify('El lote de material no corresponde al cultivo y la variedad del ciclo.', true);
      return;
    }
    if (mode === 'demo' && (payload.areaHa > activePlanSummary.remainingAreaHa || payload.plantsPlanted > activePlanSummary.remainingPlants)) {
      notify('La jornada supera el área o las plantas pendientes del plan.', true);
      return;
    }
    if (mode === 'demo' && payload.plantsPlanted + payload.plantsRejected > (activePlan.quantityReserved ?? 0) + (activeMaterialLot?.quantityAvailable ?? 0)) {
      notify('El material reservado y el disponible del lote son insuficientes para esta jornada.', true);
      return;
    }
    const storageKey = executionStorageKey(activePlan.id);
    executionInFlight.current = true;
    setBusy(true);
    try {
      if (mode === 'live') {
        rememberExecution(storageKey, payload);
        await api.plantingAction('plans/' + activePlan.id + '/executions', payload);
        rememberExecution(storageKey, null);
        setPendingExecution(null);
        await reload();
      } else {
        const eventId = await app.create('events', {
          eventType: 'HANDLING_EVENT',
          blockId: selectedCycle.blockId,
          occurredAt: payload.executedOn + 'T07:00:00',
          notes: 'Siembra · plan #' + activePlan.id + ' · ' + payload.plantsPlanted + ' plantas',
        });
        const execution: PlantingExecution = { id: nextId(planting.executions), planId: activePlan.id, eventId, ...payload, locationDetails: payload.locationDetails ?? undefined, operatorNotes: payload.operatorNotes ?? undefined };
        applyDemo(current => ({
          ...current,
          executions: [execution, ...current.executions],
          plans: current.plans.map(plan => plan.id === activePlan.id ? {
            ...plan, quantityReserved: Math.max(0, (plan.quantityReserved ?? 0) - payload.plantsPlanted - payload.plantsRejected),
          } : plan),
          cycles: current.cycles.map(cycle => cycle.id === selectedCycle.id ? {
            ...cycle,
            status: ['DRAFT', 'PLANNED'].includes(cycle.status) ? 'ESTABLISHING' : cycle.status,
            currentStage: cycle.currentStage === 'PLANNED' ? 'ESTABLISHMENT' : cycle.currentStage,
            plantedOn: cycle.plantedOn && cycle.plantedOn < payload.executedOn ? cycle.plantedOn : payload.executedOn,
            version: cycle.version + 1,
          } : cycle),
        }));
        app.setTasks(previous => previous.map(task => {
          if (task.id !== String(activePlan.taskId)) return task;
          return task.status === 'pending'
            ? { ...task, status: 'progress', plantingHasExecution: true, version: (task.version ?? 0) + 1 }
            : { ...task, plantingHasExecution: true };
        }));
      }
      setModal(null);
      notify('Ejecución de siembra registrada.');
      if (mode === 'live') await refreshTasks();
    } catch (failure) {
      const isUnconfirmed = mode === 'live' && (!(failure instanceof ApiError) || failure.status === 0
        || failure.status === 401 || failure.status === 408 || failure.status >= 500);
      if (isUnconfirmed) {
        setPendingExecution(payload);
        notify('No se pudo confirmar la jornada. Reintenta con los mismos datos.', true);
      } else {
        if (mode === 'live') rememberExecution(storageKey, null);
        setPendingExecution(null);
        if (!cycleOpen) setModal(null);
        notify(failure instanceof Error ? failure.message : 'No se pudo registrar la ejecución.', true);
      }
    } finally {
      executionInFlight.current = false;
      setBusy(false);
    }
  }

  async function createEstablishment(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!selectedCycle) return;
    const form = new FormData(event.currentTarget);
    const payload = {
      rowId: selectedCycle.rowId ?? (Number(formText(form, 'rowId')) || null),
      checkedOn: formText(form, 'checkedOn'),
      plantsChecked: Number(formText(form, 'plantsChecked')),
      survivingPlants: Number(formText(form, 'survivingPlants')),
      deadPlants: Number(formText(form, 'deadPlants')),
      replacedPlants: Number(formText(form, 'replacedPlants') || 0),
      uniformity: formText(form, 'uniformity') || null,
      causes: formText(form, 'causes') || null,
      notes: formText(form, 'notes') || null,
    };
    if (payload.survivingPlants + payload.deadPlants > payload.plantsChecked) {
      notify('La suma de plantas vivas y muertas supera el conteo revisado.', true);
      return;
    }
    await post(
      'cycles/' + selectedCycle.id + '/establishment-checks',
      payload,
      current => ({
        ...current,
        cycles: current.cycles.map(cycle => cycle.id === selectedCycle.id
          ? { ...cycle, establishmentChecks: [{ id: nextId(current.cycles.flatMap(item => item.establishmentChecks ?? [])), ...payload, uniformity: payload.uniformity ?? undefined, causes: payload.causes ?? undefined, notes: payload.notes ?? undefined }, ...(cycle.establishmentChecks ?? [])] }
          : cycle),
      }),
      'Seguimiento de establecimiento registrado.',
    );
  }

  async function observeStage(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!selectedCycle || !maxObservationDate) return;
    const form = new FormData(event.currentTarget);
    const payload = { stage: formText(form, 'stage'), observedOn: formText(form, 'observedOn'), notes: formText(form, 'notes') || null };
    if (payload.stage === 'CLOSED' && !canManage) return;
    if (payload.observedOn > maxObservationDate) {
      notify('La fecha de observación debe ser anterior al cierre.', true);
      return;
    }
    const closesBeforeLastExecution = payload.stage === 'CLOSED' && (
      (summary.lastExecutionOn != null && payload.observedOn < summary.lastExecutionOn)
      || cycleResowings.some(record => record.executedOn && record.executedOn > payload.observedOn));
    const isHistorical = !cycleOpen || closesBeforeLastExecution
      || (selectedCycle.plantedOn != null && selectedCycle.plantedOn > payload.observedOn)
      || selectedCycle.stageHistory?.some(stage => stageDate(stage) > payload.observedOn
        && !(stage.stage === 'PLANNED' && stageDate(stage) > localDate()));
    const saved = await post<Cycle>(
      'cycles/' + selectedCycle.id + '/stages',
      payload,
      current => ({
        ...current,
        cycles: current.cycles.map(cycle => {
          if (cycle.id !== selectedCycle.id) return cycle;
          const history = cycle.stageHistory ?? [];
          const stageHistory = [{ id: nextId(history), stage: payload.stage, observedOn: payload.observedOn, notes: payload.notes ?? undefined }, ...history]
            .sort((a, b) => stageDate(b).localeCompare(stageDate(a)) || b.id - a.id);
          if (isHistorical) return { ...cycle, stageHistory };
          return {
            ...cycle, stageHistory, currentStage: payload.stage,
            closedOn: payload.stage === 'CLOSED' ? payload.observedOn : null,
            status: payload.stage === 'CLOSED' ? 'CLOSED' : payload.stage === 'PLANNED' ? 'PLANNED' : 'ACTIVE',
            version: cycle.version + 1,
          };
        }),
      }),
      result => {
        if (payload.stage !== 'CLOSED') {
          return isHistorical ? 'Observación histórica guardada.' : 'Estado fenológico actualizado.';
        }
        const closed = result ? result.status === 'CLOSED' && result.closedOn === payload.observedOn : !isHistorical;
        return closed ? 'Ciclo cerrado.' : 'Cierre histórico registrado. El estado del ciclo se conserva.';
      },
    );
    if (saved?.status === 'CLOSED' && saved.closedOn === payload.observedOn && payload.stage === 'CLOSED') await refreshTasks();
    if (mode === 'demo' && payload.stage === 'CLOSED' && !isHistorical) {
      const canceledTasks = new Set(cycleResowings.filter(record => record.status === 'SCHEDULED').map(record => String(record.taskId)));
      const planTasks = new Map(selectedPlans.filter(plan => plan.taskId).map(plan => [String(plan.taskId), plan.id]));
      const preparationTaskId = planting.preparations?.[selectedCycle.id]?.taskId;
      app.setTasks(previous => previous.map(task => {
        if (task.id === preparationTaskId) {
          if (['completed', 'review'].includes(task.status)) return { ...task, plantingClosed: true };
          return { ...task, plantingClosed: true, status: 'blocked', notes: task.notes || 'Preparación bloqueada por cierre del ciclo.',
            version: (task.version ?? 0) + 1 };
        }
        if (canceledTasks.has(task.id)) {
          return { ...task, status: 'blocked', resowingStatus: 'CANCELED', version: (task.version ?? 0) + 1 };
        }
        const planId = planTasks.get(task.id);
        if (!planId) return task;
        const plantingHasExecution = selectedExecutions.some(execution => execution.planId === planId);
        const closedTask = { ...task, plantingClosed: true, plantingHasExecution };
        if (task.status === 'completed' || (task.status === 'review' && plantingHasExecution)) return closedTask;
        return {
          ...closedTask, status: 'blocked', notes: task.notes || 'Siembra bloqueada por cierre del ciclo.',
          version: (task.version ?? 0) + 1,
        };
      }));
    }
  }

  function exportCycles() {
    const rows = [
      ['Código', 'Cultivo', 'Variedad', 'Estado', 'Lote', 'Inicio', 'Fin', 'Área del lote (ha)'],
      ...planting.cycles.map(cycle => {
        const block = blocks.find(item => item.id === cycle.blockId);
        return [cycle.code, cycle.crop, cycle.variety, statusLabels[cycle.status] ?? cycle.status, block?.code ?? cycle.blockId, cycle.plannedPlantingFrom, cycle.plannedPlantingTo, block?.areaHa ?? ''];
      }),
    ];
    const csv = rows.map(row => row.map(csvCell).join(',')).join('\n');
    const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8' }));
    const link = document.createElement('a');
    link.href = url;
    link.download = 'agrovision-ciclos.csv';
    link.click();
    URL.revokeObjectURL(url);
    notify('Exportación de ciclos preparada.');
  }

  if (loading) return <div className="page-stack planting-screen"><Loading /></div>;
  if (loadError) return <div className="page-stack planting-screen"><h1>Siembra y ciclos</h1><p className="form-error" role="alert">{loadError}</p><button className="button secondary" onClick={() => void reload()}><RefreshCw size={16} />Reintentar</button></div>;

  if (linkedCheck && !linkedCycle) return <Empty title="Control no disponible" description="El control de resiembra no está disponible en la finca seleccionada."
    action={<button className="button secondary" onClick={() => { window.location.hash = 'planting'; setLinkedCheck(null); }}>Ver ciclos de la finca</button>} />;

  return <div className="page-stack planting-screen planting-reference-screen">
    <div className="planting-breadcrumb"><span><Home size={15} />Inicio</span><ChevronRight size={13} /><strong>Siembra y ciclos</strong></div>
    <div className="planting-reference-overview">
    <header className="planting-reference-heading">
      <div><h1>Siembra y ciclos</h1><p>Gestiona los ciclos productivos, materiales vegetales, planes de siembra y el estado de ejecución en cada campo y bloque.</p></div>
      <div className="heading-actions">
        <button className="button secondary" onClick={() => app.navigate('settings', 'calendar')}><CalendarDays size={15} />Ver calendario</button>
        <button className="button secondary" onClick={exportCycles}><Download size={15} />Exportar</button>
        <button className="button" onClick={openNewCycle}><Plus size={16} />Nuevo ciclo</button>
      </div>
    </header>

    <div className="planting-kpi-grid planting-reference-kpis">
      <KpiCard icon={Sprout} tone="green" label="Ciclos activos" value={planting.cycles.filter(cycle => !['CLOSED', 'CANCELED'].includes(cycle.status)).length} note="en desarrollo" />
      <KpiCard icon={PackageCheck} tone="blue" label="Material vegetal" value={planting.materialLots.filter(material => material.status === 'ACCEPTED').length} note="lotes aceptados" />
      <KpiCard icon={ClipboardList} tone="gold" label="Planes" value={planting.plans.length} note="con planificación" />
      <KpiCard icon={CheckCircle2} tone="purple" label="Ejecuciones" value={planting.executions.length} note="en campo" />
      <KpiCard icon={Ruler} tone="teal" label="Área aprobada" value={numberLabel(plannedArea, 3) + ' ha'} note={'de ' + numberLabel(totalArea, 0) + ' ha'} />
    </div>
    </div>

    <div className="planting-reference-workspace">
      <section className="panel planting-cycle-list-panel">
        <div className="planting-reference-panel-heading">
          <div><h3>Ciclos por lote</h3><p>Selecciona un ciclo para ver y gestionar su información.</p></div>
          <select value={cycleFilter} onChange={event => {
            setCycleFilter(event.target.value);
            setActionMenu(false);
            setDetailTab('summary');
          }} aria-label="Filtrar ciclos por lote">
            <option value="all">Todos los lotes</option>
            {blocks.map(block => <option key={block.id} value={block.id}>{block.code}</option>)}
          </select>
        </div>
        <div className="planting-reference-cycle-list">
          {visibleCycles.length ? visibleCycles.map(cycle => {
            const block = blocks.find(item => item.id === cycle.blockId);
            return <button type="button" key={cycle.id} className={'planting-reference-cycle-card ' + (cycle.id === selectedCycle?.id ? 'selected' : '')} onClick={() => { setSelectedCycleId(cycle.id); setDetailTab('summary'); setActionMenu(false); }}>
              <span className="planting-cycle-thumb">{mode === 'demo' ? <img src="/images/farm-aerial.png" alt="" /> : <Sprout size={25} aria-hidden="true" />}</span>
              <span className="planting-cycle-card-copy"><strong>{cycle.code}</strong><span>{cycle.crop} · {cycle.variety || 'Variedad por definir'}</span><small>{block?.code ?? 'Lote sin asignar'} · {dateLabel(cycle.plannedPlantingFrom)}</small></span>
              <Badge tone={statusTone(cycle.status)}>{statusLabels[cycle.status] ?? cycle.status}</Badge>
            </button>;
          }) : <Empty title="Sin ciclos para este lote" description="Crea un nuevo ciclo o cambia el filtro de campo." action={<button className="button small" onClick={openNewCycle}><Plus size={14} />Nuevo ciclo</button>} />}
        </div>
      </section>

      {selectedCycle ? <section className="planting-reference-detail">
        <div className="planting-reference-detail-header">
          <div className="planting-detail-title"><span className="planting-detail-code">{selectedCycle.code}</span><Badge tone={statusTone(selectedCycle.status)}>{statusLabels[selectedCycle.status] ?? selectedCycle.status}</Badge></div>
          <div className="planting-detail-header-actions"><div className="planting-action-menu-wrap"><button className="icon-button" aria-label="Más opciones del ciclo" aria-expanded={actionMenu} disabled={!maxObservationDate && !executionPlan} onClick={() => setActionMenu(value => !value)}><MoreHorizontal size={19} /></button>{actionMenu && <div className="planting-action-menu">
            {cycleOpen && <>
            {!selectedCycle.siteAssessment && <button onClick={() => { setModal('assessment'); setActionMenu(false); }}><ClipboardCheck size={14} />Evaluar lote</button>}
            {selectedCycle.siteAssessment?.status === 'DRAFT' && canManage && <><button onClick={() => { void decideAssessment(true); setActionMenu(false); }} disabled={busy}><Check size={14} />Aprobar evaluación</button><button onClick={() => { void decideAssessment(false); setActionMenu(false); }} disabled={busy}>Rechazar evaluación</button></>}
            <button onClick={() => { setModal('material'); setActionMenu(false); }}><PackageCheck size={14} />Registrar material</button>
            {canCreatePlan && <button onClick={() => { setModal('plan'); setActionMenu(false); }}><ClipboardList size={14} />Nuevo plan</button>}
            {selectedPlans.some(plan => plan.status === 'APPROVED' && !plan.taskId) && canManage && <button onClick={() => { void generateTask(selectedPlans.find(plan => plan.status === 'APPROVED' && !plan.taskId)!); setActionMenu(false); }} disabled={busy}><ListChecks size={14} />Generar tarea</button>}
            {selectedExecutions.length > 0 && <button onClick={() => { setModal('establishment'); setActionMenu(false); }}><RefreshCw size={14} />Seguimiento</button>}
            </>}
            {executionPlan && <button onClick={() => { openExecution(executionPlan); setActionMenu(false); }}><Play size={14} />{cycleOpen ? 'Registrar ejecución' : 'Recuperar comprobante'}</button>}
            {maxObservationDate && <button onClick={() => { setModal('stage'); setActionMenu(false); }}><Activity size={14} />{cycleOpen ? 'Actualizar etapa' : 'Registrar etapa histórica'}</button>}
          </div>}</div></div>
        </div>

        <section className="planting-reference-info-card"><div className="planting-info-card-heading"><h3>Información general</h3></div><div className="planting-reference-info-grid">
          <InfoCell icon={Sprout} label="Cultivo" value={selectedCycle.crop} />
          <InfoCell icon={MapPin} label="Campo" value={selectedField?.name ?? 'Sin campo'} />
          <InfoCell icon={CalendarDays} label="Fecha de inicio" value={dateLabel(selectedCycle.plannedPlantingFrom)} />
          <InfoCell icon={Sprout} label="Variedad" value={selectedCycle.variety || 'Por definir'} />
          <InfoCell icon={ClipboardList} label="Bloque" value={selectedBlock?.code ?? 'Sin bloque'} />
          <InfoCell icon={CalendarDays} label="Fecha de fin" value={dateLabel(selectedCycle.plannedPlantingTo)} />
        </div></section>

        <div className="planting-reference-tabs" role="tablist" aria-label="Detalle del ciclo">
          {tabs.map(tab => <button type="button" role="tab" aria-selected={detailTab === tab.id} key={tab.id} className={detailTab === tab.id ? 'active' : ''} onClick={() => setDetailTab(tab.id)}><tab.icon size={14} />{tab.label}</button>)}
        </div>

        {detailTab === 'summary' && <div className="planting-summary-content">
          <div className="planting-summary-grid">
            <section className="panel planting-summary-map-card">
              <div className="planting-summary-card-heading"><div><h3>Área del ciclo</h3></div><Badge tone="neutral">{selectedBlock?.areaHa ?? '—'} ha</Badge></div>
              <div className="planting-summary-map"><FarmMap farm={data.farms[0]} blocks={selectedBlock ? [selectedBlock] : blocks} fields={selectedField ? [selectedField] : data.fields} rows={data.rows} layer="satellite" demo={mode === 'demo'} selected={selectedBlock?.id} baseLayer="satellite" /></div>
            </section>
            <section className="panel planting-cycle-status-card">
              <div className="planting-summary-card-heading"><div><h3>Estado del ciclo</h3></div></div>
              <div className="planting-stage-timeline">
                {[
                  ['Planeación', progressFlags[0]],
                  ['Material vegetal', progressFlags[1]],
                  ['Siembra', progressFlags[2]],
                  ['Ejecución', progressFlags[3]],
                  ['Cierre', progressFlags[4]],
                ].map(([label, done], index) => <div key={String(label)} className={done ? 'done' : index === progressFlags.findIndex(value => !value) ? 'current' : ''}><span>{done ? <Check size={12} /> : index + 1}</span><small>{label}</small></div>)}
              </div>
              <div className="planting-progress-heading"><strong>Progreso</strong><strong>{progress}%</strong></div>
              <div className="planting-progress-track" role="progressbar" aria-label="Progreso del ciclo" aria-valuenow={progress} aria-valuemin={0} aria-valuemax={100}><i style={{ width: progress + '%' }} /></div>
              <table className="planting-balance-table" aria-label="Avance de siembra del ciclo">
                <thead><tr><th scope="col">Medida</th><th scope="col">Plan aprobado</th><th scope="col">Ejecutado</th><th scope="col">Pendiente</th></tr></thead>
                <tbody>
                  <tr><th scope="row">Área (ha)</th><td>{numberLabel(summary.plannedAreaHa, 6)}</td><td>{numberLabel(summary.executedAreaHa, 6)}</td><td>{numberLabel(summary.remainingAreaHa, 6)}</td></tr>
                  <tr><th scope="row">Plantas</th><td>{numberLabel(summary.targetPlants)}</td><td>{numberLabel(summary.plantsPlanted)}</td><td>{numberLabel(summary.remainingPlants)}</td></tr>
                </tbody>
              </table>
              <p>Rechazadas en las jornadas: {numberLabel(summary.plantsRejected)}</p>
              <h4>Último control de establecimiento{summary.lastCheckOn && ' · ' + dateLabel(summary.lastCheckOn)}</h4>
              {summary.plantsChecked != null && summary.survivingPlants != null
                ? <div className="planting-status-metrics">
                    <Metric label="Plantas revisadas" value={numberLabel(summary.plantsChecked)} />
                    <Metric label="Plantas vivas" value={numberLabel(summary.survivingPlants)} />
                    <Metric label="Supervivencia" value={summary.plantsChecked ? numberLabel(summary.survivingPlants / summary.plantsChecked * 100, 1) + '%' : '—'} />
                  </div>
                : <span>Sin control registrado.</span>}
            </section>
          </div>
          <div className="planting-summary-meta-grid">
            <section className="panel planting-summary-meta-card planting-key-dates-card">
              <div className="planting-meta-card-heading"><h3>Fechas clave</h3></div>
              <div className="planting-key-dates">
                <DateMeta label="Inicio planificado" value={dateLabel(selectedCycle.plannedPlantingFrom)} />
                <DateMeta label="Fin planificado" value={dateLabel(selectedCycle.plannedPlantingTo)} />
                <DateMeta label="Primera jornada" value={dateLabel(summary.firstExecutionOn)} />
                <DateMeta label="Última jornada" value={dateLabel(summary.lastExecutionOn)} />
                <DateMeta label="Cosecha estimada" value={dateLabel(selectedCycle.expectedHarvestOn)} />
              </div>
            </section>
            <section className="panel planting-summary-meta-card planting-responsible-card"><div className="planting-meta-card-heading"><h3>Responsables</h3></div><div className="planting-responsible-copy"><span className="planting-meta-icon"><Users size={17} /></span><div><strong>{members.find(member => member.userId === approvedPlan?.responsibleId)?.name ?? (approvedPlan ? 'Responsable #' + approvedPlan.responsibleId : 'Sin asignar')}</strong><span>{selectedCycle.notes || (approvedPlan ? 'Responsable del plan aprobado.' : 'Asigna un responsable para este ciclo.')}</span></div></div>{!approvedPlan && canCreatePlan && <button className="button secondary small" onClick={() => setModal('plan')}>Asignar</button>}</section>
          </div>
          <div className="planting-next-step"><span className="planting-next-step-dot" /><div><small>SIGUIENTE PASO</small><strong>{nextStep}</strong></div><button className="text-button" onClick={() => setDetailTab(nextStep.includes('material') ? 'material' : nextStep.includes('plan') ? 'plan' : (nextStep.includes('ejecutar') || nextStep.includes('jornadas')) ? 'plan' : 'followup')}>Abrir detalle<ArrowRight size={13} /></button></div>
        </div>}

        {detailTab === 'material' && <CycleMaterials materials={cycleMaterials} canManage={canManage && cycleOpen} onDecide={openMaterialDecision} />}
        {detailTab === 'plan' && <PlantingPreparation key={selectedCycle.id} cycle={selectedCycle} assignees={members}
          demoTask={planting.preparations?.[selectedCycle.id]} onDemoChange={applyDemo} />}
        {detailTab === 'plan' && <CyclePlans plans={selectedPlans} members={members} canManage={canManage && cycleOpen}
          canExecute={canOpenExecution} cycleOpen={cycleOpen} onDecide={openPlanDecision} onGenerateTask={generateTask} onExecute={openExecution} />}
        {detailTab === 'execution' && <CycleExecutions executions={selectedExecutions} plans={selectedPlans} />}
        {detailTab === 'followup' && <div className="planting-followup-grid">
          <PlantingFollowup key={selectedCycle.id} cycle={selectedCycle} rows={cycleRows} resowings={cycleResowings}
            materials={planMaterialOptions} assignees={members} onDemoChange={applyDemo} onSaved={reload} />
          <CycleStageHistory cycle={selectedCycle} />
        </div>}
        {detailTab === 'timeline' && <PlantingTimeline key={selectedCycle.id} cycle={selectedCycle}
          executions={selectedExecutions} resowings={cycleResowings} stageLabels={stageLabels} />}
        {detailTab === 'files' && <section className="panel planting-files-panel">
          <h3>Archivos del ciclo</h3>
          {selectedExecutions.length ? selectedExecutions.map(execution => <div key={execution.id}>
            <p>Ejecución del {dateLabel(execution.executedOn)}</p>
            <PhotoGallery target={{ eventId: execution.eventId }} readOnly />
          </div>) : <p>Sin ejecuciones asociadas a este ciclo.</p>}
        </section>}
      </section> : <section className="panel planting-empty-detail"><Empty title={cycleFilter === 'all' ? 'Crea tu primer ciclo' : 'Crea un ciclo para este lote'} description="Define el cultivo, lote y ventana de siembra para comenzar la trazabilidad." action={<button className="button" onClick={openNewCycle}><Plus size={15} />Nuevo ciclo</button>} /></section>}
    </div>

    {modal === 'cycle' && <Modal title="Nuevo ciclo de cultivo" onClose={() => { if (!busy) setModal(null); }} wide><form className="form-grid planting-form" onSubmit={createCycle}><Notice>{calendarSuggestion ? 'Calendario regional: ' + calendarSuggestion.seasonName + (calendarSuggestion.notes ? ' · ' + calendarSuggestion.notes : '') : 'Selecciona cultivo y variedad para consultar la ventana regional disponible.'}</Notice><label className="full-span">Lote<select name="blockId" defaultValue={cycleFilter === 'all' ? selectedBlock?.id ?? blocks[0]?.id : cycleFilter} required>{blocks.map(block => <option key={block.id} value={block.id}>{block.code} · {block.field.name} · {block.areaHa ?? '—'} ha</option>)}</select></label><label>Código del ciclo<input name="code" required defaultValue={'CICLO-' + new Date().getFullYear() + '-' + String(planting.cycles.length + 1).padStart(2, '0')} /></label><label>Cultivo<select name="cropId" value={cycleCropId} onChange={event => setCycleCropId(event.target.value)} required>{catalog.map(crop => <option key={crop.id} value={crop.id}>{crop.name}</option>)}</select></label><label>Variedad<select name="varietyId" value={cycleVarietyId} onChange={event => setCycleVarietyId(event.target.value)}><option value="">Sin especificar</option>{cycleVarieties.map(variety => <option key={variety.id} value={variety.id}>{variety.name}</option>)}</select></label><label>Inicio de siembra<input name="plannedPlantingFrom" type="date" value={cycleFrom} onChange={event => setCycleFrom(event.target.value)} required /></label><label>Fin de siembra<input name="plannedPlantingTo" type="date" value={cycleTo} onChange={event => setCycleTo(event.target.value)} required /></label><label>Fecha estimada de cosecha<input name="expectedHarvestOn" type="date" min={cycleFrom} /></label><label className="full-span">Notas del ciclo<textarea name="notes" maxLength={4000} placeholder="Propósito de la renovación, observaciones iniciales o contexto del lote." /></label><FormActions busy={busy} onCancel={() => setModal(null)} label="Crear ciclo" /></form></Modal>}

    {modal === 'assessment' && selectedCycle && <Modal title="Evaluación del lote" onClose={() => { if (!busy) setModal(null); }} wide><form className="form-grid planting-form" onSubmit={createAssessment}><Notice>Registra el historial, el suelo, el drenaje y los riesgos antes de aprobar el plan de siembra.</Notice><label>Uso anterior<input name="previousUse" required maxLength={2000} placeholder="Banano renovado, potrero, descanso…" /></label><label>Usos vecinos<input name="neighboringUses" maxLength={2000} placeholder="Cultivos, viviendas, cuerpos de agua…" /></label><label>Pendiente<select name="slope"><option value="PLANA">Plana</option><option value="LEVE">Leve</option><option value="MODERADA">Moderada</option><option value="ALTA">Alta</option></select></label><label>Drenaje<input name="drainage" required maxLength={2000} placeholder="Canales y evacuación de agua" /></label><label>Riesgo de inundación<select name="floodingRisk"><option value="BAJO">Bajo</option><option value="MEDIO">Medio</option><option value="ALTO">Alto</option></select></label><label>Riesgo de viento<select name="windRisk"><option value="BAJO">Bajo</option><option value="MEDIO">Medio</option><option value="ALTO">Alto</option></select></label><label className="full-span">Riesgo de contaminación<textarea name="contaminationRisk" maxLength={2000} placeholder="Fuentes, deriva, residuos o restricciones." /></label><label className="full-span">Riesgo fitosanitario<textarea name="phytosanitaryRisk" maxLength={2000} placeholder="Historial de plagas y enfermedades del lote." /></label><label className="full-span">Restricciones ambientales<textarea name="environmentalRestrictions" maxLength={2000} /></label><label className="full-span">Evidencia y notas<textarea name="evidenceNotes" maxLength={4000} /></label><FormActions busy={busy} onCancel={() => setModal(null)} label="Guardar evaluación" /></form></Modal>}

    {modal === 'material' && selectedCycle && <Modal title="Registrar material vegetal" onClose={() => { if (!busy) setModal(null); }} wide><form className="form-grid planting-form" onSubmit={createMaterial}><Notice>El lote queda recibido hasta que un agrónomo o supervisor acepte o rechace sus cantidades.</Notice><label>Tipo de material<select name="materialType" defaultValue="IN_VITRO" required><option value="IN_VITRO">In vitro</option><option value="CORM">Cormo</option><option value="COLINO">Colino</option><option value="OTHER">Otro</option></select></label><label>Proveedor<input name="supplier" required maxLength={200} /></label><label>Cultivo<input value={selectedCycle.crop} readOnly /></label><label>Variedad<input name="variety" defaultValue={cycleVarietyName ?? ''} readOnly={!!cycleVarietyName} maxLength={150} required /></label><label>Referencia de origen<input name="sourceReference" required maxLength={2000} placeholder="Remisión, lote o factura" /></label><label>Certificación<input name="certificationReference" maxLength={500} /></label><label>Cantidad recibida<input name="quantityReceived" type="number" min="0.001" step="0.001" required /></label><label className="full-span">Inspección sanitaria<textarea name="healthInspection" required maxLength={4000} placeholder="Estado visual, documentación y novedades del recibo." /></label><FormActions busy={busy} onCancel={() => setModal(null)} label="Registrar lote" /></form></Modal>}

    {modal === 'materialDecision' && activeMaterial && <Modal title="Aceptar o rechazar material" onClose={() => { if (!busy) setModal(null); }}><form className="form-stack planting-form" onSubmit={decideMaterial}><Notice>{activeMaterial.crop} · {activeMaterial.variety} · Recibido: {numberLabel(activeMaterial.quantityReceived)}</Notice><label>Decisión<select name="status" defaultValue="ACCEPTED"><option value="ACCEPTED">Aceptar lote</option><option value="REJECTED">Rechazar lote</option></select></label><label>Cantidad aceptada<input name="quantityAccepted" type="number" min="0" max={activeMaterial.quantityReceived} step="0.001" defaultValue={activeMaterial.quantityReceived} /></label><label>Cantidad rechazada<input name="quantityRejected" type="number" min="0" max={activeMaterial.quantityReceived} step="0.001" defaultValue={activeMaterial.quantityRejected ?? 0} /></label><label>Motivo y decisión técnica<textarea name="reason" required maxLength={4000} placeholder="Deja trazabilidad de la aceptación o rechazo." /></label><FormActions busy={busy} onCancel={() => setModal(null)} label="Guardar decisión" /></form></Modal>}

    {modal === 'plan' && selectedCycle && <Modal title="Crear plan de siembra" onClose={() => { if (!busy) setModal(null); }} wide><form className="form-grid planting-form" onSubmit={createPlan}><Notice>{selectedCycle.siteAssessment?.status === 'APPROVED' ? 'La evaluación técnica está aprobada. El plan quedará en borrador hasta su aprobación.' : 'Aprueba primero la evaluación del lote para poder guardar el plan.'}</Notice><label>Material aceptado<select name="materialLotId" required>{planMaterialOptions.map(material => <option key={material.id} value={material.id}>{material.materialType ? materialTypeLabels[material.materialType] : 'Material'} · {material.supplier} · {material.variety} · {numberLabel(material.quantityAvailable, 3)} disponibles</option>)}</select></label><label>Responsable<select name="responsibleId" required>{members.map(member => <option key={member.userId} value={member.userId}>{member.name}</option>)}</select></label><label>Área planificada (ha)<input name="plannedAreaHa" type="number" min="0.001" step="0.001" defaultValue={selectedBlock?.areaHa ?? 1} required /></label><label>Sistema de siembra<input name="plantingSystem" required defaultValue="Rectangular configurable" /></label><label>Distancia entre surcos (m)<input name="rowSpacingM" type="number" min="0.001" step="0.001" defaultValue="3" required /></label><label>Distancia entre plantas (m)<input name="plantSpacingM" type="number" min="0.001" step="0.001" defaultValue="0.8" required /></label><label>Densidad objetivo (plantas/ha)<input name="targetDensityHa" type="number" min="0.001" step="0.001" defaultValue="500" required /></label><label>Plantas objetivo<input name="targetPlants" type="number" min="1" step="1" defaultValue={Math.round((selectedBlock?.areaHa ?? 1) * 500)} required /></label><PlanWindowFields cycle={selectedCycle} /><label className="full-span">Fundamento técnico<textarea name="technicalBasis" required maxLength={4000} defaultValue="Densidad definida por protocolo del cultivo, material aceptado y área disponible del bloque." /></label><FormActions busy={busy} onCancel={() => setModal(null)} label="Crear plan" /></form></Modal>}

    {modal === 'planDecision' && activePlan && <Modal title="Aprobar plan de siembra" onClose={() => { if (!busy) setModal(null); }}><form className="form-stack planting-form" onSubmit={decidePlan}><Notice>Al aprobar se reservan {numberLabel(activePlan.targetPlants)} plantas del lote #{activePlan.materialLotId}. Disponible: {numberLabel(activeMaterialLot?.quantityAvailable, 3)}.</Notice><label>Decisión<select name="status" defaultValue="APPROVED"><option value="APPROVED">Aprobar plan</option><option value="CANCELED">Cancelar plan</option></select></label><label>Motivo y observaciones<textarea name="reason" required maxLength={4000} placeholder="Fundamento de aprobación, ajustes o motivo de cancelación." /></label><FormActions busy={busy} onCancel={() => setModal(null)} label="Guardar decisión" /></form></Modal>}

    {modal === 'execution' && activePlan && activePlanSummary && selectedCycle && <Modal title="Registrar ejecución de siembra" onClose={() => { if (!busy) setModal(null); }} wide>
      <form className="form-grid planting-form" onSubmit={createExecution}>
        {pendingExecution
          ? <div className="full-span" role="alert">El servidor aún no ha confirmado esta jornada. Vuelve a guardar los mismos datos para recuperar el comprobante.</div>
          : <Notice>Plan #{activePlan.id} · Pendiente: {numberLabel(activePlanSummary.remainingAreaHa, 6)} ha y {numberLabel(activePlanSummary.remainingPlants)} plantas.
              {' '}Lote #{activePlan.materialLotId} · Reservado para este plan: {numberLabel(activePlan.quantityReserved, 3)} · Disponible para uso adicional: {numberLabel(activeMaterialLot?.quantityAvailable, 3)}.
              {' '}Las plantas sembradas y las rechazadas consumen material del lote.</Notice>}
        <label>Fecha de ejecución<input name="executedOn" type="date" readOnly={!!pendingExecution} min={activePlan.windowFrom} max={activePlan.windowTo < localDate() ? activePlan.windowTo : localDate()} defaultValue={pendingExecution?.executedOn ?? (activePlan.windowTo < localDate() ? activePlan.windowTo : localDate())} required /></label>
        <label>Área ejecutada (ha)<input name="areaHa" type="number" readOnly={!!pendingExecution} defaultValue={pendingExecution?.areaHa} min="0.000001" max={activePlanSummary.remainingAreaHa} step="0.000001" required /></label>
        <label>Plantas sembradas<input name="plantsPlanted" type="number" readOnly={!!pendingExecution} defaultValue={pendingExecution?.plantsPlanted} min="1" max={activePlanSummary.remainingPlants} step="1" required /></label>
        <label>Plantas rechazadas<input name="plantsRejected" type="number" readOnly={!!pendingExecution} min="0" step="1" defaultValue={pendingExecution?.plantsRejected ?? 0} /></label>
        <label className="full-span">Ubicación, sectores o conteos<textarea name="locationDetails" readOnly={!!pendingExecution} defaultValue={pendingExecution?.locationDetails ?? ''} maxLength={2000} placeholder="Sectores, surcos o referencia de campo." /></label>
        <label className="full-span">Novedades del operador<textarea name="operatorNotes" readOnly={!!pendingExecution} defaultValue={pendingExecution?.operatorNotes ?? ''} maxLength={4000} /></label>
        <FormActions busy={busy} onCancel={() => setModal(null)} label="Guardar ejecución" />
      </form>
    </Modal>}

    {modal === 'establishment' && selectedCycle && <Modal title="Seguimiento de establecimiento" onClose={() => { if (!busy) setModal(null); }} wide><form className="form-grid planting-form" onSubmit={createEstablishment}><Notice>Compara plantas revisadas, supervivencia, muertes y reposición para mantener el estado del ciclo actualizado.</Notice><label>Surco del control<select name="rowId" defaultValue={selectedCycle.rowId ?? ''} disabled={selectedCycle.rowId != null}>
      {selectedCycle.rowId == null && <option value="">Control general del ciclo</option>}
      {cycleRows.map(row => <option key={row.id} value={row.id}>{row.rowCode}</option>)}
    </select></label><label>Fecha de seguimiento<input name="checkedOn" type="date" min={selectedCycle.plantedOn ?? undefined} max={localDate()} defaultValue={localDate()} required /></label><label>Plantas revisadas<input name="plantsChecked" type="number" min="1" step="1" required /></label><label>Plantas sobrevivientes<input name="survivingPlants" type="number" min="0" step="1" required /></label><label>Plantas muertas<input name="deadPlants" type="number" min="0" step="1" required /></label><label>Plantas de reposición<input name="replacedPlants" type="number" min="0" step="1" defaultValue="0" /></label><label>Uniformidad<select name="uniformity"><option value="Uniforme">Uniforme</option><option value="Aceptable">Aceptable</option><option value="Irregular">Irregular</option></select></label><label className="full-span">Causas de pérdida o variabilidad<textarea name="causes" maxLength={2000} /></label><label className="full-span">Notas y acciones de reposición<textarea name="notes" maxLength={4000} /></label><FormActions busy={busy} onCancel={() => setModal(null)} label="Guardar seguimiento" /></form></Modal>}

    {modal === 'stage' && selectedCycle && maxObservationDate && <Modal title={cycleOpen ? 'Actualizar estado fenológico' : 'Registrar etapa histórica'} onClose={() => { if (!busy) setModal(null); }}>
      <form className="form-stack planting-form" onSubmit={observeStage}>
        <Notice>{cycleOpen ? 'El cambio conserva una historia de etapas con fecha y notas del responsable.'
          : 'Solo puedes registrar observaciones anteriores al cierre del ' + dateLabel(selectedCycle.closedOn) + '. El ciclo permanecerá cerrado.'}</Notice>
        <label>Nueva etapa<select name="stage" required defaultValue={cycleOpen ? selectedCycle.currentStage : ''}>
          {!cycleOpen && <option value="" disabled>Selecciona una etapa</option>}
          {Object.entries(stageLabels).filter(([value]) => value !== 'CLOSED' || canManage)
            .map(([value, label]) => <option key={value} value={value}>{label}</option>)}
        </select></label>
        <label>Fecha de observación<input name="observedOn" type="date" max={maxObservationDate} defaultValue={cycleOpen ? maxObservationDate : ''} required /></label>
        <label>Notas de campo<textarea name="notes" maxLength={4000} /></label>
        <FormActions busy={busy} onCancel={() => setModal(null)} label={cycleOpen ? 'Actualizar etapa' : 'Guardar observación'} />
      </form>
    </Modal>}
  </div>;
}

function KpiCard({ icon: Icon, tone, label, value, note }: { icon: LucideIcon; tone: string; label: string; value: ReactNode; note: string }) {
  return <section className="panel planting-kpi-card"><span className={'planting-kpi-icon ' + tone}><Icon size={20} /></span><div><span>{label}</span><strong>{value}</strong><small>{note}</small></div></section>;
}

function InfoCell({ icon: Icon, label, value }: { icon: LucideIcon; label: string; value: ReactNode }) {
  return <div><span className="planting-info-cell-icon"><Icon size={16} /></span><span className="planting-info-cell-copy"><span>{label}</span><strong>{value}</strong></span></div>;
}

function DateMeta({ label, value }: { label: string; value: string }) {
  return <div className="planting-date-meta"><span className="planting-date-meta-icon"><CalendarDays size={14} /></span><div><strong>{value}</strong><small>{label}</small></div></div>;
}

function Metric({ label, value }: { label: string; value: ReactNode }) {
  return <div><span>{label}</span><strong>{value}</strong></div>;
}

function FormActions({ busy, onCancel, label }: { busy: boolean; onCancel: () => void; label: string }) {
  return <div className="form-actions full-span"><button className="button secondary" type="button" onClick={onCancel} disabled={busy}>Cancelar</button><button className="button" type="submit" disabled={busy}>{busy ? 'Guardando…' : label}</button></div>;
}

function PlanWindowFields({ cycle }: { cycle: Cycle }) {
  const [from, setFrom] = useState(cycle.plannedPlantingFrom ?? '');
  const [to, setTo] = useState(cycle.plannedPlantingTo ?? '');
  const isOutsideCycle = !!from && !!to && (from < cycle.plannedPlantingFrom || to > cycle.plannedPlantingTo);
  return <>
    <label>Ventana desde<input name="windowFrom" type="date" value={from} onChange={event => setFrom(event.target.value)} required /></label>
    <label>Ventana hasta<input name="windowTo" type="date" min={from} value={to} onChange={event => setTo(event.target.value)} required /></label>
    {isOutsideCycle && <p className="full-span" role="status">La ventana del plan se sale de la prevista para el ciclo ({dateLabel(cycle.plannedPlantingFrom)} — {dateLabel(cycle.plannedPlantingTo)}). Revisa las fechas antes de guardar.</p>}
  </>;
}

function CycleMaterials({ materials, canManage, onDecide }: { materials: MaterialLot[]; canManage: boolean; onDecide: (material: MaterialLot) => void }) {
  return <section className="panel planting-tab-section">
    <div className="planting-tab-section-heading"><div><h3>Material vegetal</h3><p>Origen, inspección y existencias de cada lote recibido.</p></div><Badge tone="neutral">{materials.length} lotes</Badge></div>
    {materials.length ? <div className="planting-record-list">{materials.map(material =>
      <article className="planting-record-item" key={material.id}>
        <div className="planting-record-item-top"><strong>{materialTypeLabels[material.materialType] ?? material.materialType} · {material.supplier}</strong><Badge tone={statusTone(material.status)}>{statusLabels[material.status] ?? material.status}</Badge></div>
        <p>{material.crop} · {material.variety} · Recibido: {numberLabel(material.quantityReceived, 3)} · Aceptado: {numberLabel(material.quantityAccepted, 3)} · Rechazado en recepción: {numberLabel(material.quantityRejected, 3)}</p>
        {material.status === 'ACCEPTED' && <dl className="planting-lot-balances">
          <div><dt>Reservado</dt><dd>{numberLabel(material.quantityReserved, 3)}</dd></div>
          <div><dt>Consumido</dt><dd>{numberLabel(material.quantityConsumed, 3)}</dd></div>
          <div><dt>Saldo físico</dt><dd>{numberLabel(material.quantityRemaining, 3)}</dd></div>
          <div><dt>Disponible</dt><dd>{numberLabel(material.quantityAvailable, 3)}</dd></div>
        </dl>}
        <small>Origen: {material.sourceReference || 'Sin referencia'} · Certificación: {material.certificationReference || 'Sin referencia'}</small>
        {material.healthInspection && <small>Inspección: {material.healthInspection}</small>}
        {material.decisionReason && <small>Decisión: {material.decisionReason}</small>}
        {canManage && material.status === 'RECEIVED' && <button className="text-button" onClick={() => onDecide(material)}><ClipboardCheck size={13} />Aceptar o rechazar lote<ArrowRight size={13} /></button>}
      </article>)}</div> : <Empty title="Sin material vegetal" description="Registra el lote recibido para habilitar el plan de siembra." />}
  </section>;
}

function CyclePlans({ plans, members, canManage, canExecute, cycleOpen, onDecide, onGenerateTask, onExecute }: {
  plans: PlantingPlan[];
  members: PlantingAssignee[];
  canManage: boolean;
  cycleOpen: boolean;
  canExecute: (plan: PlantingPlan) => boolean;
  onDecide: (plan: PlantingPlan) => void;
  onGenerateTask: (plan: PlantingPlan) => void;
  onExecute: (plan: PlantingPlan) => void;
}) {
  return <section className="panel planting-tab-section"><div className="planting-tab-section-heading"><div><span className="planting-section-eyebrow">CONTROL TÉCNICO</span><h3>Planes de siembra</h3><p>Área, densidad, responsable y aprobación antes de ejecutar.</p></div><Badge tone="neutral">{plans.length} planes</Badge></div>{plans.length ? <div className="planting-record-list">{plans.map(plan => <article className="planting-record-item" key={plan.id}><div className="planting-record-item-top"><strong>Plan #{plan.id} · {numberLabel(plan.plannedAreaHa, 6)} ha</strong><Badge tone={statusTone(plan.status)}>{statusLabels[plan.status] ?? plan.status}</Badge></div><p>{plan.plantingSystem} · {numberLabel(plan.targetDensityHa)} plantas/ha · Objetivo: {numberLabel(plan.targetPlants)} plantas</p><small>{dateLabel(plan.windowFrom)} — {dateLabel(plan.windowTo)} · Responsable: {members.find(member => member.userId === plan.responsibleId)?.name ?? 'Responsable #' + plan.responsibleId}</small>{plan.status === 'APPROVED' && <small>Reservado para el plan: {numberLabel(plan.quantityReserved, 3)} · Consumido: {numberLabel(plan.quantityConsumed, 3)}</small>}<small>Material aceptado: lote #{plan.materialLotId} · Base: {plan.technicalBasis || 'Sin fundamento registrado'}</small><div className="planting-record-actions">{canManage && plan.status === 'DRAFT' && <button className="text-button" onClick={() => onDecide(plan)}><ClipboardCheck size={13} />Aprobar o cancelar</button>}{canManage && plan.status === 'APPROVED' && !plan.taskId && <button className="text-button" onClick={() => void onGenerateTask(plan)}><ListChecks size={13} />Generar tarea</button>}{canExecute(plan) && <button className="text-button" onClick={() => onExecute(plan)}><Play size={13} />{cycleOpen ? 'Registrar ejecución' : 'Recuperar comprobante'}</button>}</div></article>)}</div> : <Empty title="Sin plan de siembra" description="Acepta el material vegetal y crea el plan técnico del ciclo." />}</section>;
}

function CycleExecutions({ executions, plans }: { executions: PlantingExecution[]; plans: PlantingPlan[] }) {
  return <section className="panel planting-tab-section"><div className="planting-tab-section-heading"><div><span className="planting-section-eyebrow">EJECUCIÓN DE CAMPO</span><h3>Ejecuciones registradas</h3><p>Conteos, ubicación y novedades de cada jornada.</p></div><Badge tone="neutral">{executions.length} registros</Badge></div>{executions.length ? <div className="planting-record-list">{executions.map(execution => <article className="planting-record-item" key={execution.id}><div className="planting-record-item-top"><strong>Jornada del {dateLabel(execution.executedOn)}</strong><Badge tone="green">Registrada</Badge></div><small>Plan #{execution.planId} · Lote vegetal #{plans.find(plan => plan.id === execution.planId)?.materialLotId}</small><p>{numberLabel(execution.areaHa, 6)} ha · {numberLabel(execution.plantsPlanted)} plantas sembradas · {numberLabel(execution.plantsRejected)} rechazadas</p><small><MapPin size={12} /> {execution.locationDetails || 'Ubicación no detallada'}</small>{execution.operatorNotes && <small>{execution.operatorNotes}</small>}</article>)}</div> : <Empty title="Sin ejecuciones" description="Genera la tarea del plan aprobado y registra el trabajo realizado en campo." />}</section>;
}

function CycleStageHistory({ cycle }: { cycle: Cycle }) {
  const history = cycle.stageHistory ?? [];
  return <section className="panel planting-tab-section"><div className="planting-tab-section-heading"><div><span className="planting-section-eyebrow">HISTORIA FENOLÓGICA</span><h3>Etapas del ciclo</h3><p>Registro de observaciones y cambios de estado.</p></div><Badge tone="neutral">{history.length} eventos</Badge></div>{history.length ? <div className="planting-record-list">{history.map(item => <article className="planting-record-item" key={item.id}><div className="planting-record-item-top"><strong>{stageLabels[item.stage] ?? item.stage}</strong><Badge tone={item.stage === 'CLOSED' ? 'red' : 'blue'}>{dateLabel(stageDate(item))}</Badge></div>{item.notes && <p>{item.notes}</p>}</article>)}</div> : <Empty title="Sin etapas observadas" description="Actualiza el estado fenológico para construir la historia del ciclo." />}</section>;
}
