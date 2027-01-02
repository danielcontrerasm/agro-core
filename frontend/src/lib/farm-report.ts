import { farmDateTimeInput } from './farm-business-date.ts';
import { harvestDay, harvestUnit } from './harvest-totals.ts';
import { pendingInspectionVisits, visitDueDate, type Inspection, type SanitaryProblem } from './inspections.ts';
import type { IrrigationData } from './irrigation.ts';
import type { ProductionRecord } from './production.ts';
import type { FinanceCategory, FinanceEntryData } from './costs.ts';
import type { PreventiveAssignment } from './preventive.ts';
import type { Block, FarmData, FieldEvent, Task } from './types.ts';

export interface ReportFilters { from: string; until: string; fieldId: number; blockId: number }
export interface ReportActivity { harvests: number; irrigations: number; fertilizerApplications: number; inspections: number }
export interface ProductionTotals {
  records: number; harvested: number; estimated: number; rejected: number;
  achievementPercent: number | null; rejectedPercent: number | null; yieldPerHa: number | null;
}
export interface HealthTotals {
  inspections: number; discarded: number; confirmed: number; inspectedPlants: number; affectedPlants: number;
  incidencePercent: number | null; averageSeverityPercent: number | null;
}
export interface UnitProduction { unit: string | null; current: ProductionTotals; previous: ProductionTotals }
export interface BlockProduction {
  blockId: number | null; blockCode: string | null; fieldName: string | null; areaHa: number | null;
  unit: string | null; totals: ProductionTotals; previous: ProductionTotals;
}
export interface MonthIncidence { month: string; inspectedPlants: number; affectedPlants: number; incidencePercent: number | null }
export interface WorkTotals {
  scheduled: number; completed: number; started: number; pending: number; blocked: number; completedPercent: number | null;
}
export interface WorkReport {
  current: WorkTotals; previous: WorkTotals;
  blocks: { blockId: number; blockCode: string; fieldName: string; totals: WorkTotals; previous: WorkTotals }[];
}
export interface ReportMonth {
  month: string; records: number; production: { unit: string | null; harvested: number; totals: ProductionTotals }[];
  health: HealthTotals; tasks: WorkTotals; prevention: WorkTotals;
}
export interface FarmReport {
  farmId: number; from: string; until: string; previousFrom: string; previousUntil: string;
  activity: ReportActivity; previousActivity: ReportActivity;
  water: { appliedVolumeM3: number; previousAppliedVolumeM3: number };
  production: {
    units: UnitProduction[]; blocks: BlockProduction[];
    quality: { grade: string | null; unit: string | null; records: number; harvested: number }[];
  };
  health: {
    current: HealthTotals; previous: HealthTotals;
    problems: {
      problemCode: string; problemName: string; category: SanitaryProblem['category'];
      totals: HealthTotals; previous: HealthTotals; months: MonthIncidence[];
    }[];
    blocks: { blockId: number; blockCode: string; fieldName: string; totals: HealthTotals; previous: HealthTotals; months: MonthIncidence[] }[];
    overdueVisits: { inspectionId: number; blockId: number; blockCode: string; problemName: string; dueDate: string; daysOverdue: number }[];
  };
  months: ReportMonth[]; tasks: WorkReport; prevention: WorkReport;
}

interface FinanceTotals { expenses: number; income: number; margin: number; entryCount: number }
export interface FinanceReport {
  farmId: number; from: string; until: string; currency: 'COP';
  totals: FinanceTotals; previousTotals: FinanceTotals; unassignedTotals: FinanceTotals;
  expensesByCategory: { category: FinanceCategory; amount: number }[];
  blockMargins: { blockId: number; blockCode: string; fieldName: string; expenses: number; income: number; margin: number }[];
  months: { month: string; expenses: number; income: number; margin: number; budget: number | null }[];
}

const day = 86_400_000;
export const trendMonths = 12;
const sum = (values: number[]) => values.reduce((total, value) => total + value, 0);
const percent = (part: number, total: number) => total === 0 ? null : part * 100 / total;
const daysBetween = (from: string, until: string) => Math.round((Date.parse(until) - Date.parse(from)) / day);
const businessDateOf = (instant: string) => farmDateTimeInput(new Date(instant)).slice(0, 10);

export function addDays(date: string, days: number) {
  return new Date(Date.parse(date) + days * day).toISOString().slice(0, 10);
}

export function addMonths(month: string, months: number) {
  const [year, value] = month.split('-').map(Number);
  return new Date(Date.UTC(year, value - 1 + months, 1)).toISOString().slice(0, 7);
}

function monthsBetween(first: string, last: string) {
  const months = [];
  for (let month = first; month <= last; month = addMonths(month, 1)) months.push(month);
  return months;
}

export const reportToday = () => farmDateTimeInput().slice(0, 10);

export function periodError(from: string, until: string) {
  if (!from || !until) return 'Selecciona la fecha inicial y la final.';
  if (from > until) return 'La fecha final debe ser igual o posterior a la inicial.';
  if (daysBetween(from, until) > 366) return 'El periodo no puede superar 366 días.';
  return '';
}

export function previousPeriod(from: string, until: string) {
  return { from: addDays(from, -daysBetween(from, until) - 1), until: addDays(from, -1) };
}

/** The change as a percentage of the previous value, or null when there is nothing to compare with. */
export function change(current: number | null, previous: number | null) {
  return current == null || !previous ? null : (current - previous) * 100 / Math.abs(previous);
}

export function reportQuery(farmId: number, { from, until, fieldId, blockId }: ReportFilters) {
  const query = new URLSearchParams({ farmId: String(farmId), from, until });
  if (fieldId) query.set('fieldId', String(fieldId));
  if (blockId) query.set('blockId', String(blockId));
  return query.toString();
}

export function blocksInScope(blocks: Block[], { fieldId, blockId }: Pick<ReportFilters, 'fieldId' | 'blockId'>) {
  return blocks.filter(block => (!fieldId || block.field.id === fieldId) && (!blockId || block.id === blockId));
}

type Harvest = {
  date: string; blockId: number | null; fieldName: string | null; unit: string | null;
  harvested: number; estimated: number; rejected: number; grade: string | null;
};

function compareUnits(first: string | null, second: string | null) {
  const order = (unit: string | null) => unit === 'kg' ? '0' : unit == null ? '2' : `1${unit}`;
  return order(first).localeCompare(order(second));
}

function productionTotals(harvests: Harvest[], blocks: Map<number, Block>): ProductionTotals {
  const located = harvests.filter(row => row.blockId != null && (blocks.get(row.blockId)?.areaHa ?? 0) > 0);
  const area = sum([...new Set(located.map(row => row.blockId!))].map(id => blocks.get(id)!.areaHa!));
  const harvested = sum(harvests.map(row => row.harvested));
  const estimated = sum(harvests.map(row => row.estimated));
  const rejected = sum(harvests.map(row => row.rejected));
  const cutWithEstimate = sum(harvests.filter(row => row.estimated > 0).map(row => row.harvested + row.rejected));
  return {
    records: harvests.length, harvested, estimated, rejected,
    achievementPercent: percent(cutWithEstimate, estimated), rejectedPercent: percent(rejected, harvested + rejected),
    yieldPerHa: area ? sum(located.map(row => row.harvested)) / area : null,
  };
}

function healthTotals(visits: Inspection[]): HealthTotals {
  const assessed = visits.filter(visit => visit.assessmentStatus !== 'DISCARDED');
  const inspectedPlants = sum(assessed.map(visit => visit.inspectedPlants));
  const affectedPlants = sum(assessed.map(visit => visit.affectedPlants));
  return {
    inspections: visits.length, discarded: visits.length - assessed.length,
    confirmed: assessed.filter(visit => visit.assessmentStatus === 'CONFIRMED').length, inspectedPlants, affectedPlants,
    incidencePercent: percent(affectedPlants, inspectedPlants),
    averageSeverityPercent: assessed.length ? sum(assessed.map(visit => visit.severityPercent)) / assessed.length : null,
  };
}

type WorkRecord = { date: string; blockId?: number; status: string };

function workTotals(rows: WorkRecord[]): WorkTotals {
  const count = (...statuses: string[]) => rows.filter(row => statuses.includes(row.status)).length;
  const completed = count('completed', 'COMPLETED');
  return {
    scheduled: rows.length, completed, started: count('progress', 'review', 'IN_PROGRESS'), pending: count('pending', 'PLANNED'),
    blocked: count('blocked'), completedPercent: percent(completed, rows.length),
  };
}

function groupBy<T>(rows: T[], key: (row: T) => string) {
  const groups = new Map<string, T[]>();
  for (const row of rows) groups.set(key(row), [...groups.get(key(row)) ?? [], row]);
  return [...groups.values()];
}

export interface DemoRecords {
  data: FarmData; harvests: ProductionRecord[]; inspections: Inspection[]; problems: SanitaryProblem[]; irrigation: IrrigationData;
  tasks: Task[]; prevention: PreventiveAssignment[];
}

/** Local counterpart of the server report, for the demonstration records kept in the browser. */
export function demoFarmReport({ data, harvests, inspections, problems, irrigation, tasks, prevention }: DemoRecords, filters: ReportFilters,
  today = reportToday()): FarmReport {
  const { from, until, fieldId, blockId } = filters;
  const previous = previousPeriod(from, until);
  const blocks = new Map(blocksInScope(data.blocks, filters).map(block => [block.id, block]));
  const inPeriod = (date: string) => date >= from && date <= until;
  const inPrevious = (date: string) => date >= previous.from && date <= previous.until;

  const cuts = harvests.flatMap((record): Harvest[] => {
    const id = record.blockId ?? data.rows.find(row => row.id === record.rowId)?.block.id ?? null;
    const block = id == null ? undefined : data.blocks.find(item => item.id === id);
    const field = block?.field ?? data.fields.find(item => item.id === record.fieldId);
    if (!field || (fieldId && field.id !== fieldId) || (blockId && id !== blockId)) return [];
    const { unit, factor } = harvestUnit(record.yieldUnit);
    return [{
      date: harvestDay(record), blockId: id, fieldName: field.name,
      unit, harvested: (record.harvestedQuantity ?? 0) * factor,
      estimated: (record.estimatedYield ?? 0) * factor, rejected: (record.rejectedQuantity ?? 0) * factor, grade: record.qualityGrade ?? null,
    }];
  });
  const current = cuts.filter(row => inPeriod(row.date));
  const former = cuts.filter(row => inPrevious(row.date));
  const units = [...new Set([...current, ...former].map(row => row.unit))].sort(compareUnits);

  const scopedInspections = inspections.filter(visit => blocks.has(visit.blockId));
  const visits = scopedInspections.filter(visit => !visit.canceledAt);
  const visitsWhere = (rows: Inspection[], includes: (date: string) => boolean) => rows.filter(visit => includes(businessDateOf(visit.inspectedAt)));
  const currentVisits = visitsWhere(visits, inPeriod);
  const pending = pendingInspectionVisits(scopedInspections, problems);

  const events = data.events.filter(event => blocks.has((event.block ?? event.row?.block)?.id ?? 0));
  const eventDates = (type: FieldEvent['eventType']) => events.filter(event => event.eventType === type).map(event => businessDateOf(event.occurredAt));
  const dates = {
    harvests: [...cuts.map(row => row.date), ...eventDates('HARVEST_EVENT')],
    irrigations: eventDates('IRRIGATION_EVENT'),
    fertilizerApplications: eventDates('FERTILIZER_APPLICATION'),
    inspections: [...visits.map(visit => businessDateOf(visit.inspectedAt)), ...eventDates('SCOUTING_OBSERVATION')],
  };
  const activity = (includes: (date: string) => boolean): ReportActivity => ({
    harvests: dates.harvests.filter(includes).length, irrigations: dates.irrigations.filter(includes).length,
    fertilizerApplications: dates.fertilizerApplications.filter(includes).length, inspections: dates.inspections.filter(includes).length,
  });
  const recordDates = [...cuts.map(row => row.date), ...visits.map(visit => businessDateOf(visit.inspectedAt)), ...events.map(event => businessDateOf(event.occurredAt))]
    .filter(date => date <= until);

  const sectorIds = new Set(irrigation.sectors.filter(sector => blocks.has(sector.blockId)).map(sector => sector.id));
  const planIds = new Set(irrigation.plans.filter(plan => sectorIds.has(plan.sectorId)).map(plan => plan.id));
  const appliedWater = (includes: (date: string) => boolean) => sum(irrigation.executions
    .filter(execution => planIds.has(execution.planId) && includes(businessDateOf(execution.startedAt))).map(execution => execution.volumeM3));
  const lastMonth = until.slice(0, 7);
  const months = monthsBetween(addMonths(lastMonth, 1 - trendMonths), lastMonth);
  const inMonth = (month: string) => (date: string) => date.startsWith(month) && date <= until;
  const monthlyIncidence = (rows: Inspection[]) => months.map((month): MonthIncidence => {
    const { inspectedPlants, affectedPlants, incidencePercent } = healthTotals(visitsWhere(rows, inMonth(month)));
    return { month, inspectedPlants, affectedPlants, incidencePercent };
  });
  const historyVisits = visitsWhere(visits, date => date <= until && (date >= months[0] || date >= previous.from));

  const scheduledTasks: WorkRecord[] = tasks.filter(task => !task.canceled && !task.fertilizationCanceled
    && (task.inspectionWorkActive !== false || task.status === 'completed')
    && (blockId ? task.blockId === blockId : task.blockId != null ? blocks.has(task.blockId)
      : data.fields.some(field => field.id === task.fieldId && (!fieldId || field.id === fieldId))));
  const measures: WorkRecord[] = prevention.filter(item => blocks.has(item.blockId))
    .map(item => ({ date: item.scheduledFor, blockId: item.blockId, status: item.status }));
  const workWhere = (rows: WorkRecord[], includes: (date: string) => boolean) => workTotals(rows.filter(row => includes(row.date)));
  const work = (rows: WorkRecord[]): WorkReport => ({
    current: workWhere(rows, inPeriod), previous: workWhere(rows, inPrevious),
    blocks: [...blocks.values()].map(block => {
      const ofBlock = rows.filter(row => row.blockId === block.id);
      return { blockId: block.id, blockCode: block.code, fieldName: block.field.name, totals: workWhere(ofBlock, inPeriod), previous: workWhere(ofBlock, inPrevious) };
    }),
  });

  return {
    farmId: data.farms[0]?.id ?? 0, from, until, previousFrom: previous.from, previousUntil: previous.until,
    activity: activity(inPeriod), previousActivity: activity(inPrevious),
    water: { appliedVolumeM3: appliedWater(inPeriod), previousAppliedVolumeM3: appliedWater(inPrevious) },
    production: {
      units: units.map(unit => ({
        unit, current: productionTotals(current.filter(row => row.unit === unit), blocks),
        previous: productionTotals(former.filter(row => row.unit === unit), blocks),
      })),
      blocks: groupBy([...current, ...former], row => JSON.stringify([row.blockId, row.fieldName, row.unit])).map(rows => {
        const block = blocks.get(rows[0].blockId ?? 0);
        return { blockId: rows[0].blockId, blockCode: block?.code ?? null, fieldName: rows[0].fieldName, areaHa: block?.areaHa ?? null,
          unit: rows[0].unit, totals: productionTotals(rows.filter(row => inPeriod(row.date)), blocks),
          previous: productionTotals(rows.filter(row => inPrevious(row.date)), blocks) };
      }).sort((first, second) => compareUnits(first.unit, second.unit) || second.totals.harvested - first.totals.harvested),
      quality: groupBy(current, row => JSON.stringify([row.unit, row.grade])).map(rows => ({
        grade: rows[0].grade, unit: rows[0].unit, records: rows.length, harvested: sum(rows.map(row => row.harvested)),
      })).sort((first, second) => compareUnits(first.unit, second.unit) || second.harvested - first.harvested),
    },
    health: {
      current: healthTotals(currentVisits),
      previous: healthTotals(visitsWhere(visits, inPrevious)),
      problems: groupBy(historyVisits, visit => visit.problemCode)
        .map(rows => ({ problemCode: rows[0].problemCode, problemName: rows[0].problemName,
          category: problems.find(problem => problem.code === rows[0].problemCode)?.category ?? 'DISEASE',
          totals: healthTotals(visitsWhere(rows, inPeriod)), previous: healthTotals(visitsWhere(rows, inPrevious)), months: monthlyIncidence(rows) }))
        .sort((first, second) => (second.totals.incidencePercent ?? -1) - (first.totals.incidencePercent ?? -1)
          || first.problemName.localeCompare(second.problemName, 'es')),
      blocks: [...blocks.values()].map(block => {
        const ofBlock = visits.filter(visit => visit.blockId === block.id);
        return { blockId: block.id, blockCode: block.code, fieldName: block.field.name, totals: healthTotals(visitsWhere(ofBlock, inPeriod)),
          previous: healthTotals(visitsWhere(ofBlock, inPrevious)), months: monthlyIncidence(ofBlock) };
      }),
      overdueVisits: scopedInspections.filter(visit => pending.has(visit.id) && visitDueDate(visit) < today)
        .sort((first, second) => visitDueDate(first).localeCompare(visitDueDate(second)) || first.id - second.id)
        .map(visit => ({ inspectionId: visit.id, blockId: visit.blockId, blockCode: blocks.get(visit.blockId)!.code,
          problemName: visit.problemName, dueDate: visitDueDate(visit), daysOverdue: daysBetween(visitDueDate(visit), today) })),
    },
    tasks: work(scheduledTasks), prevention: work(measures),
    months: months.map(month => {
      const rows = cuts.filter(row => inMonth(month)(row.date));
      return { month, records: recordDates.filter(date => date.startsWith(month)).length,
        production: [...new Set(rows.map(row => row.unit))].sort(compareUnits)
          .map(unit => {
            const totals = productionTotals(rows.filter(row => row.unit === unit), blocks);
            return { unit, harvested: totals.harvested, totals };
          }),
        health: healthTotals(visitsWhere(visits, inMonth(month))), tasks: workWhere(scheduledTasks, inMonth(month)),
        prevention: workWhere(measures, inMonth(month)) };
    }),
  };
}

const demoBudget = 14_000_000;

function demoFinanceEntries(blocks: Block[], today: string): FinanceEntryData[] {
  return [0, -1, -2].flatMap(offset => {
    const entryDate = addDays(today, offset * 30 - 1);
    const entry = (type: FinanceEntryData['type'], category: FinanceCategory, amount: number, blockId?: number): FinanceEntryData =>
      ({ entryDate, type, category, amount: amount + offset * 100_000, description: 'Movimiento de demostración', blockId });
    return [
      ...blocks.slice(0, 3).flatMap((block, index) => [
        entry('EXPENSE', 'FERTILIZERS', 1_900_000 - index * 300_000, block.id),
        entry('EXPENSE', 'LABOR', 1_500_000 - index * 200_000, block.id),
        entry('INCOME', 'CROP_SALE', 6_200_000 - index * 1_400_000, block.id),
      ]),
      entry('EXPENSE', 'IRRIGATION_ENERGY', 900_000),
    ];
  });
}

export function demoFinanceReport(farmId: number, blocks: Block[], filters: ReportFilters, today = reportToday()): FinanceReport {
  const { from, until } = filters;
  const previous = previousPeriod(from, until);
  const wholeFarm = !filters.fieldId && !filters.blockId;
  const scope = new Set(blocksInScope(blocks, filters).map(block => block.id));
  const entries = demoFinanceEntries(blocks, today).filter(entry => wholeFarm || (entry.blockId != null && scope.has(entry.blockId)));
  const current = entries.filter(entry => entry.entryDate >= from && entry.entryDate <= until);
  const totals = (rows: FinanceEntryData[]): FinanceTotals => {
    const expenses = sum(rows.filter(row => row.type === 'EXPENSE').map(row => row.amount));
    const income = sum(rows.filter(row => row.type === 'INCOME').map(row => row.amount));
    return { expenses, income, margin: income - expenses, entryCount: rows.length };
  };
  return {
    farmId, from, until, currency: 'COP', totals: totals(current),
    previousTotals: totals(entries.filter(entry => entry.entryDate >= previous.from && entry.entryDate <= previous.until)),
    unassignedTotals: totals(current.filter(entry => entry.blockId == null)),
    expensesByCategory: groupBy(current.filter(entry => entry.type === 'EXPENSE'), entry => entry.category)
      .map(rows => ({ category: rows[0].category, amount: sum(rows.map(row => row.amount)) })),
    blockMargins: groupBy(current.filter(entry => entry.blockId != null), entry => String(entry.blockId)).map(rows => {
      const block = blocks.find(item => item.id === rows[0].blockId)!;
      const { expenses, income, margin } = totals(rows);
      return { blockId: block.id, blockCode: block.code, fieldName: block.field.name, expenses, income, margin };
    }),
    months: monthsBetween(from.slice(0, 7), until.slice(0, 7)).map(month => {
      const rows = entries.filter(entry => entry.entryDate.startsWith(month));
      const { expenses, income, margin } = totals(rows);
      return { month, expenses, income, margin, budget: wholeFarm && rows.length ? demoBudget : null };
    }),
  };
}
