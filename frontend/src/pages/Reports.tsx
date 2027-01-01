import { useEffect, useState } from 'react';
import { BarChart3, Bug, CalendarClock, ClipboardList, Box, Droplets, FlaskConical, LayoutGrid, MapPin, MapPinned, Percent, Printer, Receipt, Scale, Wallet, Wheat } from 'lucide-react';
import { useApp } from '../context';
import { AdminTable, AdminTabs, ChartBars, colors, ExportButton, Metrics } from '../components/AdministrationUI';
import { Badge, Empty, LinkButton, Loading, Notice, Panel } from '../components/ui';
import BlockSheetReport from '../components/BlockSheetReport';
import { InventoryReportPanels, NutritionReportPanels } from '../components/InputReports';
import WaterUsagePanel from '../components/WaterUsagePanel';
import { api } from '../lib/api';
import { demoBlockSheet } from '../lib/block-sheet';
import { financeCategoryLabels, formatCop } from '../lib/costs';
import { readDemo } from '../lib/demo';
import { number } from '../lib/domain';
import { farmDateText } from '../lib/farm-business-date';
import { readFertilizationDemo } from '../lib/fertilization';
import { unitName } from '../lib/harvest-totals';
import { addDays, change, demoFarmReport, demoFinanceReport, periodError, reportToday, type FarmReport, type FinanceReport, type HealthTotals, type ReportFilters } from '../lib/farm-report';
import { demoNutritionReport } from '../lib/input-reports';
import { demoInspections, inspectionDemoKey, loadSanitaryProblemsDemo } from '../lib/inspections';
import { readIrrigationDemo } from '../lib/irrigation';
import { readPlantingDemo } from '../lib/planting';
import { qualityGrades, readProductionDemo } from '../lib/production';
import { comparison, dateLabel, percentText, perHectare, quantity } from '../lib/report-format';
import type { FarmData } from '../lib/types';
import { OperationsHistory } from './Operations';

export type ReportTab = 'Resumen' | 'Ficha de bloque' | 'Producción' | 'Agua' | 'Sanidad' | 'Nutrición' | 'Inventario' | 'Costos' | 'Historial';
const tabs: { label: ReportTab; icon: typeof LayoutGrid }[] = [
  { label: 'Resumen', icon: LayoutGrid }, { label: 'Ficha de bloque', icon: MapPinned }, { label: 'Producción', icon: Wheat }, { label: 'Agua', icon: Droplets },
  { label: 'Sanidad', icon: Bug }, { label: 'Nutrición', icon: FlaskConical }, { label: 'Inventario', icon: Box },
  { label: 'Costos', icon: Wallet }, { label: 'Historial', icon: ClipboardList },
];
const presets = [{ days: 30, label: 'Últimos 30 días' }, { days: 90, label: 'Últimos 90 días' }, { days: 180, label: 'Últimos 180 días' }, { days: 365, label: 'Último año' }];
const estimateColors = [{ name: 'Estimado', color: colors[1] }, { name: 'Cosechado', color: colors[0] }];
const balanceColors = [{ name: 'Gastos', color: colors[1] }, { name: 'Ingresos', color: colors[0] }];

const lastDays = (days: number) => { const until = reportToday(); return { from: addDays(until, 1 - days), until }; };
const gradeLabel = (grade: string | null) => qualityGrades.find(item => item.value === grade)?.label ?? 'Sin clasificar';
const monthLabel = (month: string) => `${new Date(`${month}-15T12:00:00`).toLocaleDateString('es-CO', { month: 'short' })} ${month.slice(2, 4)}`;

/** Keeps only the answer to the latest request. A null key means that there is nothing to request. */
function useReport<T>(key: string | null, farmData: FarmData, load: () => T | Promise<T>) {
  const [attempt, setAttempt] = useState(0);
  const requestKey = key == null ? null : `${key}#${attempt}`;
  const [answer, setAnswer] = useState<{ key: string; data?: T; error?: string }>();
  useEffect(() => {
    if (requestKey == null) return;
    let active = true;
    Promise.resolve().then(load).then(
      data => { if (active) setAnswer({ key: requestKey, data }); },
      failure => { if (active) setAnswer({ key: requestKey, error: failure instanceof Error ? failure.message : 'No se pudo cargar el reporte.' }); });
    return () => { active = false; };
    // farmData changes when the farm is reloaded or an activity is registered, and the totals have to follow it.
  }, [requestKey, farmData]);
  const current = answer?.key === requestKey ? answer : undefined;
  return { data: current?.data, error: current?.error, retry: () => setAttempt(value => value + 1) };
}

export default function Reports({ initialTab = 'Resumen' }: { initialTab?: ReportTab }) {
  const { mode, farmId, data, role } = useApp();
  const [tab, setTab] = useState<ReportTab>(initialTab);
  const [filters, setFilters] = useState<ReportFilters>(() => ({ ...lastDays(30), fieldId: 0, blockId: 0 }));
  const admin = role === 'ADMIN';
  const visibleTab = tab === 'Costos' && !admin ? 'Resumen' : tab;
  const invalidPeriod = periodError(filters.from, filters.until);
  const preset = presets.find(({ days }) => { const range = lastDays(days); return range.from === filters.from && range.until === filters.until; });
  const scopeKey = `${mode}-${farmId}-${JSON.stringify(filters)}`;
  const sheetTab = visibleTab === 'Ficha de bloque';
  const needsSheet = sheetTab && filters.blockId > 0;
  const needsFarmReport = ['Resumen', 'Producción', 'Sanidad'].includes(visibleTab) || needsSheet;
  const needsFinances = admin && (['Resumen', 'Costos'].includes(visibleTab) || needsSheet);

  const farm = useReport(invalidPeriod || !needsFarmReport ? null : scopeKey, data, () => mode === 'demo'
    ? demoFarmReport({ data, harvests: readProductionDemo(), inspections: readDemo(inspectionDemoKey, demoInspections()),
      problems: loadSanitaryProblemsDemo(), irrigation: readIrrigationDemo() }, filters)
    : api.farmReport(farmId, filters));
  const finances = useReport(invalidPeriod || !needsFinances ? null : scopeKey, data, () => mode === 'demo'
    ? demoFinanceReport(farmId, data.blocks, filters) : api.financeReport(farmId, filters));

  const sheet = useReport(invalidPeriod || !needsSheet ? null : `${mode}-${farmId}-${filters.blockId}`, data, () => mode === 'demo'
    ? demoBlockSheet({ data, planting: readPlantingDemo(), inspections: readDemo(inspectionDemoKey, demoInspections()),
      irrigation: readIrrigationDemo(), fertilization: readFertilizationDemo() }, filters.blockId)
    : api.blockSheet(farmId, filters.blockId));

  const nutrition = useReport(invalidPeriod || visibleTab !== 'Nutrición' ? null : scopeKey, data, () => mode === 'demo'
    ? demoNutritionReport(farmId, data.blocks, readFertilizationDemo(), filters) : api.nutritionReport(farmId, filters));
  const farmWide = visibleTab === 'Inventario';
  const needsInventory = farmWide && mode === 'live';
  const inventory = useReport(invalidPeriod || !needsInventory ? null : `${farmId}-${filters.from}-${filters.until}`, data,
    () => api.inventoryReport(farmId, filters));

  const update = (values: Partial<ReportFilters>) => setFilters(current => ({ ...current, ...values }));
  const fileName = (name: string) => `agrovision-${mode === 'demo' ? 'demo-' : ''}${name}-${filters.from}-${filters.until}.csv`;
  const failure = (needsSheet && sheet.error) || (needsFarmReport && farm.error) || (needsFinances && visibleTab === 'Costos' && finances.error) || nutrition.error || inventory.error;
  const pending = (needsSheet && !sheet.data) || (visibleTab === 'Nutrición' && !nutrition.data) || (needsInventory && !inventory.data) || (needsFarmReport && !farm.data) || (needsFinances && !finances.data && !finances.error);

  const [waterReady, setWaterReady] = useState(false);
  const printable = !invalidPeriod && (visibleTab === 'Agua' ? waterReady : !failure && !pending && (!sheetTab || needsSheet) && (!farmWide || needsInventory));
  const blockCode = farmWide ? undefined : data.blocks.find(block => block.id === filters.blockId)?.code;
  const fieldName = farmWide ? undefined : data.fields.find(field => field.id === filters.fieldId)?.name;
  function print() {
    // The browser proposes the document title as the name of the PDF.
    const title = document.title;
    window.addEventListener('afterprint', () => { document.title = title; }, { once: true });
    document.title = fileName([visibleTab, blockCode].filter(Boolean).join('-').replaceAll(' ', '-')).replace('.csv', '');
    window.print();
  }

  return <div className="farm-administration reports-page">
    <div className="page-heading"><div><h1>Reportes y analítica</h1><p>Compara producción, agua, sanidad, insumos y costos con el periodo anterior y exporta el detalle.</p></div>
      {visibleTab !== 'Historial' && <button className="button secondary" disabled={!printable} onClick={print}><Printer size={16} />Imprimir o guardar PDF</button>}</div>
    {visibleTab !== 'Historial' && <header className="report-print-heading">
      <h1>{data.farms[0]?.name} · {visibleTab}</h1>
      <p>{filters.from && dateLabel(filters.from)} a {filters.until && dateLabel(filters.until)} · {blockCode ? `Bloque: ${blockCode}` : fieldName ? `Campo: ${fieldName}` : 'Toda la finca'}</p>
      <p>Generado el {farmDateText(new Date().toISOString(), { dateStyle: 'long', timeStyle: 'short' })}, hora de Colombia{mode === 'demo' ? ' · Datos de demostración' : ''}</p>
    </header>}
    <AdminTabs tabs={tabs.filter(item => admin || item.label !== 'Costos')} value={visibleTab} onSelect={value => setTab(value as ReportTab)} />
    {visibleTab !== 'Historial' && <div className="record-filters" role="group" aria-label="Filtros del reporte">
      <label>Periodo<select value={preset?.days ?? ''} onChange={event => update(lastDays(Number(event.target.value)))}>
        {!preset && <option value="" disabled>Personalizado</option>}
        {presets.map(item => <option key={item.days} value={item.days}>{item.label}</option>)}
      </select></label>
      <label>Desde<input type="date" value={filters.from} max={filters.until || undefined} onChange={event => update({ from: event.target.value })} /></label>
      <label>Hasta<input type="date" value={filters.until} min={filters.from || undefined} onChange={event => update({ until: event.target.value })} /></label>
      <label>Campo<select value={farmWide ? 0 : filters.fieldId} disabled={farmWide} onChange={event => update({ fieldId: Number(event.target.value), blockId: 0 })}>
        <option value={0}>Todos los campos</option>{data.fields.map(field => <option key={field.id} value={field.id}>{field.name}</option>)}
      </select></label>
      <label>Bloque<select value={farmWide ? 0 : filters.blockId} disabled={farmWide} onChange={event => update({ blockId: Number(event.target.value) })}>
        <option value={0}>Todos los bloques</option>
        {data.blocks.filter(block => !filters.fieldId || block.field.id === filters.fieldId).map(block => <option key={block.id} value={block.id}>{block.code}</option>)}
      </select></label>
    </div>}
    {visibleTab === 'Historial' ? <OperationsHistory page="reports" />
      : invalidPeriod ? <p className="form-error" role="alert">{invalidPeriod}</p>
        : visibleTab === 'Agua' ? <WaterUsagePanel filters={filters} onReady={setWaterReady} />
          : sheetTab && !needsSheet ? <Panel><Empty title="Elige un bloque" description="Selecciónalo en el filtro Bloque para ver su ficha. El periodo se aplica a producción, agua, sanidad y labores." /></Panel>
          : farmWide && !needsInventory ? <Panel><Empty title="Reporte disponible con tu finca conectada" description="La demostración no guarda movimientos de inventario. Conecta tu finca para sumar entradas, salidas y existencias." /></Panel>
          : failure ? <Panel><p className="form-error" role="alert">{failure}</p><LinkButton onClick={() => { sheet.retry(); farm.retry(); finances.retry(); nutrition.retry(); inventory.retry(); }}>Reintentar</LinkButton></Panel>
            : pending ? <Loading />
              : visibleTab === 'Nutrición' ? nutrition.data && <NutritionReportPanels report={nutrition.data} fileName={group => fileName(`nutricion-${group}`)} />
              : farmWide ? inventory.data && <InventoryReportPanels report={inventory.data} fileName={fileName('inventario')} />
              : visibleTab === 'Costos' ? finances.data && <CostReport report={finances.data} fileName={fileName('costos')} />
                : farm.data && (sheetTab ? sheet.data && <BlockSheetReport sheet={sheet.data} report={farm.data} finances={finances.data} financeError={admin ? finances.error : undefined} />
                  : visibleTab === 'Producción' ? <ProductionReport report={farm.data} fileName={unit => fileName(`produccion-${unit.replaceAll(' ', '-')}`)} />
                  : visibleTab === 'Sanidad' ? <HealthReport report={farm.data} fileName={fileName('sanidad')} />
                    : <Summary report={farm.data} finances={finances.data} financeError={admin ? finances.error : undefined} fileName={fileName('resumen')} />)}
  </div>;
}

function MonthBars({ values }: { values: { month: string; value: number; label: string }[] }) {
  const peak = Math.max(...values.map(item => item.value)) || 1;
  return <ol className="report-bars">{values.map(item => <li key={item.month}><strong>{item.label}</strong>
    <div className="report-bar-track" title={`${monthLabel(item.month)} · ${item.label}`}><span style={{ height: `${item.value / peak * 100}%` }} /></div><span>{monthLabel(item.month)}</span></li>)}</ol>;
}

type Indicator = { name: string; current: number | null; previous: number | null; format: (value: number) => string; inPoints?: boolean };

/** Two percentages are compared in points, because a relative change of a percentage is easy to misread. */
function indicatorChange({ current, previous, inPoints }: Indicator) {
  if (!inPoints) return change(current, previous);
  return current == null || previous == null ? null : current - previous;
}
function indicatorChangeText(item: Indicator) {
  const value = indicatorChange(item);
  if (value == null) return 'Sin comparación';
  return `${value > 0 ? '+' : ''}${number(value, 1)}${item.inPoints ? ' puntos' : '%'}`;
}

function Summary({ report, finances, financeError, fileName }: { report: FarmReport; finances?: FinanceReport; financeError?: string; fileName: string }) {
  const { activity, previousActivity, health, production, water } = report;
  const main = production.units[0];
  const unit = main?.unit ?? null;
  const count = (value: number) => number(value);
  const indicators: Indicator[] = [
    ...production.units.map(item => ({ name: `Producción (${unitName(item.unit)})`, current: item.current.harvested, previous: item.previous.harvested, format: (value: number) => quantity(value, item.unit) })),
    ...(main ? [{ name: 'Rendimiento por hectárea', current: main.current.yieldPerHa, previous: main.previous.yieldPerHa, format: (value: number) => perHectare(value, unit) }] : []),
    { name: 'Agua aplicada', current: water.appliedVolumeM3, previous: water.previousAppliedVolumeM3, format: value => `${number(value, 1)} m³` },
    { name: 'Incidencia fitosanitaria', current: health.current.incidencePercent, previous: health.previous.incidencePercent, format: value => percentText(value), inPoints: true },
    ...(finances ? [
      { name: 'Gastos', current: finances.totals.expenses, previous: finances.previousTotals.expenses, format: formatCop },
      { name: 'Ingresos', current: finances.totals.income, previous: finances.previousTotals.income, format: formatCop },
      { name: 'Margen', current: finances.totals.margin, previous: finances.previousTotals.margin, format: formatCop },
    ] : []),
    { name: 'Registros de cosecha', current: activity.harvests, previous: previousActivity.harvests, format: count },
    { name: 'Inspecciones y observaciones', current: activity.inspections, previous: previousActivity.inspections, format: count },
    { name: 'Registros de riego', current: activity.irrigations, previous: previousActivity.irrigations, format: count },
    { name: 'Aplicaciones de fertilizante', current: activity.fertilizerApplications, previous: previousActivity.fertilizerApplications, format: count },
  ];
  const cell = (item: Indicator, value: number | null) => value == null ? 'Sin dato' : item.format(value);
  const trendUnit = report.months.flatMap(month => month.production).find(item => item.unit === unit)?.unit
    ?? report.months.flatMap(month => month.production)[0]?.unit ?? null;
  const hasProduction = report.months.some(month => month.production.length > 0);

  return <>
    <Metrics items={[
      { label: 'Producción', value: main ? quantity(main.current.harvested, unit) : 'Sin cosechas', note: comparison(main?.current.harvested ?? null, main?.previous.harvested ?? null), icon: Wheat, tone: 'gold' },
      { label: 'Rendimiento', value: perHectare(main?.current.yieldPerHa ?? null, unit), note: 'Sobre el área de los bloques cosechados', icon: MapPin },
      { label: 'Agua aplicada', value: `${number(water.appliedVolumeM3, 1)} m³`, note: comparison(water.appliedVolumeM3, water.previousAppliedVolumeM3), icon: Droplets, tone: 'blue' },
      { label: 'Incidencia', value: percentText(health.current.incidencePercent), note: `${number(health.current.affectedPlants)} de ${number(health.current.inspectedPlants)} plantas evaluadas`, icon: Bug, tone: 'gold' },
      { label: 'Visitas vencidas', value: number(health.overdueVisits.length), note: 'Pendientes a la fecha de hoy', icon: CalendarClock, tone: health.overdueVisits.length ? 'red' : 'green' },
      ...(finances ? [{ label: 'Margen', value: formatCop(finances.totals.margin), note: comparison(finances.totals.margin, finances.previousTotals.margin), icon: Wallet }] : []),
    ]} />
    {financeError && <p className="form-error" role="alert">No se pudieron cargar los costos. {financeError}</p>}
    <div className="admin-lower-grid">
      <Panel title="Producción por mes">
        <p className="admin-panel-note">{hasProduction ? `Cantidad cosechada en ${unitName(trendUnit)}, últimos seis meses` : 'Últimos seis meses'}</p>
        {hasProduction ? <MonthBars values={report.months.map(month => {
          const value = month.production.find(item => item.unit === trendUnit)?.harvested ?? 0;
          return { month: month.month, value, label: number(value) };
        })} /> : <p className="admin-empty-copy">No hay cosechas en estos meses.</p>}
      </Panel>
      <Panel title="Registros por mes">
        <p className="admin-panel-note">Cosechas, inspecciones y demás labores registradas</p>
        <MonthBars values={report.months.map(month => ({ month: month.month, value: month.records, label: number(month.records) }))} />
      </Panel>
    </div>
    <Panel title="Comparativo de indicadores" action={<ExportButton fileName={fileName} rows={[
      ['Indicador', `${report.from} a ${report.until}`, `${report.previousFrom} a ${report.previousUntil}`, 'Variación', 'Unidad de la variación'],
      ...indicators.map(item => [item.name, item.current, item.previous, indicatorChange(item), item.inPoints ? 'puntos' : '%']),
    ]} />}>
      <p className="admin-panel-note">Periodo anterior: {dateLabel(report.previousFrom)} a {dateLabel(report.previousUntil)}, con la misma cantidad de días.</p>
      <AdminTable headers={['Indicador', 'Este periodo', 'Periodo anterior', 'Variación']} rows={indicators.map(item => ({
        key: item.name, cells: [item.name, cell(item, item.current), cell(item, item.previous), indicatorChangeText(item)],
      }))} />
    </Panel>
  </>;
}

function ProductionReport({ report, fileName }: { report: FarmReport; fileName: (unit: string) => string }) {
  const { units, blocks, quality } = report.production;
  const [selectedUnit, setSelectedUnit] = useState('');
  const selected = units.find(item => unitName(item.unit) === selectedUnit) ?? units[0];
  if (!selected) return <Panel><Empty title="Sin cosechas en este periodo" description="Registra cortes en Cosecha o amplía el periodo para ver el rendimiento, el rechazo y la calidad." /></Panel>;
  const { unit, current, previous } = selected;
  const unitBlocks = blocks.filter(row => row.unit === unit);
  const unitQuality = quality.filter(row => row.unit === unit);
  const place = (row: typeof blocks[number]) => row.blockCode ?? `${row.fieldName ?? 'Campo'} (campo completo)`;
  return <>
    {units.length > 1 && <div className="record-filters"><label>Unidad<select value={unitName(selected.unit)} onChange={event => setSelectedUnit(event.target.value)}>
      {units.map(item => <option key={unitName(item.unit)}>{unitName(item.unit)}</option>)}
    </select></label></div>}
    <Metrics items={[
      { label: 'Cosechado', value: quantity(current.harvested, unit), note: comparison(current.harvested, previous.harvested), icon: Wheat, tone: 'gold' },
      { label: 'Cumplimiento del estimado', value: percentText(current.achievementPercent), note: 'Cosechado más rechazado, frente al estimado', icon: Percent },
      { label: 'Rechazo', value: percentText(current.rejectedPercent), note: `${quantity(current.rejected, unit)} rechazados`, icon: Scale, tone: 'red' },
      { label: 'Rendimiento', value: perHectare(current.yieldPerHa, unit), note: 'Sobre el área de los bloques cosechados', icon: MapPin },
    ]} />
    <Notice>Los pesos en g, lb y t se convierten a kg. Cajas, racimos y unidades se muestran por separado porque no tienen un peso definido.</Notice>
    <div className="admin-lower-grid">
      <Panel title="Estimado y cosechado por bloque">
        <ChartBars title={`Estimado y cosechado por bloque, en ${unitName(unit)}`} labels={estimateColors}
          groups={unitBlocks.map(row => ({ name: place(row), values: [row.totals.estimated, row.totals.harvested] }))} />
      </Panel>
      <Panel title="Calidad">
        <AdminTable headers={['Grado', 'Cosechado', 'Participación', 'Registros']} rows={unitQuality.map(row => ({ key: row.grade ?? '', cells: [
          gradeLabel(row.grade), quantity(row.harvested, unit), percentText(current.harvested ? row.harvested * 100 / current.harvested : null), number(row.records),
        ] }))} />
      </Panel>
    </div>
    <Panel title="Detalle por bloque" action={<ExportButton fileName={fileName(unitName(unit))} rows={[
      ['Campo', 'Bloque', 'Área (ha)', 'Unidad', 'Registros', 'Estimado', 'Cosechado', 'Rechazado', 'Cumplimiento (%)', 'Rechazo (%)', 'Rendimiento por ha'],
      ...unitBlocks.map(({ totals, ...row }) => [row.fieldName, row.blockCode ?? 'Campo completo', row.areaHa, row.unit, totals.records, totals.estimated, totals.harvested, totals.rejected, totals.achievementPercent, totals.rejectedPercent, totals.yieldPerHa]),
    ]} />}>
      <AdminTable headers={['Bloque', 'Estimado', 'Cosechado', 'Rechazo', 'Cumplimiento', 'Rendimiento']} rows={unitBlocks.map(row => ({ key: `${row.blockId}-${row.fieldName}`, cells: [
        <>{place(row)}<small>{row.areaHa == null ? 'Área sin dato' : `${number(row.areaHa, 2)} ha`} · {number(row.totals.records)} {row.totals.records === 1 ? 'registro' : 'registros'}</small></>,
        quantity(row.totals.estimated, unit), quantity(row.totals.harvested, unit),
        <>{quantity(row.totals.rejected, unit)}<small>{percentText(row.totals.rejectedPercent)}</small></>,
        percentText(row.totals.achievementPercent), perHectare(row.totals.yieldPerHa, unit),
      ] }))} />
    </Panel>
  </>;
}

function HealthReport({ report, fileName }: { report: FarmReport; fileName: string }) {
  const { openInspection } = useApp();
  const { current, previous, problems, blocks, overdueVisits } = report.health;
  const uninspected = blocks.filter(row => row.totals.inspections === 0).length;
  const exported = (section: string, name: string, totals: HealthTotals) => [section, name, totals.inspections, totals.discarded,
    totals.inspectedPlants, totals.affectedPlants, totals.incidencePercent, totals.averageSeverityPercent];
  const cells = (totals: HealthTotals) => [number(totals.inspections), totals.inspectedPlants ? `${number(totals.affectedPlants)} de ${number(totals.inspectedPlants)}` : '—',
    percentText(totals.incidencePercent), percentText(totals.averageSeverityPercent)];
  return <>
    <Metrics items={[
      { label: 'Inspecciones', value: number(current.inspections), note: current.discarded ? `${number(current.discarded)} con sospecha descartada` : comparison(current.inspections, previous.inspections), icon: ClipboardList, tone: 'blue' },
      { label: 'Incidencia', value: percentText(current.incidencePercent), note: previous.incidencePercent == null ? 'Sin datos anteriores para comparar' : `Periodo anterior: ${percentText(previous.incidencePercent)}`, icon: Bug, tone: 'gold' },
      { label: 'Severidad promedio', value: percentText(current.averageSeverityPercent), note: 'Promedio de las inspecciones', icon: BarChart3 },
      { label: 'Bloques sin inspección', value: `${number(uninspected)} de ${number(blocks.length)}`, note: 'En el periodo seleccionado', icon: MapPin, tone: uninspected ? 'gold' : 'green' },
      { label: 'Visitas vencidas', value: number(overdueVisits.length), note: 'Pendientes a la fecha de hoy', icon: CalendarClock, tone: overdueVisits.length ? 'red' : 'green' },
    ]} />
    <Notice>La incidencia es el total de plantas afectadas sobre el total de inspeccionadas. Se excluyen las inspecciones anuladas y las sospechas descartadas.</Notice>
    <Panel title="Visitas vencidas" className="report-overdue">
      {overdueVisits.length ? <AdminTable headers={['Bloque', 'Problema', 'Fecha prevista', 'Atraso', 'Seguimiento']} rows={overdueVisits.map(visit => ({ key: visit.inspectionId, cells: [
        visit.blockCode, visit.problemName, dateLabel(visit.dueDate), <Badge tone="red">{number(visit.daysOverdue)} {visit.daysOverdue === 1 ? 'día' : 'días'}</Badge>,
        <button className="text-button" onClick={() => openInspection(visit.inspectionId)}>Abrir inspección</button>,
      ] }))} /> : <p className="admin-empty-copy">No hay visitas de seguimiento vencidas.</p>}
    </Panel>
    <div className="admin-lower-grid">
      <Panel title="Incidencia por problema">
        {problems.length ? <AdminTable headers={['Problema', 'Inspecciones', 'Plantas afectadas', 'Incidencia', 'Severidad']}
          rows={problems.map(row => ({ key: row.problemCode, cells: [row.problemName, ...cells(row.totals)] }))} /> : <p className="admin-empty-copy">No hay inspecciones en este periodo.</p>}
      </Panel>
      <Panel title="Incidencia por bloque" action={<ExportButton fileName={fileName} rows={[
        ['Grupo', 'Nombre', 'Inspecciones', 'Descartadas', 'Plantas inspeccionadas', 'Plantas afectadas', 'Incidencia (%)', 'Severidad promedio (%)'],
        ...problems.map(row => exported('Problema', row.problemName, row.totals)), ...blocks.map(row => exported('Bloque', row.blockCode, row.totals)),
      ]} />}>
        <AdminTable headers={['Bloque', 'Inspecciones', 'Plantas afectadas', 'Incidencia', 'Severidad']} rows={blocks.map(row => ({ key: row.blockId, cells: [
          <>{row.blockCode}<small>{row.fieldName}</small></>, ...cells(row.totals),
        ] }))} />
      </Panel>
    </div>
  </>;
}

function CostReport({ report, fileName }: { report: FinanceReport; fileName: string }) {
  const { totals, previousTotals, unassignedTotals, expensesByCategory, blockMargins, months } = report;
  const budgeted = months.filter(month => month.budget != null);
  const budget = budgeted.reduce((total, month) => total + month.budget!, 0);
  const spent = budgeted.reduce((total, month) => total + month.expenses, 0);
  const share = (value: number) => percentText(totals.expenses ? value * 100 / totals.expenses : null);
  return <>
    <Metrics items={[
      { label: 'Gastos', value: formatCop(totals.expenses), note: comparison(totals.expenses, previousTotals.expenses), icon: Wallet, tone: 'gold' },
      { label: 'Ingresos', value: formatCop(totals.income), note: comparison(totals.income, previousTotals.income), icon: Receipt },
      { label: 'Margen', value: formatCop(totals.margin), note: comparison(totals.margin, previousTotals.margin), icon: BarChart3 },
      { label: 'Presupuesto ejecutado', value: budget ? percentText(spent * 100 / budget) : 'Sin presupuesto', note: budget ? `${formatCop(spent)} de ${formatCop(budget)}, meses completos` : 'El presupuesto se define para toda la finca', icon: Percent, tone: budget && spent > budget ? 'red' : 'green' },
    ]} />
    <div className="admin-lower-grid">
      <Panel title="Gastos e ingresos por mes">
        <p className="admin-panel-note">Millones de COP, meses completos</p>
        <ChartBars title="Gastos e ingresos por mes, en millones de pesos" labels={balanceColors}
          groups={months.map(month => ({ name: monthLabel(month.month), values: [month.expenses / 1e6, month.income / 1e6] }))} />
      </Panel>
      <Panel title="Gastos por categoría">
        {expensesByCategory.length ? <AdminTable headers={['Categoría', 'Gasto', 'Participación']} rows={expensesByCategory.map(row => ({ key: row.category, cells: [
          financeCategoryLabels[row.category], formatCop(row.amount), share(row.amount),
        ] }))} /> : <p className="admin-empty-copy">No hay gastos en este periodo.</p>}
      </Panel>
    </div>
    <Panel title="Gasto frente al presupuesto">
      <p className="admin-panel-note">Compara meses completos, aunque el periodo empiece o termine a mitad de mes.</p>
      <AdminTable headers={['Mes', 'Gastos', 'Presupuesto', 'Diferencia', 'Ejecutado']} rows={months.map(month => ({ key: month.month, cells: [
        monthLabel(month.month), formatCop(month.expenses), month.budget == null ? 'Sin presupuesto' : formatCop(month.budget),
        month.budget == null ? '—' : formatCop(month.budget - month.expenses), month.budget ? percentText(month.expenses * 100 / month.budget) : '—',
      ] }))} />
    </Panel>
    <Panel title="Margen por bloque" action={<ExportButton fileName={fileName} disabled={!totals.entryCount} rows={[
      ['Grupo', 'Nombre', 'Gastos (COP)', 'Ingresos (COP)', 'Margen (COP)', 'Presupuesto (COP)'],
      ...blockMargins.map(row => ['Bloque', row.blockCode, row.expenses, row.income, row.margin, '']),
      ['Bloque', 'Sin bloque asignado', unassignedTotals.expenses, unassignedTotals.income, unassignedTotals.margin, ''],
      ...expensesByCategory.map(row => ['Categoría', financeCategoryLabels[row.category], row.amount, '', '', '']),
      ...months.map(month => ['Mes completo', month.month, month.expenses, month.income, month.margin, month.budget]),
    ]} />}>
      {totals.entryCount ? <AdminTable headers={['Bloque', 'Gastos', 'Ingresos', 'Margen']} rows={[
        ...blockMargins.map(row => ({ key: row.blockId, cells: [<>{row.blockCode}<small>{row.fieldName}</small></>, formatCop(row.expenses), formatCop(row.income), formatCop(row.margin)] })),
        ...(unassignedTotals.entryCount ? [{ key: 'unassigned', cells: ['Sin bloque asignado', formatCop(unassignedTotals.expenses), formatCop(unassignedTotals.income), formatCop(unassignedTotals.margin)] }] : []),
      ]} /> : <p className="admin-empty-copy">No hay movimientos en este periodo.</p>}
    </Panel>
  </>;
}
