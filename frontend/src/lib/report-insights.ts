import { formatCop, number } from './domain.ts';
import { addDays, change, reportToday, type FarmReport, type FinanceReport } from './farm-report.ts';
import { unitName } from './harvest-totals.ts';
import { changeText, monthName, percentText, perHectare, quantity } from './report-format.ts';

export type Reading = 'better' | 'worse' | 'stable' | 'neutral' | 'unknown';
export interface IndicatorBlock { blockId: number; name: string; current: number | null; previous: number | null;
  /** False when the block only has records in the previous period. */
  recorded?: boolean;
}
export interface ReportIndicator {
  key: string; name: string;
  /** 1 when a rise is good, -1 when it is bad and 0 when it depends on the context. */
  goal: 1 | -1 | 0;
  /** Two percentages are compared in points, because a relative change of a percentage is easy to misread. */
  inPoints: boolean;
  /** Any change matters, however small. */
  sensitive?: boolean;
  current: number | null; previous: number | null;
  months: { month: string; value: number | null }[]; blocks: IndicatorBlock[];
  format: (value: number) => string;
  /** Each month covers the whole calendar month, even after the end of the period. */
  wholeMonths?: boolean;
  /** A shorter format for the axis of a chart. */
  axis?: (value: number) => string;
}

// Smaller changes are read as stable: 1% of the previous value, or 0.3 points.
const stableChange = { percent: 1, points: 0.3 };
// Both destroy the plant and spread with soil and tools, so a single affected plant comes first.
const quarantineProblems = ['MOKO', 'FUSARIUM'];
export const isQuarantine = (problemCode: string) => quarantineProblems.includes(problemCode);
const newsLimit = 4;

export function indicatorChange({ current, previous, inPoints }: Pick<ReportIndicator, 'current' | 'previous' | 'inPoints'>) {
  if (!inPoints) return change(current, previous);
  return current == null || previous == null ? null : current - previous;
}

export function indicatorChangeText(item: Pick<ReportIndicator, 'current' | 'previous' | 'inPoints'>) {
  const value = indicatorChange(item);
  if (value == null) return 'Sin comparación';
  return changeText(value, item.inPoints ? ' puntos' : '%');
}

export function indicatorReading(item: Pick<ReportIndicator, 'current' | 'previous' | 'inPoints' | 'goal' | 'sensitive'>): Reading {
  const value = indicatorChange(item);
  if (value == null) return 'unknown';
  if (value === 0 || (!item.sensitive && Math.abs(value) < (item.inPoints ? stableChange.points : stableChange.percent))) return 'stable';
  if (item.goal === 0) return 'neutral';
  return Math.sign(value) === item.goal ? 'better' : 'worse';
}

/** The unit of the production indicators: the first one with harvests in the period, in the previous one or in the latest month. */
export function mainUnit(report: FarmReport) {
  const latest = report.production.units.find(item => item.current.records > 0) ?? report.production.units[0] ?? report.months.flatMap(month => month.production.slice(0, 1)).at(-1);
  return latest?.unit ?? null;
}

/** Codes can repeat between fields. */
export function blockNames(report: FarmReport) {
  const codes = report.health.blocks.map(block => block.blockCode);
  return new Map(report.health.blocks.map(block => [block.blockId,
    codes.filter(code => code === block.blockCode).length > 1 ? `${block.blockCode} · ${block.fieldName}` : block.blockCode]));
}

export function reportIndicators(report: FarmReport, { ownTasks = false, finances }: { ownTasks?: boolean; finances?: FinanceReport } = {}): ReportIndicator[] {
  const unit = mainUnit(report);
  const main = report.production.units.find(item => item.unit === unit);
  const names = blockNames(report);
  const months = (value: (month: FarmReport['months'][number]) => number | null) => report.months.map(month => ({ month: month.month, value: value(month) }));
  const production = (key: 'harvested' | 'yieldPerHa' | 'achievementPercent' | 'rejectedPercent') => {
    // Without any harvest there is nothing to add, so the months have no data instead of a zero.
    const withoutHarvest = key === 'harvested' && report.months.some(month => month.production.length > 0) ? 0 : null;
    return {
      current: main?.current[key] ?? null, previous: main?.previous[key] ?? null,
      months: months(month => month.production.find(item => item.unit === unit)?.totals[key] ?? withoutHarvest),
      blocks: report.production.blocks.flatMap(row => row.blockId != null && row.unit === unit
        ? [{ blockId: row.blockId, name: names.get(row.blockId) ?? row.blockCode ?? '', current: row.totals[key], previous: row.previous[key], recorded: row.totals.records > 0 }] : []),
    };
  };
  const rows = <T extends { blockId: number }>(blocks: T[], value: (row: T) => Pick<IndicatorBlock, 'current' | 'previous'>) =>
    blocks.map(row => ({ blockId: row.blockId, name: names.get(row.blockId) ?? '', ...value(row) }));
  const work = (key: 'tasks' | 'prevention') => ({
    current: report[key].current.completedPercent, previous: report[key].previous.completedPercent,
    months: months(month => month[key].completedPercent),
    blocks: rows(report[key].blocks, row => ({ current: row.totals.completedPercent, previous: row.previous.completedPercent })),
  });
  const percentage = { inPoints: true, format: (value: number) => percentText(value) };

  const indicators: ReportIndicator[] = [
    { key: 'production', name: 'Producción', goal: 1, inPoints: false, ...production('harvested'), format: value => quantity(value, unit) },
    { key: 'yield', name: 'Rendimiento', goal: 1, inPoints: false, ...production('yieldPerHa'), format: value => perHectare(value, unit) },
    { key: 'achievement', name: 'Cumplimiento del estimado', goal: 1, ...percentage, ...production('achievementPercent') },
    { key: 'rejection', name: 'Rechazo', goal: -1, ...percentage, ...production('rejectedPercent') },
    { key: 'incidence', name: 'Incidencia sanitaria', goal: -1, ...percentage,
      current: report.health.current.incidencePercent, previous: report.health.previous.incidencePercent,
      months: months(month => month.health.incidencePercent),
      blocks: rows(report.health.blocks, row => ({ current: row.totals.incidencePercent, previous: row.previous.incidencePercent })) },
    ...report.health.problems.map((problem): ReportIndicator => ({ key: `problem-${problem.problemCode}`, name: problem.problemName, goal: -1, ...percentage, sensitive: isQuarantine(problem.problemCode),
      current: problem.totals.incidencePercent, previous: problem.previous.incidencePercent,
      months: problem.months.map(month => ({ month: month.month, value: month.incidencePercent })), blocks: [] })),
    { key: 'tasks', name: ownTasks ? 'Mis labores completadas' : 'Labores completadas', goal: 1, ...percentage, ...work('tasks') },
    { key: 'prevention', name: 'Prevención cumplida', goal: 1, ...percentage, ...work('prevention') },
  ];
  if (!finances) return indicators;
  const money = (key: 'income' | 'expenses' | 'margin', name: string, goal: ReportIndicator['goal']): ReportIndicator => ({
    key, name, goal, inPoints: false, current: finances.totals[key], previous: finances.previousTotals[key], blocks: [],
    months: finances.months.map(month => ({ month: month.month, value: month[key] })), format: formatCop, wholeMonths: true,
    axis: value => `${number(value / 1e6, 2)} M`,
  });
  return [...indicators, money('income', 'Ingresos', 1), money('expenses', 'Gastos', 0), money('margin', 'Margen', 1)];
}

const plants = (count: number) => `${number(count)} ${count === 1 ? 'planta afectada' : 'plantas afectadas'}`;

/** The problem that grows the most, without the quarantine ones, which are always reported apart. */
function risingProblem(report: FarmReport) {
  return report.health.problems.filter(problem => !isQuarantine(problem.problemCode))
    .map(problem => ({ name: problem.problemName, current: problem.totals.incidencePercent, previous: problem.previous.incidencePercent, inPoints: true, goal: -1 as const }))
    .filter(item => indicatorReading(item) === 'worse')
    .sort((first, second) => indicatorChange(second)! - indicatorChange(first)!)[0];
}

export interface ReportNews { headline: string; good: { name: string; text: string }[]; attention: { name: string; text: string }[]; moreAttention: number }

/** What the period left, with fixed rules over the figures of the report. The most urgent goes first. */
export function reportNews(report: FarmReport, indicators: ReportIndicator[]): ReportNews {
  const { health } = report;
  const good: ReportNews['good'] = [];
  const attention: ReportNews['attention'] = [];

  for (const problem of health.problems.filter(item => isQuarantine(item.problemCode))) {
    if (problem.totals.affectedPlants > 0) {
      attention.push({ name: problem.problemName, text: `${plants(problem.totals.affectedPlants)} en el periodo. Revisa y contén este foco primero.` });
    } else if (problem.totals.inspectedPlants > 0) {
      good.push({ name: problem.problemName, text: `sin plantas afectadas en ${number(problem.totals.inspectedPlants)} inspeccionadas.` });
    }
  }
  const overdue = health.overdueVisits.length;
  if (overdue) {
    attention.push({ name: 'Visitas vencidas', text: `${number(overdue)} ${overdue === 1 ? 'pendiente' : 'pendientes'} hoy. La más antigua lleva ${number(health.overdueVisits[0].daysOverdue)} ${health.overdueVisits[0].daysOverdue === 1 ? 'día' : 'días'} de atraso.` });
  }
  const rising = risingProblem(report);
  if (rising) attention.push({ name: rising.name, text: `sube a ${percentText(rising.current)} (${indicatorChangeText(rising)}).` });
  for (const indicator of indicators.filter(item => !item.key.startsWith('problem-'))) {
    const item = { name: indicator.name, text: indicator.current == null ? '' : `${indicator.format(indicator.current)} (${indicatorChangeText(indicator)}).` };
    const reading = indicatorReading(indicator);
    if (reading === 'better') good.push(item);
    if (reading === 'worse') attention.push(item);
  }
  const uninspected = health.blocks.filter(block => block.totals.inspections === 0).length;
  if (uninspected) attention.push({ name: 'Bloques sin inspección', text: `${number(uninspected)} de ${number(health.blocks.length)} en el periodo.` });
  if (!overdue && health.current.inspections > 0) good.push({ name: 'Visitas de seguimiento', text: 'no hay visitas vencidas hoy.' });

  return { headline: headline(report, indicators.find(item => item.key === 'production'), rising?.name), good: good.slice(0, newsLimit),
    attention: attention.slice(0, newsLimit), moreAttention: Math.max(0, attention.length - newsLimit) };
}

function headline(report: FarmReport, production: ReportIndicator | undefined, rising: string | undefined) {
  if (!production?.current) return rising ? `No hay cosechas en este periodo y ${rising} aumenta` : 'No hay cosechas en este periodo';
  const value = indicatorChange(production);
  const name = report.production.units.length > 1 ? `La producción en ${unitName(mainUnit(report))}` : 'La producción';
  const ending = (rises: boolean) => rising ? ` ${rises ? 'y' : 'mientras'} ${rising} aumenta` : '';
  if (value == null) return `Se cosecharon ${production.format(production.current)}${ending(true)}`;
  if (indicatorReading(production) === 'stable') return `${name} se mantiene estable${ending(false)}`;
  return `${name} ${value > 0 ? 'sube' : 'baja'} ${number(Math.abs(value), 1)}%${ending(value < 0)}`;
}

const endsInsideMonth = (day: string) => addDays(day, 1).slice(0, 7) === day.slice(0, 7);

/** The last month ends with the period, so a sum of that month is not comparable unless it is complete. */
export function lastMonthIsPartial(until: string, { wholeMonths }: Pick<ReportIndicator, 'wholeMonths'> = {}, today = reportToday()) {
  return wholeMonths ? until.slice(0, 7) >= today.slice(0, 7) && endsInsideMonth(today) : endsInsideMonth(until);
}

export function trendReading(indicator: ReportIndicator, until: string, today = reportToday()) {
  const value = indicatorChange(indicator);
  const reading = indicatorReading(indicator);
  const first = value == null ? 'No hay datos suficientes del periodo anterior para comparar.'
    : reading === 'stable' ? `${indicator.name}: se mantiene estable frente al periodo anterior.`
      : `${indicator.name}: ${value > 0 ? 'sube' : 'baja'} ${indicatorChangeText(indicator).replace(/^[+-]/, '')} frente al periodo anterior.${
        reading === 'neutral' ? '' : reading === 'better' ? ' El cambio es favorable.' : ' El cambio es desfavorable.'}`;
  const partial = lastMonthIsPartial(until, indicator, today);
  const complete = indicator.months.filter(month => month.value != null && !(partial && month.month === until.slice(0, 7)));
  if (complete.length < 2) return `${first} Aún no hay dos meses completos con datos.`;
  const high = complete.reduce((best, month) => month.value! > best.value! ? month : best);
  const low = complete.reduce((best, month) => month.value! < best.value! ? month : best);
  if (high.value === low.value) return `${first} Los meses completos con datos tienen el mismo valor: ${indicator.format(high.value!)}.`;
  return `${first} Entre los meses completos con datos, el más alto fue ${monthName(high.month)}, con ${indicator.format(high.value!)}, y el más bajo, ${monthName(low.month)}, con ${indicator.format(low.value!)}.`;
}
