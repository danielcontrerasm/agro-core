import datasets from './harvestSynthetic.json' with { type: 'json' };
import paired from './harvestComparison.json' with { type: 'json' };
import validation from './harvestValidation.json' with { type: 'json' };

export { validation };
export type SimulatedCrop = keyof typeof datasets;
type Model = typeof datasets.Banano.model;
const HISTORY = 52;
const HORIZONS = 7;
const DAY = 86_400_000;

function addDays(isoDate: string, days: number) {
  return new Date(Date.parse(isoDate) + days * DAY).toISOString().slice(0, 10);
}

export function simulationFarms(crop: SimulatedCrop) {
  return datasets[crop].farms.map(farm => farm.id);
}

function selectedFarm(crop: SimulatedCrop, farmId: string) {
  const farm = datasets[crop].farms.find(item => item.id === farmId);
  if (!farm) throw new RangeError('Finca de simulación desconocida');
  return farm;
}

export function simulationOrigins(crop: SimulatedCrop, farmId: string) {
  const { kg } = selectedFarm(crop, farmId);
  return Array.from({ length: kg.length - HISTORY - HORIZONS + 1 }, (_, index) =>
    addDays(datasets[crop].firstMonday, (HISTORY + index) * 7 - 1));
}

// Numeric symmetric CatBoost trees. The first split sets the least significant bit.
function predict(model: Model, features: number[]) {
  const floats = features.map(Math.fround);
  let sum = 0;
  for (const tree of model.trees) {
    let leaf = 0;
    for (let depth = 0; depth < tree.features.length; depth++) {
      if (floats[tree.features[depth]] > Math.fround(tree.borders[depth])) leaf |= 1 << depth;
    }
    sum += tree.leaves[leaf];
  }
  return Math.max(0, sum * model.scale + model.bias);
}

function forecast(model: Model, history: number[], extraFeatures: number[] = []) {
  const mean = (count: number) => history.slice(-count).reduce((sum, kg) => sum + kg, 0) / count;
  const scale = Math.max(mean(13), 1);
  const recent = history.slice(-4).reverse().map(kg => kg / scale);
  return Array.from({ length: HORIZONS }, (_, index) => {
    const lastSeason = history[history.length + index - 52];
    const features = [index + 1, ...recent, mean(4) / scale, mean(8) / scale, lastSeason / scale];
    return predict(model, [...features, ...extraFeatures]) * scale;
  });
}

function forecastStart(crop: SimulatedCrop, farmId: string, historyThrough: string) {
  const originIndex = simulationOrigins(crop, farmId).indexOf(historyThrough);
  if (originIndex < 0) throw new RangeError('Fecha de simulación fuera del periodo disponible');
  return HISTORY + originIndex;
}

function score(quantities: number[], observations: number[]) {
  const absoluteError = quantities.reduce((sum, kg, i) => sum + Math.abs(kg - observations[i]), 0);
  const total = observations.reduce((sum, kg) => sum + kg, 0);
  return { mae: absoluteError / quantities.length, wapePercent: total > 0 ? absoluteError / total * 100 : null };
}

function weeklyResults(historyThrough: string, quantities: number[], observations: number[]) {
  const weeks = quantities.map((quantity, index) => ({
    weekStart: addDays(historyThrough, 7 * index + 1),
    weekEnd: addDays(historyThrough, 7 * index + 7),
    quantity,
    observed: observations[index],
  }));
  return { weeks, ...score(quantities, observations) };
}

export function simulateHarvest(crop: SimulatedCrop, farmId: string, historyThrough: string) {
  const { kg } = selectedFarm(crop, farmId);
  const start = forecastStart(crop, farmId, historyThrough);
  const quantities = forecast(datasets[crop].model, kg.slice(start - HISTORY, start));
  return weeklyResults(historyThrough, quantities, kg.slice(start, start + HORIZONS));
}

export function compareHarvest(crop: SimulatedCrop, farmId: string, historyThrough: string) {
  const start = forecastStart(crop, farmId, historyThrough);
  const { farms, v1, v2 } = paired[crop];
  const farm = farms.find(item => item.id === farmId);
  if (!farm) throw new RangeError('Finca de comparación desconocida');

  // Both regressors see identical harvests. Only V2 also sees conditions up to the cutoff.
  const history = farm.kg.slice(start - HISTORY, start);
  const recent = farm.conditions.slice(start - 4, start);
  const current = recent[3];
  const averages = current.map((_, i) => recent.reduce((sum, week) => sum + week[i], 0) / recent.length);
  const quantities = forecast(v1, history);
  const quantitiesV2 = forecast(v2, history, [...current, ...averages]);
  const observations = farm.kg.slice(start, start + HORIZONS);
  const baseline = weeklyResults(historyThrough, quantities, observations);
  const metrics = score(quantitiesV2, observations);
  const [temperature_c, rainfall_mm, soil_moisture_pct, irrigation_mm, nitrogen_kg_ha, bunch_age_weeks, disease_pct] = current;
  return {
    ...baseline,
    weeks: baseline.weeks.map((week, index) => ({ ...week, quantityV2: quantitiesV2[index] })),
    maeV2: metrics.mae,
    wapePercentV2: metrics.wapePercent,
    conditions: { temperature_c, rainfall_mm, soil_moisture_pct, irrigation_mm, nitrogen_kg_ha, bunch_age_weeks, disease_pct },
  };
}
