import { Bug, CircleAlert, CircleCheck, Droplets, ListChecks, MapPin, Scale, Wallet, Wheat } from 'lucide-react';
import { formatCop } from '../lib/costs';
import { number } from '../lib/domain';
import type { FarmReport, FinanceReport } from '../lib/farm-report';
import { unitName } from '../lib/harvest-totals';
import { comparison, dateLabel, monthName, percentText, quantity } from '../lib/report-format';
import { lastMonthIsPartial, indicatorChange, indicatorChangeText, mainUnit, reportIndicators, reportNews, type IndicatorBlock, type ReportIndicator, type ReportNews } from '../lib/report-insights';
import { AdminTable, Breakdown, ExportButton, Metrics } from './AdministrationUI';
import { chartColors, ChartPanel, MonthChart, ReadingBadge, Sparkline } from './ReportCharts';
import { LinkButton, Panel } from './ui';

const comparedByBlock = ['production', 'yield', 'rejection', 'incidence', 'tasks', 'prevention'];
const cell = (value: number | null, format: (value: number) => string) => value == null ? 'Sin dato' : format(value);

function News({ title, icon: Icon, items, more = 0, empty }: { title: string; icon: typeof CircleCheck; items: ReportNews['good']; more?: number; empty: string }) {
  return <div><h3><Icon size={20} aria-hidden="true" />{title}</h3>
    <ul>{items.length ? items.map(item => <li key={item.name}><strong>{item.name}:</strong> {item.text}</li>) : <li>{empty}</li>}
      {more > 0 && <li>{more === 1 ? 'Hay 1 aviso más' : `Hay ${number(more)} avisos más`} en Tendencias o en Plagas y enfermedades.</li>}</ul></div>;
}

type Range = { key: string; name: string; format: (value: number) => string; blocks: (IndicatorBlock & { current: number })[] };

/** Every block on the scale of its indicator, with the lowest and the highest by name. */
function BlockRange({ name, format, blocks }: Range) {
  const low = blocks[0];
  const high = blocks.at(-1)!;
  const spread = format(low.current) === format(high.current) ? 0 : high.current - low.current;
  const named = (end: typeof low) => {
    const tied = blocks.filter(block => block.current === end.current).length - 1;
    return tied ? `${end.name} y ${number(tied)} más` : end.name;
  };
  return <li><strong>{name}</strong>
    {spread === 0 ? <span className="report-range-equal">Todos los bloques con datos tienen el mismo valor: {format(low.current)}</span> : <>
      <span>Menor: {named(low)}<b>{format(low.current)}</b></span>
      <div aria-hidden="true">{blocks.map(block => <i key={block.blockId} className={block.current === low.current || block.current === high.current ? 'extreme' : ''}
        title={`${block.name} · ${format(block.current)}`} style={{ left: `${(block.current - low.current) / spread * 100}%` }} />)}</div>
      <span>Mayor: {named(high)}<b>{format(high.current)}</b></span></>}
  </li>;
}

function BlockRanges({ report, indicators }: { report: FarmReport; indicators: ReportIndicator[] }) {
  const ranges = indicators.filter(item => comparedByBlock.includes(item.key)).map((item): Range => ({ key: item.key, name: item.name, format: item.format,
    blocks: item.blocks.filter((block): block is IndicatorBlock & { current: number } => block.current != null && block.recorded !== false).sort((first, second) => first.current - second.current) }))
    .filter(item => item.blocks.length > 1);
  if (report.health.blocks.length < 2) return null;
  const names = new Map(indicators.flatMap(item => item.blocks.map(block => [block.blockId, block.name])));
  return <ChartPanel title="Mayor y menor por bloque" note="Cada punto es un bloque con datos en el periodo. Los extremos están nombrados."
    table={ranges.length > 0 && <AdminTable headers={['Bloque', ...ranges.map(item => item.name)]} rows={report.health.blocks.map(({ blockId }) => ({ key: blockId, cells: [
      names.get(blockId), ...ranges.map(item => cell(item.blocks.find(block => block.blockId === blockId)?.current ?? null, item.format))] }))} />}>
    {ranges.length ? <ul className="report-ranges">{ranges.map(({ key, ...range }) => <BlockRange key={key} {...range} />)}</ul>
      : <p className="admin-empty-copy">Hace falta que al menos dos bloques tengan registros en el periodo.</p>}
  </ChartPanel>;
}

export default function ReportSummary({ report, finances, financeError, onRetryFinances, ownTasks, fileName }: {
  report: FarmReport; finances?: FinanceReport; financeError?: string; onRetryFinances: () => void; ownTasks: boolean; fileName: string;
}) {
  const { activity, previousActivity, health, production, tasks, water } = report;
  const unit = mainUnit(report);
  const main = production.units.find(item => item.unit === unit);
  const indicators = reportIndicators(report, { ownTasks, finances });
  const news = reportNews(report, indicators);
  const indicator = (key: string) => indicators.find(item => item.key === key)!;
  const trend = (key: string) => <><ReadingBadge indicator={indicator(key)} /><Sparkline values={indicator(key).months.map(month => month.value)} /></>;
  const count = (value: number) => number(value);
  const compared: Pick<ReportIndicator, 'name' | 'current' | 'previous' | 'inPoints' | 'format'>[] = [
    ...production.units.map(item => ({ name: `Producción (${unitName(item.unit)})`, current: item.current.harvested, previous: item.previous.harvested, inPoints: false, format: (value: number) => quantity(value, item.unit) })),
    ...['yield', 'achievement', 'rejection'].map(indicator),
    { name: 'Agua aplicada', current: water.appliedVolumeM3, previous: water.previousAppliedVolumeM3, inPoints: false, format: value => `${number(value, 1)} m³` },
    ...['incidence', 'tasks', 'prevention', ...(finances ? ['expenses', 'income', 'margin'] : [])].map(indicator),
    ...([['Registros de cosecha', 'harvests'], ['Inspecciones y observaciones', 'inspections'], ['Registros de riego', 'irrigations'], ['Aplicaciones de fertilizante', 'fertilizerApplications']] as const)
      .map(([name, key]) => ({ name, current: activity[key], previous: previousActivity[key], inPoints: false, format: count })),
  ];
  const monthly = report.months.map(month => month.production.find(item => item.unit === unit)?.totals);
  const series = [{ name: 'Cosechado', color: chartColors.main, values: monthly.map(totals => totals?.harvested ?? 0) },
    { name: 'Estimado', color: chartColors.reference, dashed: true, values: monthly.map(totals => totals?.estimated ?? 0) }];
  const states = [{ name: 'Completadas', value: tasks.current.completed }, { name: 'En curso o revisión', value: tasks.current.started },
    { name: 'Pendientes', value: tasks.current.pending }, { name: 'Bloqueadas', value: tasks.current.blocked }];

  return <>
    <section className="report-hero" aria-label="Lectura del periodo">
      <div><h2>{news.headline}</h2><p>Comparado con el periodo anterior, del {dateLabel(report.previousFrom)} al {dateLabel(report.previousUntil)}.</p></div>
      <News title="Lo que va bien" icon={CircleCheck} items={news.good} empty="Aún no hay mejoras para destacar en este periodo." />
      <News title="Lo que necesita atención" icon={CircleAlert} items={news.attention} more={news.moreAttention} empty="Ningún indicador empeora frente al periodo anterior." />
    </section>
    <Metrics items={[
      { label: 'Producción', value: main ? quantity(main.current.harvested, unit) : 'Sin cosechas', note: unit === 'kg' ? 'Los pesos se convierten a kg' : 'Cantidad cosechada', icon: Wheat, tone: 'gold', extra: trend('production') },
      { label: 'Rendimiento', value: cell(indicator('yield').current, indicator('yield').format), note: 'Sobre el área de los bloques cosechados', icon: MapPin, extra: trend('yield') },
      { label: 'Incidencia', value: percentText(health.current.incidencePercent), note: `${number(health.current.affectedPlants)} de ${number(health.current.inspectedPlants)} plantas evaluadas`, icon: Bug, tone: 'gold', extra: trend('incidence') },
      { label: indicator('tasks').name, value: percentText(tasks.current.completedPercent), note: `${number(tasks.current.completed)} de ${number(tasks.current.scheduled)} programadas`, icon: ListChecks, tone: 'blue', extra: trend('tasks') },
      { label: 'Rechazo', value: percentText(indicator('rejection').current), note: main ? `Rechazado: ${quantity(main.current.rejected, unit)}` : 'Sin cosechas', icon: Scale, tone: 'red', extra: trend('rejection') },
      finances ? { label: 'Margen', value: formatCop(finances.totals.margin), note: 'Ingresos menos gastos del periodo', icon: Wallet, extra: <ReadingBadge indicator={indicator('margin')} /> }
        : { label: 'Agua aplicada', value: `${number(water.appliedVolumeM3, 1)} m³`, note: comparison(water.appliedVolumeM3, water.previousAppliedVolumeM3), icon: Droplets, tone: 'blue' },
    ]} />
    {financeError && <p className="form-error" role="alert">No se pudieron cargar los costos. {financeError} <LinkButton onClick={onRetryFinances}>Reintentar</LinkButton></p>}
    <div className="report-wide-grid">
      <ChartPanel title="Producción frente al estimado" note={`Cantidad por mes en ${unitName(unit)}. La franja marca los meses del periodo.${lastMonthIsPartial(report.until) ? ' El último mes está incompleto.' : ''}`}
        table={<AdminTable headers={['Mes', 'Cosechado', 'Estimado', 'Cumplimiento']} rows={report.months.map((month, index) => ({ key: month.month, cells: [
          monthName(month.month), quantity(monthly[index]?.harvested ?? 0, unit), quantity(monthly[index]?.estimated ?? 0, unit), percentText(monthly[index]?.achievementPercent ?? null)] }))} />}>
        {monthly.some(Boolean) ? <MonthChart title="Producción frente al estimado por mes" months={report.months.map(month => month.month)} series={series}
          format={value => quantity(value, unit)} band={{ from: report.from.slice(0, 7), until: report.until.slice(0, 7) }} />
          : <p className="admin-empty-copy">No hay cosechas en los doce meses que terminan con el periodo.</p>}
      </ChartPanel>
      <Panel title={ownTasks ? 'Estado de mis labores' : 'Estado de las labores'}>
        <p className="admin-panel-note">{ownTasks ? 'Tareas asignadas a ti y programadas en el periodo.' : 'Tareas programadas en el periodo.'} No incluye las canceladas.</p>
        {tasks.current.scheduled ? <Breakdown value={number(tasks.current.scheduled)} label={tasks.current.scheduled === 1 ? 'tarea' : 'tareas'} entries={states} />
          : <p className="admin-empty-copy">No hay tareas programadas en este periodo.</p>}
      </Panel>
    </div>
    <BlockRanges report={report} indicators={indicators} />
    <Panel title="Comparativo de indicadores" action={<ExportButton fileName={fileName} rows={[
      ['Indicador', `${report.from} a ${report.until}`, `${report.previousFrom} a ${report.previousUntil}`, 'Variación', 'Unidad de la variación'],
      ...compared.map(item => [item.name, item.current, item.previous, indicatorChange(item), item.inPoints ? 'puntos' : '%']),
    ]} />}>
      <p className="admin-panel-note">Periodo anterior: {dateLabel(report.previousFrom)} a {dateLabel(report.previousUntil)}, con la misma cantidad de días.</p>
      <AdminTable headers={['Indicador', 'Este periodo', 'Periodo anterior', 'Variación']} rows={compared.map(item => ({
        key: item.name, cells: [item.name, cell(item.current, item.format), cell(item.previous, item.format), indicatorChangeText(item)],
      }))} />
    </Panel>
  </>;
}
