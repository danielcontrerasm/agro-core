import type { IrrigationSector } from './irrigation';
import dataset from './waterVarela.json' with { type: 'json' };

export type WaterInputs = {
  moisture: number;
  soilTemp: number;
  et0: number | null;
  vpd: number | null;
  rain: number | null;
  previousChange: number | null;
};

// Keep this order aligned with the LightGBM feature indices in the export.
export const waterFeatures = ['moisture', 'soilTemp', 'et0', 'vpd', 'rain', 'previousChange'] as const;
// The weekly change subtracts two four-decimal VWC readings. Correct only the
// advisory bounds, leaving the original features and tree thresholds intact.
export const trainingRanges = dataset.ranges.map((bounds, index) =>
  waterFeatures[index] === 'previousChange' ? bounds.map(value => Number(value.toFixed(4))) : bounds);

function validMoisture(value: number) {
  return Number.isFinite(value) && value >= 0 && value <= 100;
}

function expiresAt(recordedAt: number, maxAgeHours: number) {
  // Exactly maxAgeHours old is still eligible.
  return recordedAt + maxAgeHours * 3600000 + 1;
}

export function readingIssue(sector: IrrigationSector, now = Date.now()): string | null {
  const reading = sector.latest;
  if (sector.unit !== 'VWC_PERCENT') return 'Requiere humedad volumétrica';
  if (!reading || sector.condition === 'NO_DATA') return 'Sin medición utilizable';
  if (reading.sectorId !== sector.id || reading.depthCm !== sector.depthCm || reading.unit !== sector.unit)
    return 'Medición incompatible';
  if (reading.calibrationFailed) return 'Calibración fallida';
  if (!validMoisture(reading.value)) return 'Humedad inválida';
  const recordedAt = Date.parse(reading.recordedAt);
  if (!Number.isFinite(recordedAt) || !Number.isFinite(now) || recordedAt > now) return 'Fecha inválida o futura';
  if (sector.condition === 'STALE' || !Number.isFinite(sector.maxAgeHours) || now >= expiresAt(recordedAt, sector.maxAgeHours))
    return 'Medición antigua';
  return null;
}

export function nextReadingChange(sectors: IrrigationSector[], now: number): number | null {
  let next = Infinity;
  for (const sector of sectors) {
    if (!sector.latest) continue;
    const recordedAt = Date.parse(sector.latest.recordedAt);
    if (readingIssue(sector, Math.max(recordedAt, now))) continue;
    const change = recordedAt > now ? recordedAt : expiresAt(recordedAt, sector.maxAgeHours);
    next = Math.min(next, change);
  }
  return Number.isFinite(next) ? next : null;
}

export function predictMoisture(inputs: WaterInputs): number {
  if (!validMoisture(inputs.moisture)) throw new RangeError('La humedad debe estar entre 0 y 100 %.');
  if (!Number.isFinite(inputs.soilTemp) || inputs.soilTemp < -273.15)
    throw new RangeError('Revisa la temperatura del suelo en °C.');
  for (const value of [inputs.et0, inputs.vpd, inputs.rain]) {
    if (value !== null && (!Number.isFinite(value) || value < 0))
      throw new RangeError('La ET₀, el déficit de presión y la lluvia deben ser cero o mayores.');
  }
  if (inputs.previousChange !== null && (!Number.isFinite(inputs.previousChange) || !validMoisture(inputs.moisture - inputs.previousChange)))
    throw new RangeError('El cambio indicado implica una humedad anterior fuera de 0 a 100 %.');

  const features = waterFeatures.map(key => inputs[key]);
  let change = 0;
  for (const tree of dataset.trees) {
    let node = tree[0];
    while (node.length > 1) {
      const [index, threshold, left, right, missing] = node;
      const value = features[index];
      node = tree[value === null ? missing : value <= threshold ? left : right];
    }
    change += node[0];
  }
  const estimate = inputs.moisture + change;
  if (!validMoisture(estimate)) throw new RangeError('La estimación queda fuera de 0 a 100 %. Revisa las condiciones.');
  return estimate;
}

function evaluateTrial({ node, week, features, observed }: typeof dataset.rows[number]) {
  const [moisture, soilTemp, et0, vpd, rain, previousChange] = features;
  if (moisture == null || soilTemp == null) throw new Error('Datos del ensayo incompletos.');
  const inputs = { moisture, soilTemp, et0, vpd, rain, previousChange };
  const targetWeek = new Date(Date.parse(week) + 7 * 86400000).toISOString().slice(0, 10);
  return { node, week, targetWeek, inputs, observed, predicted: predictMoisture(inputs) };
}

const trials = dataset.rows.map(evaluateTrial).sort((a, b) => a.week.localeCompare(b.week));
export const waterNodes = [...new Set(trials.map(row => row.node))].sort((a, b) => Number(a) - Number(b));

export function trialWeeks(node: string) {
  return trials.filter(row => row.node === node).map(row => row.week);
}

export function simulateTrial(node: string, week: string) {
  const selected = trials.find(row => row.node === node && row.week === week);
  if (!selected) throw new RangeError('Selecciona un nodo y una semana disponibles en el ensayo.');
  const history = trials.filter(row => row.node === node && row.targetWeek <= week)
    .map(row => ({ week: row.targetWeek, predicted: row.predicted, observed: row.observed, baseline: row.inputs.moisture }));
  return { ...selected, inputs: { ...selected.inputs }, history };
}

function meanError(errors: number[], squared: boolean) {
  const mean = errors.reduce((sum, error) => sum + (squared ? error ** 2 : Math.abs(error)), 0) / errors.length;
  return squared ? Math.sqrt(mean) : mean;
}

const errors = trials.map(row => row.predicted - row.observed);
const baselineErrors = trials.map(row => row.inputs.moisture - row.observed);
export const trialSummary = {
  count: trials.length, nodes: waterNodes.length,
  mae: meanError(errors, false), baselineMae: meanError(baselineErrors, false),
  rmse: meanError(errors, true), baselineRmse: meanError(baselineErrors, true),
};
