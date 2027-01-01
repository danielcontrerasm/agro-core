import { useEffect, useState } from 'react';
import type { MultiPolygon } from 'geojson';
import { request } from '../lib/api';
import { number } from '../lib/domain';
import { coverageUnit, pendingFertilizerQuantity, quantityUnit } from '../lib/fertilization';
import type { FertilizationApplication, FertilizationPlan } from '../lib/fertilization';
import type { Block, Field } from '../lib/types';
import FarmMap from './FarmMap';
import type { BlockPresentation, MapArea } from './FarmMap';
import { Badge, Panel } from './ui';
import './fertilization-plan-coverage.css';

interface CoverageMapProps {
  applications: FertilizationApplication[];
  blocks: Block[];
  fields: Field[];
  demo: boolean;
}

const coverageStyles = {
  covered: { label: 'Cubierto', color: '#218753', tone: 'green' },
  partial: { label: 'Parcial', color: '#db9b28', tone: 'gold' },
  pending: { label: 'Pendiente', color: '#c95748', tone: 'red' },
  outside: { label: 'Sin plan', color: '#8c9b93', tone: 'neutral' },
  canceled: { label: 'Anulado', color: '#8c9b93', tone: 'neutral' },
};
type CoverageStatus = keyof typeof coverageStyles;

interface SpatialCoverage {
  coveredGeometry: MultiPolygon | null;
  pendingGeometry: MultiPolygon | null;
  coveredHectares: number | null;
  pendingHectares: number | null;
  blockHectares: number | null;
  unmappedApplicationCount: number;
  usesPreviousOutline?: boolean;
}

const coveredZone = { color: coverageStyles.covered.color, label: 'Zona cubierta' };
const pendingZone = { color: coverageStyles.pending.color, label: 'Zona pendiente' };
const uncoveredZone = { color: coverageStyles.outside.color, label: 'Zona sin cubrir' };
const unverifiedZone = { color: coverageStyles.outside.color, label: 'Zona por verificar' };

const realAmount = (value: number) => Number(value.toFixed(6));
const balance = (planned: number, recorded: number) => Math.max(0, realAmount(planned - recorded));
const amount = (value: number, unit: string) => number(value, 6) + ' ' + unit;

function geographicArea(hectares: number | null) {
  if (hectares == null) return 'Sin dato';
  if (hectares > 0 && hectares < 0.01) return '< 0,01 ha';
  return `${number(hectares, 2)} ha`;
}

function summarize(plan: FertilizationPlan, applications: FertilizationApplication[]) {
  const planApplications = applications.filter(application => application.planId === plan.id);
  const tasks = plan.recurrence && plan.recurrence !== 'NONE' ? plan.tasks ?? [] : [];
  const quantityPerOccurrence = realAmount(plan.totalQuantity / (tasks.length || 1));
  const occurrences = tasks.map(task => {
    const records = planApplications.filter(application => application.taskId === task.taskId);
    const covered = realAmount(records.reduce((sum, application) => sum + application.coverage, 0));
    const applied = task.appliedQuantity ?? realAmount(records.reduce((sum, application) => sum + application.quantity, 0));
    const canceledQuantity = task.canceledQuantity ?? 0;
    const quantity = task.plannedQuantity ?? quantityPerOccurrence;
    const uncovered = balance(plan.coverage, covered);
    return {
      ...task,
      coverage: plan.coverage,
      covered,
      uncovered,
      coveragePending: canceledQuantity > 0 ? 0 : uncovered,
      quantity,
      applied,
      canceledQuantity,
      quantityPending: task.pendingQuantity ?? balance(quantity, applied + canceledQuantity),
    };
  });
  const coverage = realAmount(plan.coverage * (occurrences.length || 1));
  const covered = realAmount(planApplications.reduce((sum, application) => sum + application.coverage, 0));
  const coveragePending = occurrences.length
    ? realAmount(occurrences.reduce((sum, occurrence) => sum + occurrence.coveragePending, 0))
    : balance(coverage, covered);
  const uncovered = occurrences.length
    ? realAmount(occurrences.reduce((sum, occurrence) => sum + occurrence.uncovered, 0))
    : balance(coverage, covered);
  return {
    occurrences,
    total: {
      coverage,
      covered,
      uncovered,
      coveragePending,
      quantity: plan.totalQuantity,
      applied: plan.appliedQuantity,
      canceledQuantity: plan.canceledQuantity ?? 0,
      quantityPending: pendingFertilizerQuantity(plan),
    },
  };
}

function coverageStatus(covered: number, pending: number): CoverageStatus {
  if (covered === 0) return 'pending';
  return pending > 0 ? 'partial' : 'covered';
}

function CoverageLegend({ outside, canceled = false }: { outside: string; canceled?: boolean }) {
  return <ul className="fertilization-coverage-legend" aria-label="Leyenda de cobertura">
    {(['covered', 'partial', 'pending'] as const).map(status => <li key={status}>
      <i style={{ backgroundColor: coverageStyles[status].color }} aria-hidden="true" />{coverageStyles[status].label}
    </li>)}
    <li><i style={{ backgroundColor: coverageStyles.outside.color }} aria-hidden="true" />{outside}</li>
    {canceled && <li><i style={{ backgroundColor: coverageStyles.canceled.color }} aria-hidden="true" />Anulado</li>}
  </ul>;
}

export default function FertilizationPlanCoverage({ plan, applications, blocks, fields, demo }: CoverageMapProps & {
  plan: FertilizationPlan;
}) {
  const [taskId, setTaskId] = useState('');
  const [retry, setRetry] = useState(0);
  const [spatialResult, setSpatialResult] = useState<{ key: string; data?: SpatialCoverage }>();
  const { total, occurrences } = summarize(plan, applications);
  const occurrence = occurrences.find(item => String(item.taskId) === taskId);
  const summary = occurrence ?? total;
  const query = occurrence ? `?taskId=${occurrence.taskId}` : '';
  const path = `/fertilization/plans/${plan.id}/coverage${query}`;
  const applicationIds = applications.filter(application => application.planId === plan.id).map(item => item.id).join(',');
  const resultKey = `${path}:${applicationIds}:${retry}`;

  useEffect(() => {
    if (demo) return;
    let active = true;
    request<SpatialCoverage>(path).then(data => {
      if (active) setSpatialResult({ key: resultKey, data });
    }).catch(() => {
      if (active) setSpatialResult({ key: resultKey });
    });
    return () => { active = false; };
  }, [demo, path, resultKey]);

  const currentResult = spatialResult?.key === resultKey ? spatialResult : undefined;
  const spatial = currentResult?.data;
  const hasUnmapped = (spatial?.unmappedApplicationCount ?? 0) > 0;
  const canceledRemainder = summary.canceledQuantity > 0 && summary.quantityPending === 0;
  const remainderZone = hasUnmapped ? unverifiedZone : canceledRemainder ? uncoveredZone : pendingZone;
  const areas: MapArea[] = [];
  if (spatial?.pendingGeometry) areas.push({ geometry: spatial.pendingGeometry, ...remainderZone });
  if (spatial?.coveredGeometry) areas.push({ geometry: spatial.coveredGeometry, ...coveredZone });
  let status: CoverageStatus | undefined;
  if (plan.status === 'CANCELED' || (canceledRemainder && summary.applied === 0)) status = 'canceled';
  else if (demo) status = coverageStatus(summary.covered, summary.coveragePending);
  else if (spatial?.coveredHectares != null && spatial.pendingHectares != null && (!hasUnmapped || spatial.pendingHectares === 0)) {
    status = coverageStatus(spatial.coveredHectares, spatial.pendingHectares);
  }
  const statusLabel = status ? coverageStyles[status].label : hasUnmapped ? 'Por verificar' : undefined;
  const areaUnit = coverageUnit(plan.doseUnit);
  const productUnit = quantityUnit(plan.doseUnit);
  const block = blocks.find(item => item.id === plan.blockId);
  const mapBlocks = demo ? blocks : block ? [block] : [];
  const presentation = new Map<number, BlockPresentation>(mapBlocks.map(item => {
    const isTarget = item.id === plan.blockId;
    return [item.id, {
      label: item.code,
      color: coverageStyles[isTarget && demo && status ? status : 'outside'].color,
      detail: isTarget
        ? demo ? `${statusLabel} · ${amount(summary.covered, areaUnit)} declarados` : 'Perímetro del bloque'
        : 'Fuera de este plan',
    }];
  }));

  return <Panel title="Mapa de ejecución del plan" className="fertilization-plan-coverage">
    <div className="fertilization-coverage-toolbar">
      <div>
        <strong>{block ? `${block.field.name} · ${block.code}` : `Bloque #${plan.blockId}`}</strong>
        {statusLabel && <Badge tone={status ? coverageStyles[status].tone : 'neutral'}>{statusLabel}</Badge>}
      </div>
      {occurrences.length > 0 && <label>Ocurrencia de cobertura
        <select value={occurrence ? taskId : ''} onChange={event => setTaskId(event.target.value)}>
          <option value="">Todas las ocurrencias</option>
          {occurrences.map(occurrence => <option key={occurrence.taskId} value={occurrence.taskId}>
            {occurrence.occurrenceOn} · Tarea #{occurrence.taskId}
          </option>)}
        </select>
      </label>}
    </div>
    <dl className="fertilization-coverage-values" aria-label="Cobertura y producto del plan">
      <div><dt>Meta de cobertura</dt><dd>{amount(summary.coverage, areaUnit)}</dd></div>
      {demo && <div><dt>Cobertura declarada</dt><dd>{amount(summary.covered, areaUnit)}</dd></div>}
      <div><dt>Producto programado</dt><dd>{amount(summary.quantity, productUnit)}</dd></div>
      <div><dt>Producto aplicado</dt><dd>{amount(summary.applied, productUnit)}</dd></div>
      <div><dt>Producto pendiente</dt><dd>{amount(summary.quantityPending, productUnit)}</dd></div>
      {summary.canceledQuantity > 0 && <div><dt>Producto cancelado</dt><dd>{amount(summary.canceledQuantity, productUnit)}</dd></div>}
    </dl>
    {spatial?.blockHectares != null && <dl className="fertilization-coverage-values spatial-coverage-values" aria-label="Superficie georreferenciada del plan">
      <div><dt>Área del bloque</dt><dd>{geographicArea(spatial.blockHectares)}</dd></div>
      <div><dt>Área cubierta (única)</dt><dd>{geographicArea(spatial.coveredHectares)}</dd></div>
      <div><dt>{hasUnmapped ? 'Área por verificar' : canceledRemainder ? 'Área sin cubrir del bloque' : 'Área pendiente del bloque'}</dt><dd>{geographicArea(spatial.pendingHectares)}</dd></div>
    </dl>}
    {!demo && !currentResult && <p role="status" className="fertilization-coverage-caption">Cargando zonas del plan…</p>}
    {!demo && currentResult && !spatial && <p role="alert" className="fertilization-coverage-caption">
      No se pudieron consultar las zonas del plan. <button className="text-button" type="button" onClick={() => setRetry(value => value + 1)}>Reintentar</button>
    </p>}
    <FarmMap blocks={mapBlocks} fields={demo ? fields : undefined} demo={demo} selected={demo ? undefined : block?.id}
      blockPresentation={presentation} areas={areas} fitWholeGeometry />
    {demo ? <CoverageLegend outside="Fuera de este plan" canceled={status === 'canceled'} />
      : spatial?.blockHectares != null && <ul className="fertilization-coverage-legend" aria-label="Leyenda de cobertura">
        {[coveredZone, remainderZone].map(({ color, label }) => <li key={label}><i style={{ backgroundColor: color }} aria-hidden="true" />{label}</li>)}
      </ul>}
    {demo && <p className="fertilization-coverage-caption">Mapa ilustrativo de la cobertura declarada por bloque.</p>}
    {spatial?.blockHectares != null && <p className="fertilization-coverage-caption">El mapa compara las zonas registradas con el perímetro del bloque. Las superposiciones se cuentan una sola vez.</p>}
    {spatial?.usesPreviousOutline && <p className="fertilization-coverage-caption">El contorno del bloque cambió después de la última aplicación. Las zonas y las áreas usan el contorno que tenía entonces.</p>}
    {spatial && spatial.blockHectares == null && <p className="fertilization-coverage-caption">Agrega el perímetro del bloque para calcular la superficie.</p>}
    {hasUnmapped && <p className="fertilization-coverage-caption">Aplicaciones sin zona dibujada: {spatial?.unmappedApplicationCount}. Su ubicación queda por verificar.</p>}
  </Panel>;
}

export function FertilizationFarmCoverage({ plans, applications, blocks, fields, demo, onPlan }: CoverageMapProps & {
  plans: FertilizationPlan[];
  onPlan?: (plan: FertilizationPlan) => void;
}) {
  const [selectedId, setSelectedId] = useState(0);
  const byBlock = new Map<number, { plan: FertilizationPlan; total: ReturnType<typeof summarize>['total'] }[]>();
  for (const plan of plans) {
    if (plan.status === 'CANCELED' || (plan.canceledQuantity && !plan.appliedQuantity && !pendingFertilizerQuantity(plan))) continue;
    const entries = byBlock.get(plan.blockId) ?? [];
    entries.push({ plan, total: summarize(plan, applications).total });
    byBlock.set(plan.blockId, entries);
  }
  const coverageByField = new Map<number, Record<'covered' | 'partial' | 'pending' | 'outside', number>>();
  const presentation = new Map<number, BlockPresentation>();
  for (const block of blocks) {
    const entries = byBlock.get(block.id) ?? [];
    const status = !entries.length ? 'outside'
      : entries.every(({ total }) => total.covered === 0) ? 'pending'
      : entries.every(({ total }) => coverageStatus(total.covered, total.uncovered) === 'covered') ? 'covered'
      : 'partial';
    const counts = coverageByField.get(block.field.id) ?? { covered: 0, partial: 0, pending: 0, outside: 0 };
    counts[status]++;
    coverageByField.set(block.field.id, counts);
    presentation.set(block.id, {
      label: block.code,
      color: coverageStyles[status].color,
      detail: status === 'outside' ? 'Sin plan' : `${coverageStyles[status].label} · ${entries.length} ${entries.length === 1 ? 'plan' : 'planes'}`,
    });
  }
  const selected = blocks.find(block => block.id === selectedId);
  const entries = byBlock.get(selectedId) ?? [];

  return <Panel title="Mapa de ejecución de la finca" className="fertilization-plan-coverage">
    <div className="fertilization-coverage-toolbar">
      <label>Bloque en el mapa
        <select value={selected?.id ?? ''} onChange={event => setSelectedId(Number(event.target.value))}>
          <option value="">Seleccionar bloque</option>
          {blocks.map(block => <option key={block.id} value={block.id}>{block.field.name} · {block.code}</option>)}
        </select>
      </label>
    </div>
    <FarmMap blocks={blocks} fields={fields} demo={demo} selected={selected?.id} onSelect={setSelectedId} blockPresentation={presentation} fitWholeGeometry />
    <CoverageLegend outside="Sin plan" />
    <p className="fertilization-coverage-caption">
      El color resume el avance declarado de los planes vigentes del bloque. Abre el plan para consultar sus zonas georreferenciadas.
    </p>
    {fields.length > 0 && <ul className="fertilization-coverage-plans" aria-label="Cobertura por campo">
      {fields.map(field => {
        const counts = coverageByField.get(field.id);
        return <li key={field.id}>
          <strong>{field.name}</strong>
          {counts ? <div className="fertilization-field-statuses">
            <Badge tone="green">{counts.covered} cubiertos</Badge>
            <Badge tone="gold">{counts.partial} parciales</Badge>
            <Badge tone="red">{counts.pending} pendientes</Badge>
            <Badge tone="neutral">{counts.outside} sin plan</Badge>
          </div> : <span>Sin bloques registrados</span>}
        </li>;
      })}
    </ul>}
    {selected && (entries.length ? <ul className="fertilization-coverage-plans" aria-label={`Planes de ${selected.code}`}>
      {entries.map(({ plan, total }) => {
        const unit = coverageUnit(plan.doseUnit);
        const style = coverageStyles[coverageStatus(total.covered, total.uncovered)];
        return <li key={plan.id}>
          <strong>{plan.product}</strong><Badge tone={style.tone}>{style.label}</Badge>
          <span>{amount(total.covered, unit)} registrados · {amount(total.coveragePending, unit)} pendientes</span>
          {onPlan && <button type="button" className="text-button" onClick={() => onPlan(plan)}>Ver plan #{plan.id}</button>}
        </li>;
      })}
    </ul> : <p className="fertilization-coverage-caption">{selected.code} · Sin planes vigentes.</p>)}
  </Panel>;
}
