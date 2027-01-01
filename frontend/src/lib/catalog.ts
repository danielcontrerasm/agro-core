import { readDemo, saveDemo } from './demo';

export type CropVariety = { id: number; cropId: number; code: string; name: string; active: boolean; revision?: number };
export type CropCatalog = { id: number; farmId: number; code: string; name: string; active: boolean; revision?: number; varieties: CropVariety[]; changes?: CatalogChange[] };
/** varietyId is null when the change belongs to the crop. Only the demo keeps the changes inside the crop. */
export type CatalogChange = { id: number; varietyId: number | null; previousName: string; name: string; previousActive: boolean; active: boolean; changedBy: string; changedAt: string };
export type CatalogUpdate = { name: string; active: boolean };

export const catalogKey = 'catalog';

export const demoCatalog = (): CropCatalog[] => [{
  id: 1,
  farmId: 1,
  code: 'banana',
  name: 'Banano',
  active: true,
  varieties: [{ id: 1, cropId: 1, code: 'cavendish', name: 'Cavendish', active: true }],
}];

export function readCatalogDemo(): CropCatalog[] { return readDemo(catalogKey, demoCatalog()); }
export function readCatalogForFarm(farmId: number): CropCatalog[] { return readCatalogDemo().filter(crop => crop.farmId === farmId); }
export function saveCatalogDemo(value: CropCatalog[]) { return saveDemo(catalogKey, value); }

/** New records only offer active crops and varieties. */
export function selectActiveCatalog(catalog: CropCatalog[]): CropCatalog[] {
  return catalog.filter(crop => crop.active).map(crop => ({ ...crop, varieties: crop.varieties.filter(variety => variety.active) }));
}

export function updateDemoCatalog(catalog: CropCatalog[], cropId: number, varietyId: number | null, update: CatalogUpdate, author: string): CropCatalog[] {
  return catalog.map(crop => {
    if (crop.id !== cropId) return crop;
    const entry = varietyId == null ? crop : crop.varieties.find(variety => variety.id === varietyId);
    if (!entry || (entry.name === update.name && entry.active === update.active)) return crop;
    const changes = crop.changes ?? [];
    const change: CatalogChange = { id: changes.length + 1, varietyId, previousName: entry.name, previousActive: entry.active, ...update, changedBy: author, changedAt: new Date().toISOString() };
    return { ...crop, ...(varietyId == null && update), changes: [change, ...changes],
      varieties: crop.varieties.map(variety => variety.id === varietyId ? { ...variety, ...update } : variety) };
  });
}
