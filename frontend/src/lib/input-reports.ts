import { farmDay } from './farm-business-date.ts';
import { quantityUnit, type FertilizationData } from './fertilization.ts';
import { addDays, blocksInScope, type ReportFilters } from './farm-report.ts';
import type { Block } from './types.ts';

interface ReportPeriods { farmId: number; from: string; until: string; previousFrom: string; previousUntil: string }
interface FertilizerUse { applications: number; quantity: number }
export interface NutritionReport extends ReportPeriods {
  products: { product: string; unit: string | null; current: FertilizerUse; previous: FertilizerUse }[];
  blocks: { blockId: number; blockCode: string; fieldName: string; product: string; unit: string | null; use: FertilizerUse }[];
}
export interface InventoryReport extends ReportPeriods {
  products: {
    productId: number; code: string; name: string; category: string; unit: string; entries: number; exits: number;
    previousEntries: number; previousExits: number; available: number; minimum: number; lowStock: boolean;
  }[];
}

const productKey = (product: string) => product.trim().replace(/\s+/gu, ' ').toLowerCase();
const text = (first: string | null, second: string | null) => (first ?? '').localeCompare(second ?? '', 'es');

/** Local counterpart of the server report, for the demonstration applications kept in the browser. */
export function demoNutritionReport(farmId: number, blocks: Block[], { plans, applications }: FertilizationData, filters: ReportFilters): NutritionReport {
  const { from, until } = filters;
  const days = Math.round((Date.parse(until) - Date.parse(from)) / 86_400_000) + 1;
  const previousFrom = addDays(from, -days);
  const previousUntil = addDays(from, -1);
  const scope = new Map(blocksInScope(blocks, filters).map(block => [block.id, block]));
  const plansById = new Map(plans.map(plan => [plan.id, plan]));
  const products = new Map<string, NutritionReport['products'][number]>();
  const byBlock = new Map<string, NutritionReport['blocks'][number]>();
  const add = (use: FertilizerUse, quantity: number) => { use.applications += 1; use.quantity += quantity; };

  for (const application of applications) {
    const plan = plansById.get(application.planId);
    const block = plan && scope.get(plan.blockId);
    const day = farmDay(new Date(application.occurredAt));
    if (!block || day < previousFrom || day > until) continue;
    const product = plan.product.trim();
    const unit = quantityUnit(plan.doseUnit);
    const key = `${productKey(product)}|${unit}`;
    const row = products.get(key) ?? { product, unit, current: { applications: 0, quantity: 0 }, previous: { applications: 0, quantity: 0 } };
    products.set(key, row);
    add(day < from ? row.previous : row.current, application.quantity);
    if (day < from) continue;
    const blockKey = `${block.id}|${key}`;
    const blockRow = byBlock.get(blockKey) ?? { blockId: block.id, blockCode: block.code, fieldName: block.field.name, product, unit, use: { applications: 0, quantity: 0 } };
    byBlock.set(blockKey, blockRow);
    add(blockRow.use, application.quantity);
  }
  return {
    farmId, from, until, previousFrom, previousUntil,
    products: [...products.values()].sort((first, second) => text(productKey(first.product), productKey(second.product)) || text(first.unit, second.unit)),
    blocks: [...byBlock.values()].sort((first, second) => text(first.fieldName, second.fieldName) || text(first.blockCode, second.blockCode)
      || text(productKey(first.product), productKey(second.product)) || text(first.unit, second.unit)),
  };
}
