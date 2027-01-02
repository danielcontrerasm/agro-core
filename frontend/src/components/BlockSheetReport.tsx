import { Bug, CalendarClock, Droplets, MapPin, Wallet, Wheat } from 'lucide-react';
import { cycleStageLabels, cycleStatusLabels, type BlockSheet } from '../lib/block-sheet';
import { formatCop } from '../lib/costs';
import { number } from '../lib/domain';
import { farmDateText } from '../lib/farm-business-date';
import type { FarmReport, FinanceReport } from '../lib/farm-report';
import { nutrientNames, nutrientStatusLabels, nutrientStatusTones, units } from '../lib/fertilization';
import { unitName } from '../lib/harvest-totals';
import { healthLabels } from '../lib/inspections';
import { moistureLabels, moistureUnits } from '../lib/irrigation';
import { comparison, dateLabel, percentText, perHectare, quantity } from '../lib/report-format';
import { AdminTable, Metrics } from './AdministrationUI';
import { Badge, Panel } from './ui';

const healthTones = { ACTIVE_FINDINGS: 'red', NO_ACTIVE_FINDINGS: 'green', NO_RECENT_INSPECTION: 'neutral' };
// Blocks created without a crop keep the default code of the server.
const cropName = (crop?: string | null) => crop?.trim().toLowerCase() === 'banana' ? 'Banano' : crop;
const optionalDate = (date?: string | null) => date ? dateLabel(date) : 'Sin dato';

/** The current state of a block next to its results in the selected period. Costs are only for administrators. */
export default function BlockSheetReport({ sheet, report, finances, financeError }: {
  sheet: BlockSheet; report: FarmReport; finances?: FinanceReport; financeError?: string;
}) {
  const { block, cycles, irrigationSectors, soilAnalysis } = sheet;
  const { activity, health, production, water } = report;
  const main = production.units[0];
  const inspectedProblems = health.problems.filter(row => row.totals.inspections > 0);
  const statusOf = new Map(soilAnalysis?.interpretations?.map(item => [item.nutrient, item]));
  return <>
    <Panel title={`Bloque ${block.blockCode}`.replace('Bloque Bloque', 'Bloque')} action={<Badge tone={healthTones[sheet.healthStatus]}>{healthLabels[sheet.healthStatus]}</Badge>}>
      <dl className="block-sheet-facts">
        {[['Campo', block.fieldName], ['Cultivo', [cropName(block.crop), block.variety].filter(Boolean).join(' · ') || 'Sin dato'],
          ['Área', block.areaHa == null ? 'Sin dato' : `${number(block.areaHa, 2)} ha`], ['Surcos', number(block.rows)],
          ['Plantas estimadas', block.plantsEstimated == null ? 'Sin dato' : number(block.plantsEstimated)],
        ].map(([name, value]) => <div key={name}><dt>{name}</dt><dd>{value}</dd></div>)}
      </dl>
      <p className="admin-panel-note">El estado sanitario, los ciclos, el suelo y la humedad son los actuales. Los demás datos corresponden al periodo del reporte.</p>
    </Panel>
    <Metrics items={[
      { label: 'Producción', value: main ? quantity(main.current.harvested, main.unit) : 'Sin cosechas', note: comparison(main?.current.harvested ?? null, main?.previous.harvested ?? null), icon: Wheat, tone: 'gold' },
      { label: 'Rendimiento', value: perHectare(main?.current.yieldPerHa ?? null, main?.unit ?? null), note: 'Sobre el área del bloque', icon: MapPin },
      { label: 'Agua aplicada', value: `${number(water.appliedVolumeM3, 1)} m³`, note: comparison(water.appliedVolumeM3, water.previousAppliedVolumeM3), icon: Droplets, tone: 'blue' },
      { label: 'Incidencia', value: percentText(health.current.incidencePercent), note: `${number(health.current.affectedPlants)} de ${number(health.current.inspectedPlants)} plantas evaluadas`, icon: Bug, tone: 'gold' },
      { label: 'Visitas vencidas', value: number(health.overdueVisits.length), note: 'Pendientes a la fecha de hoy', icon: CalendarClock, tone: health.overdueVisits.length ? 'red' : 'green' },
      ...(finances ? [{ label: 'Margen', value: formatCop(finances.totals.margin), note: `${formatCop(finances.totals.income)} de ingresos · ${formatCop(finances.totals.expenses)} de gastos`, icon: Wallet }] : []),
    ]} />
    {financeError && <p className="form-error" role="alert">No se pudieron cargar los costos. {financeError}</p>}
    <div className="admin-lower-grid">
      <Panel title="Producción del periodo">
        {production.units.length ? <AdminTable headers={['Unidad', 'Cosechado', 'Periodo anterior', 'Cumplimiento', 'Rechazo']} rows={production.units.map(row => ({ key: unitName(row.unit), cells: [
          unitName(row.unit), quantity(row.current.harvested, row.unit), quantity(row.previous.harvested, row.unit),
          percentText(row.current.achievementPercent), percentText(row.current.rejectedPercent),
        ] }))} /> : <p className="admin-empty-copy">No hay cosechas en este periodo ni en el anterior.</p>}
      </Panel>
      <Panel title="Labores registradas">
        <AdminTable headers={['Labor', 'Este periodo', 'Periodo anterior']} rows={([['harvests', 'Registros de cosecha'], ['inspections', 'Inspecciones y observaciones'],
          ['irrigations', 'Registros de riego'], ['fertilizerApplications', 'Aplicaciones de fertilizante']] as const)
          .map(([key, name]) => ({ key, cells: [name, number(activity[key]), number(report.previousActivity[key])] }))} />
      </Panel>
    </div>
    <Panel title="Ciclos de cultivo">
      {cycles.length ? <AdminTable headers={['Ciclo', 'Estado', 'Siembra', 'Cosecha esperada', 'Cierre']} rows={cycles.map(cycle => ({ key: cycle.id, cells: [
        <>{cycle.code}<small>{[cropName(cycle.crop), cycle.variety, cycle.rowCode && `Surco ${cycle.rowCode}`].filter(Boolean).join(' · ')}</small></>,
        <>{cycleStatusLabels[cycle.status] ?? cycle.status}<small>{cycleStageLabels[cycle.currentStage] ?? cycle.currentStage}</small></>,
        cycle.plantedOn ? dateLabel(cycle.plantedOn) : cycle.plannedPlantingFrom ? <>{dateLabel(cycle.plannedPlantingFrom)}<small>Planeada</small></> : 'Sin dato',
        optionalDate(cycle.expectedHarvestOn), cycle.closedOn ? dateLabel(cycle.closedOn) : '—',
      ] }))} /> : <p className="admin-empty-copy">Este bloque no tiene ciclos registrados.</p>}
    </Panel>
    <Panel title="Último análisis de suelo">
      {soilAnalysis ? <>
        <p className="admin-panel-note">Muestra del {dateLabel(soilAnalysis.sampledOn)} · {soilAnalysis.laboratory} · {soilAnalysis.reference}{soilAnalysis.depthCm == null ? '' : ` · ${number(soilAnalysis.depthCm, 1)} cm de profundidad`}</p>
        <AdminTable headers={['Nutriente', 'Resultado', 'Método', 'Interpretación']} rows={soilAnalysis.results.map(result => {
          const status = statusOf.get(result.nutrient)?.status ?? 'UNKNOWN';
          return { key: result.nutrient, cells: [nutrientNames[result.nutrient] ?? result.nutrient, `${number(result.value, 3)} ${units[result.unit] ?? result.unit}`, result.method,
            <Badge tone={nutrientStatusTones[status]}>{statusOf.get(result.nutrient)?.label ?? nutrientStatusLabels[status]}</Badge>] };
        })} />
      </> : <p className="admin-empty-copy">Este bloque no tiene análisis de suelo.</p>}
    </Panel>
    <div className="admin-lower-grid">
      <Panel title="Sanidad del periodo">
        {inspectedProblems.length ? <AdminTable headers={['Problema', 'Inspecciones', 'Incidencia', 'Severidad']} rows={inspectedProblems.map(row => ({ key: row.problemCode, cells: [
          row.problemName, number(row.totals.inspections), percentText(row.totals.incidencePercent), percentText(row.totals.averageSeverityPercent),
        ] }))} /> : <p className="admin-empty-copy">No hay inspecciones en este periodo.</p>}
        {health.overdueVisits.length > 0 && <ul className="block-sheet-visits">{health.overdueVisits.map(visit =>
          <li key={visit.inspectionId}>{visit.problemName}: visita vencida desde el {dateLabel(visit.dueDate)}</li>)}</ul>}
      </Panel>
      <Panel title="Humedad por sector">
        {irrigationSectors.length ? <AdminTable headers={['Sector', 'Última lectura', 'Estado']} rows={irrigationSectors.map(sector => ({ key: sector.id, cells: [
          sector.name, sector.latest ? <>{number(sector.latest.value, 2)} {moistureUnits[sector.latest.unit] ?? sector.latest.unit}<small>{farmDateText(sector.latest.recordedAt, { dateStyle: 'medium', timeStyle: 'short' })}</small></> : 'Sin dato',
          moistureLabels[sector.condition] ?? sector.condition,
        ] }))} /> : <p className="admin-empty-copy">Este bloque no tiene sectores de riego.</p>}
      </Panel>
    </div>
  </>;
}
