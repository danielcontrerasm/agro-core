import dataset from './sigatokaSynthetic.json' with { type: 'json' };

export type Scenario = keyof typeof dataset.scenarios;
export type SigatokaCrop = keyof typeof dataset.scenarios.weather;
export type Selection = { scenario: Scenario; crop: SigatokaCrop; farmId: string; closedOn: string };
export type Visit = { inspected: number; affected: number; incidence: number };
export type BlockStatus = 'REACHES' | 'NEAR' | 'BELOW' | 'NO_ESTIMATE';

type FarmData = {
  id: string;
  climate: (number[] | null)[];
  blocks: { code: string; visits: (number[] | null)[]; thresholds: number[]; v1: (number | null)[]; v2: (number | null)[] }[];
};

const WEEK = 7 * 86_400_000;
const EVALUATIONS = 7;
const CLIMATE_WEEKS = 4;
const MAX_VISIT_AGE = 2;

const isoDate = (time: number) => new Date(time).toISOString().slice(0, 10);
const weekStart = (index: number) => isoDate(Date.parse(dataset.firstMonday) + index * WEEK);
const sunday = (index: number) => isoDate(Date.parse(dataset.firstMonday) + (index + 1) * WEEK - 86_400_000);

export const evaluatedSlots = dataset.slots;

export function simulationSummary(scenario: Scenario, crop: SigatokaCrop) {
  return dataset.scenarios[scenario][crop].summary;
}

export function simulationFarms(scenario: Scenario, crop: SigatokaCrop) {
  return dataset.scenarios[scenario][crop].farms.map(farm => farm.id);
}

function selectFarm(scenario: Scenario, crop: SigatokaCrop, farmId: string) {
  const farm = (dataset.scenarios[scenario][crop].farms as FarmData[]).find(item => item.id === farmId);
  if (!farm) throw new RangeError('Finca de simulación desconocida');
  return farm;
}

/** Sundays with seven past evaluations and one later week to reveal. */
export function simulationCloses(scenario: Scenario, crop: SigatokaCrop, farmId: string) {
  const { climate } = selectFarm(scenario, crop, farmId);
  const first = dataset.historyWeeks - 1;
  return Array.from({ length: climate.length - 1 - first }, (_, index) => sunday(first + index));
}

function selectWeek({ scenario, crop, farmId, closedOn }: Selection) {
  const position = simulationCloses(scenario, crop, farmId).indexOf(closedOn);
  if (position < 0) throw new RangeError('Fecha de cierre fuera del periodo disponible');
  return { farm: selectFarm(scenario, crop, farmId), closed: dataset.historyWeeks - 1 + position };
}

function selectBlock(farm: FarmData, code: string) {
  const block = farm.blocks.find(item => item.code === code);
  if (!block) throw new RangeError('Bloque de simulación desconocido');
  return block;
}

function readVisit(row: number[] | null): Visit | null {
  return row && { inspected: row[0], affected: row[1], incidence: 100 * row[1] / row[0] };
}

/** 95 % Wilson interval. A sample of 50 plants leaves several points of doubt. */
export function samplingInterval({ inspected, affected }: Visit) {
  const z = 1.96;
  const share = affected / inspected;
  const denominator = 1 + z * z / inspected;
  const center = (share + z * z / (2 * inspected)) / denominator;
  const half = z / denominator * Math.sqrt(share * (1 - share) / inspected + z * z / (4 * inspected * inspected));
  return { low: 100 * Math.max(0, center - half), high: 100 * Math.min(1, center + half) };
}

/** Uses only what was known at Sunday's close. The coming visit is available through revealVisit. */
export function prioritizeBlocks(selection: Selection) {
  const { farm, closed } = selectWeek(selection);
  const typicalError = simulationSummary(selection.scenario, selection.crop).mae.v2;
  const blocks = farm.blocks.map(block => {
    const v1 = block.v1[closed + 1];
    const v2 = block.v2[closed + 1];
    const estimate = v2 ?? v1;
    const threshold = block.thresholds[closed];
    const margin = estimate == null ? null : estimate - threshold;
    const status: BlockStatus = margin == null ? 'NO_ESTIMATE'
      : Math.abs(margin) < typicalError ? 'NEAR' : margin > 0 ? 'REACHES' : 'BELOW';
    const history = block.visits.slice(0, closed + 1)
      .map((row, index) => ({ week: weekStart(index), age: closed + 1 - index, visit: readVisit(row) }))
      .reverse();
    const last = history.find(item => item.visit);
    return {
      code: block.code, v1, v2, estimate, threshold, margin, status,
      weatherMissing: estimate != null && v2 == null,
      staleVisit: !last || last.age > MAX_VISIT_AGE,
      lastVisit: last?.visit ?? null, lastVisitAge: last?.age ?? Infinity, history: history.slice(0, 8),
    };
  });
  // Blocks without an estimate stay visible at the end, in calendar order.
  blocks.sort((first, second) => Number(first.margin == null) - Number(second.margin == null)
    || (second.margin ?? 0) - (first.margin ?? 0)
    || second.lastVisitAge - first.lastVisitAge || first.code.localeCompare(second.code));
  const recent = farm.climate.slice(closed + 1 - CLIMATE_WEEKS, closed + 1);
  return { weekStart: weekStart(closed + 1), weekEnd: sunday(closed + 1), blocks, climate: summarizeClimate(recent) };
}

function summarizeClimate(weeks: (number[] | null)[]) {
  const complete = weeks.filter(week => week != null);
  if (complete.length < CLIMATE_WEEKS) return null;
  const total = (index: number) => complete.reduce((sum, week) => sum + week[index], 0);
  const [rainfall, temperature, humidity] = complete[CLIMATE_WEEKS - 1];
  return {
    week: { rainfall, temperature, humidity },
    fourWeeks: { rainfall: total(0), temperature: total(1) / CLIMATE_WEEKS, humidity: total(2) / CLIMATE_WEEKS },
  };
}

export type PrioritizedBlock = ReturnType<typeof prioritizeBlocks>['blocks'][number];
export type ClimateSummary = ReturnType<typeof summarizeClimate>;

export function revealVisit(selection: Selection, code: string) {
  const { farm, closed } = selectWeek(selection);
  return readVisit(selectBlock(farm, code).visits[closed + 1]);
}

/** Seven weeks already observed at the close. Each estimate was issued one week before its visit. */
export function pastEvaluations(selection: Selection, code: string) {
  const { farm, closed } = selectWeek(selection);
  const block = selectBlock(farm, code);
  const weeks = Array.from({ length: EVALUATIONS }, (_, position) => {
    const target = closed - EVALUATIONS + 1 + position;
    const visit = readVisit(block.visits[target]);
    const previous = block.visits.slice(0, target).reverse().find(row => row != null) ?? null;
    return {
      week: weekStart(target), v1: block.v1[target], v2: block.v2[target], last: readVisit(previous)?.incidence ?? null,
      observed: visit?.incidence ?? null, threshold: block.thresholds[target - 1],
    };
  });
  // Every method is scored on the same rows.
  const scored = weeks.filter(week => week.observed != null && week.v1 != null && week.v2 != null && week.last != null);
  const mae = (method: 'v1' | 'v2' | 'last') => scored.length
    ? scored.reduce((sum, week) => sum + Math.abs(week[method]! - week.observed!), 0) / scored.length : null;
  return { weeks, scored: scored.length, mae: { v1: mae('v1'), v2: mae('v2'), last: mae('last') } };
}
