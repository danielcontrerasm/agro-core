import { farmDay } from './farm-business-date.ts';
import { number } from './domain.ts';

const kgByUnit: Record<string, number> = { g: 0.001, kg: 1, t: 1000, lb: 0.45359237 };

interface HarvestRecord {
  actualHarvestDate?: string | null; recordedAt: string; yieldUnit?: string | null; harvestedQuantity?: number | null;
}

/** Records saved before the harvest date existed only have the instant of the record. */
export function harvestDay(record: Pick<HarvestRecord, 'actualHarvestDate' | 'recordedAt'>) {
  return record.actualHarvestDate ?? farmDay(new Date(record.recordedAt));
}

/** The unit used to add harvests, and the factor to convert to it. Weights become kg, like in the server report. */
export function harvestUnit(value?: string | null): { unit: string | null; factor: number } {
  const unit = value?.trim().toLowerCase() || null;
  return unit && unit in kgByUnit ? { unit: 'kg', factor: kgByUnit[unit] } : { unit, factor: 1 };
}

export const unitName = (unit: string | null) => unit ?? 'sin unidad';

export function harvestQuantities(records: HarvestRecord[]) {
  const quantities = new Map<string, number>();
  for (const { yieldUnit, harvestedQuantity } of records) {
    if (harvestedQuantity == null) continue;
    const { unit, factor } = harvestUnit(yieldUnit);
    quantities.set(unitName(unit), (quantities.get(unitName(unit)) ?? 0) + harvestedQuantity * factor);
  }
  return quantities;
}

export function formatQuantities(quantities: Map<string, number>) {
  return [...quantities].map(([unit, quantity]) => `${number(quantity, 2)} ${unit}`).join(' · ');
}
