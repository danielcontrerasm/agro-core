import { farmDay } from './farm-business-date.ts';

export const productionUnits = [
  { value: 'kg', label: 'Kilogramos (kg)' },
  { value: 't', label: 'Toneladas (t)' },
  { value: 'g', label: 'Gramos (g)' },
  { value: 'lb', label: 'Libras (lb)' },
  { value: 'cajas', label: 'Cajas' },
  { value: 'racimos', label: 'Racimos' },
  { value: 'unidades', label: 'Unidades' },
] as const;

export const qualityGrades = [
  { value: 'PREMIUM', label: 'Premium' },
  { value: 'A', label: 'Grado A' },
  { value: 'B', label: 'Grado B' },
  { value: 'C', label: 'Grado C' },
  { value: 'REJECTED', label: 'Rechazado' },
] as const;

export type ProductionUnit = typeof productionUnits[number]['value'];
export type QualityGrade = typeof qualityGrades[number]['value'];

export type HarvestForecast = {
  farmId: number;
  crop: string;
  yieldUnit: ProductionUnit;
  historyThrough: string;
  consecutiveWeeks: number;
  requiredWeeks: number;
  recentWeeklyAverage?: number | null;
  weeks: {
    weekStart: string;
    weekEnd: string;
    quantity: number;
    method: 'MOVING_AVERAGE' | 'LAST_WEEK' | 'SEASONAL_AVERAGE' | 'KNN';
    mae: number | null;
    validationWeeks: number;
  }[];
};

export type HarvestSeries = Pick<HarvestForecast, 'crop' | 'yieldUnit'>;

const forecastCropNames = { Banano: ['banana', 'banano'], Plátano: ['plantain', 'platano', 'plátano'] };
export const forecastCrops = Object.keys(forecastCropNames);

/** The crop and unit combinations that Harvest AI can project, in the order of the records. */
export function findHarvestSeries(records: Pick<ProductionRecord, 'crop' | 'yieldUnit'>[]): HarvestSeries[] {
  const series = new Map<string, HarvestSeries>();
  for (const { crop: name, yieldUnit } of records) {
    const normalized = name?.trim().toLowerCase() ?? '';
    const crop = Object.entries(forecastCropNames).find(([, aliases]) => aliases.includes(normalized))?.[0];
    if (crop && productionUnits.some(unit => unit.value === yieldUnit)) series.set(`${crop}:${yieldUnit}`, { crop, yieldUnit });
  }
  return [...series.values()];
}

export type ProductionRecord = {
  id: number;
  recordType: 'HARVEST';
  fieldId?: number;
  blockId?: number;
  rowId?: number;
  field?: { id: number; name?: string };
  block?: { id: number; code?: string; field?: { id: number } };
  row?: { id: number; rowCode?: string; block?: { id: number; field?: { id: number } } };
  cropCycleId?: number;
  recordedAt: string;
  crop?: string;
  variety?: string;
  plantingDate?: string;
  growthStage?: string;
  expectedHarvestDate?: string;
  actualHarvestDate?: string;
  harvestedAreaHa?: number;
  estimatedYield?: number;
  harvestedQuantity: number;
  yieldUnit: ProductionUnit;
  qualityGrade: QualityGrade;
  rejectedQuantity?: number;
  rejectedReason?: string;
  notes?: string;
  version?: number;
  /** Only in the demonstration. The connected farm reads them from the API. */
  corrections?: HarvestCorrection[];
};

const correctedFields = ['fieldId', 'blockId', 'rowId', 'cropCycleId', 'recordedAt', 'actualHarvestDate', 'expectedHarvestDate',
  'plantingDate', 'growthStage', 'crop', 'variety', 'harvestedAreaHa', 'estimatedYield', 'harvestedQuantity', 'yieldUnit',
  'qualityGrade', 'rejectedQuantity', 'rejectedReason', 'notes'] as const;

export type HarvestSnapshot = { [Field in typeof correctedFields[number]]?: ProductionRecord[Field] | null };

export type HarvestCorrection = {
  version: number;
  correctedAt: string;
  correctedByUserId: number;
  correctedByName: string;
  reason: string | null;
  before: HarvestSnapshot;
  after: HarvestSnapshot;
};

export function changedHarvestFields(before: HarvestSnapshot, after: HarvestSnapshot) {
  return correctedFields.filter(field => (before[field] ?? null) !== (after[field] ?? null));
}

/** Adds the correction that the server would store. Saving the same values leaves none. */
export function withDemoCorrection(before: ProductionRecord, after: ProductionRecord, reason: string,
  author: { id: number; name: string }): ProductionRecord {
  const corrections = before.corrections ?? [];
  if (!changedHarvestFields(before, after).length) return { ...after, corrections };
  const snapshot = (record: ProductionRecord): HarvestSnapshot => Object.fromEntries(correctedFields.map(field => [field, record[field]]));
  return { ...after, corrections: [{
    version: corrections.length + 1, correctedAt: new Date().toISOString(), correctedByUserId: author.id, correctedByName: author.name,
    reason, before: snapshot(before), after: snapshot(after),
  }, ...corrections] };
}

export const productionKey = 'production-v1';

export const demoProduction = (): ProductionRecord[] => [{
  id: 1,
  recordType: 'HARVEST',
  fieldId: 1,
  blockId: 1,
  cropCycleId: 1,
  recordedAt: `${farmDay()}T06:00:00Z`,
  crop: 'Banano',
  variety: 'Cavendish',
  growthStage: 'HARVEST',
  expectedHarvestDate: '2027-01-15',
  actualHarvestDate: farmDay(),
  harvestedAreaHa: 2.4,
  estimatedYield: 1240,
  harvestedQuantity: 1180,
  yieldUnit: 'kg',
  qualityGrade: 'A',
  rejectedQuantity: 60,
  rejectedReason: 'Fruta fuera de especificación comercial',
  notes: 'Registro estructurado de demostración.',
}];

export function readProductionDemo(): ProductionRecord[] {
  try {
    const saved = localStorage.getItem(`agrovision.${productionKey}.v1`);
    return saved ? JSON.parse(saved) : demoProduction();
  } catch {
    return demoProduction();
  }
}

export function saveProductionDemo(records: ProductionRecord[]) {
  try { localStorage.setItem(`agrovision.${productionKey}.v1`, JSON.stringify(records)); return true; }
  catch { return false; }
}
