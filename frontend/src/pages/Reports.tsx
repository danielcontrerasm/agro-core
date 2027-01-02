import { useEffect, useState } from 'react';
import { BarChart3, Bug, ClipboardList, Box, Droplets, FlaskConical, LayoutGrid, MapPin, MapPinned, Percent, Printer, Receipt, Scale, TrendingUp, Wallet, Wheat } from 'lucide-react';
import { useApp } from '../context';
import { AdminTable, AdminTabs, ChartBars, colors, ExportButton, Metrics } from '../components/AdministrationUI';
import { Empty, LinkButton, Loading, Notice, Panel } from '../components/ui';
import BlockSheetReport from '../components/BlockSheetReport';
import { InventoryReportPanels, NutritionReportPanels } from '../components/InputReports';
import ReportHealth from '../components/ReportHealth';
import ReportSummary from '../components/ReportSummary';
import ReportTrends from '../components/ReportTrends';
import WaterUsagePanel from '../components/WaterUsagePanel';
import { api } from '../lib/api';
import { demoBlockSheet } from '../lib/block-sheet';
import { financeCategoryLabels, formatCop } from '../lib/costs';
import { readDemo } from '../lib/demo';
import { number } from '../lib/domain';
import { farmDateText } from '../lib/farm-business-date';
import { readFertilizationDemo } from '../lib/fertilization';
import { unitName } from '../lib/harvest-totals';
import { addDays, addMonths, demoFarmReport, demoFinanceReport, periodError, reportToday, trendMonths, type FarmReport, type FinanceReport, type ReportFilters } from '../lib/farm-report';
import { demoNutritionReport } from '../lib/input-reports';
import { demoInspections, inspectionDemoKey, loadSanitaryProblemsDemo } from '../lib/inspections';
import { readIrrigationDemo } from '../lib/irrigation';
import { readPlantingDemo } from '../lib/planting';
import { demoPreventiveData, preventiveDemoKey } from '../lib/preventive';
import { qualityGrades, readProductionDemo } from '../lib/production';
import { comparison, dateLabel, monthLabel, percentText, perHectare, quantity } from '../lib/report-format';
import type { FarmData } from '../lib/types';
import { OperationsHistory } from './Operations';

export type ReportTab = 'Resumen' | 'Ficha de bloque' | 'Producción' | 'Agua' | 'Plagas y enfermedades' | 'Tendencias' | 'Nutrición' | 'Inventario' | 'Costos' | 'Historial';
const tabs: { label: ReportTab; icon: typeof LayoutGrid }[] = [
  { label: 'Resumen', icon: LayoutGrid }, { label: 'Tendencias', icon: TrendingUp }, { label: 'Ficha de bloque', icon: MapPinned }, { label: 'Producción', icon: Wheat }, { label: 'Agua', icon: Droplets },
  { label: 'Plagas y enfermedades', icon: Bug }, { label: 'Nutrición', icon: FlaskConical }, { label: 'Inventario', icon: Box },
  { label: 'Costos', icon: Wallet }, { label: 'Historial', icon: ClipboardList },
];
const presets = [{ days: 30, label: 'Últimos 30 días' }, { days: 90, label: 'Últimos 90 días' }, { days: 180, label: 'Últimos 180 días' }, { days: 365, label: 'Último año' }];
const estimateColors = [{ name: 'Estimado', color: colors[1] }, { name: 'Cosechado', color: colors[0] }];
const balanceColors = [{ name: 'Gastos', color: colors[1] }, { name: 'Ingresos', color: colors[0] }];

const lastDays = (days: number) => { const until = reportToday(); return { from: addDays(until, 1 - days), until }; };
const gradeLabel = (grade: string | null) => qualityGrades.find(item => item.value === grade)?.label ?? 'Sin clasificar';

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
  const { mode, farmId, data, role, tasks, profile } = useApp();
  const [tab, setTab] = useState<ReportTab>(initialTab);
  const [filters, setFilters] = useState<ReportFilters>(() => ({ ...lastDays(30), fieldId: 0, blockId: 0 }));
  const [trendKey, setTrendKey] = useState('production');
  const admin = role === 'ADMIN';
  const ownTasks = role === 'WORKER';
  const visibleTab = tab === 'Costos' && !admin ? 'Resumen' : tab;
  const invalidPeriod = periodError(filters.from, filters.until);
  const preset = presets.find(({ days }) => { const range = lastDays(days); return range.from === filters.from && range.until === filters.until; });
  const scopeKey = `${mode}-${farmId}-${JSON.stringify(filters)}`;
  const sheetTab = visibleTab === 'Ficha de bloque';
  const needsSheet = sheetTab && filters.blockId > 0;
  const needsFarmReport = ['Resumen', 'Tendencias', 'Producción', 'Plagas y enfermedades'].includes(visibleTab) || needsSheet;
  const needsFinances = admin && (['Resumen', 'Tendencias', 'Costos'].includes(visibleTab) || needsSheet);

  const farm = useReport(invalidPeriod || !needsFarmReport ? null : scopeKey, data, () => mode === 'demo'
    ? demoFarmReport({ data, harvests: readProductionDemo(), inspections: readDemo(inspectionDemoKey, demoInspections()),
      problems: loadSanitaryProblemsDemo(), irrigation: readIrrigationDemo(), prevention: readDemo(preventiveDemoKey, demoPreventiveData()).assignments,
      tasks: ownTasks ? tasks.filter(task => task.assignee === profile.user.name) : tasks }, filters)
    : api.farmReport(farmId, filters));
  const finances = useReport(invalidPeriod || !needsFinances ? null : scopeKey, data, () => mode === 'demo'
    ? demoFinanceReport(farmId, data.blocks, filters) : api.financeReport(farmId, filters));

  // The trend needs twelve calendar months of costs, whatever the period.
  const financeTrend = useReport(invalidPeriod || !admin || visibleTab !== 'Tendencias' ? null : `trend-${scopeKey}`, data, () => {
    const trendFilters = { ...filters, from: `${addMonths(filters.until.slice(0, 7), 1 - trendMonths)}-01` };
    return mode === 'demo' ? demoFinanceReport(farmId, data.blocks, trendFilters) : api.financeReport(farmId, trendFilters);
  });

  const retryFinances = () => { if (finances.error) finances.retry(); if (financeTrend.error) financeTrend.retry(); };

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
  const pending = (needsSheet && !sheet.data) || (visibleTab === 'Nutrición' && !nutrition.data) || (needsInventory && !inventory.data) || (needsFarmReport && !farm.data) || (needsFinances && !finances.data && !finances.error)
    || (admin && visibleTab === 'Tendencias' && !financeTrend.data && !financeTrend.error);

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
    <div className="page-heading"><div><h1>Reportes y analítica</h1><p>Mira qué va bien, qué necesita atención y cómo cambian producción, sanidad, labores, insumos y costos.</p></div>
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
          : failure ? <Panel><p className="form-error" role="alert">{failure}</p><LinkButton onClick={() => { sheet.retry(); farm.retry(); finances.retry(); financeTrend.retry(); nutrition.retry(); inventory.retry(); }}>Reintentar</LinkButton></Panel>
            : pending ? <Loading />
              : visibleTab === 'Nutrición' ? nutrition.data && <NutritionReportPanels report={nutrition.data} fileName={group => fileName(`nutricion-${group}`)} />
              : farmWide ? inventory.data && <InventoryReportPanels report={inventory.data} fileName={fileName('inventario')} />
              : visibleTab === 'Costos' ? finances.data && <CostReport report={finances.data} fileName={fileName('costos')} />
                : farm.data && (sheetTab ? sheet.data && <BlockSheetReport sheet={sheet.data} report={farm.data} finances={finances.data} financeError={admin ? finances.error : undefined} />
                  : visibleTab === 'Producción' ? <ProductionReport report={farm.data} fileName={unit => fileName(`produccion-${unit.replaceAll(' ', '-')}`)} />
                  : visibleTab === 'Plagas y enfermedades' ? <ReportHealth report={farm.data} fileName={fileName('sanidad')} />
                  : visibleTab === 'Tendencias' ? <ReportTrends report={farm.data} finances={finances.data} financeMonths={financeTrend.data?.months} selectedKey={trendKey} onSelect={setTrendKey} onRetryFinances={retryFinances} ownTasks={ownTasks}
                    financeError={admin ? finances.error ?? financeTrend.error : undefined} fileName={fileName('tendencias')} />
                    : <ReportSummary report={farm.data} finances={finances.data} ownTasks={ownTasks} onRetryFinances={retryFinances} financeError={admin ? finances.error : undefined} fileName={fileName('resumen')} />)}
  </div>;
}

function ProductionReport({ report, fileName }: { report: FarmReport; fileName: (unit: string) => string }) {
  const { units, blocks, quality } = report.production;
  const [selectedUnit, setSelectedUnit] = useState('');
  const selected = units.find(item => unitName(item.unit) === selectedUnit) ?? units[0];
  if (!selected) return <Panel><Empty title="Sin cosechas en este periodo" description="Registra cortes en Cosecha o amplía el periodo para ver el rendimiento, el rechazo y la calidad." /></Panel>;
  const { unit, current, previous } = selected;
  // The report also lists the blocks harvested only in the previous period.
  const unitBlocks = blocks.filter(row => row.unit === unit && row.totals.records > 0);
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
