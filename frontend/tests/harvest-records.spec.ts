import { expect, test, type Page } from '@playwright/test';

const harvest = (id: number, harvestedQuantity: number, yieldUnit: string | null) => ({
  id, recordType: 'HARVEST', fieldId: 1, blockId: 1, cropCycleId: 1, crop: 'Banano', recordedAt: '2026-10-05T12:00:00Z',
  actualHarvestDate: '2026-10-05', harvestedAreaHa: 1, estimatedYield: harvestedQuantity, harvestedQuantity, yieldUnit,
  qualityGrade: 'A', rejectedQuantity: 0,
});

async function openHarvests(page: Page, records: ReturnType<typeof harvest>[]) {
  await page.addInitScript(saved => {
    if (!localStorage.getItem('agrovision.production-v1.v1')) localStorage.setItem('agrovision.production-v1.v1', saved);
  }, JSON.stringify(records));
  await page.goto('/#harvest');
}

test('harvest totals never add quantities of different or unknown units', async ({ page }) => {
  await openHarvests(page, [harvest(3, 40, null), harvest(2, 100, 'kg'), harvest(1, 5, 'cajas')]);
  const harvested = page.locator('.production-stat-grid .panel').filter({ hasText: 'Cosechado' });

  await expect(harvested).toContainText('100');
  await expect(harvested).toContainText('Kilogramos (kg)');
  await page.locator('.record-filters').getByLabel('Unidad').selectOption('cajas');
  await expect(harvested.locator('strong')).toHaveText('5');
  await expect(harvested).toContainText('Cajas');
});

test('harvests without a unit have no total', async ({ page }) => {
  await openHarvests(page, [harvest(2, 40, null), harvest(1, 5, null)]);
  const harvested = page.locator('.production-stat-grid .panel').filter({ hasText: 'Cosechado' });

  await expect(harvested.locator('strong')).toHaveText('—');
  await expect(harvested).toContainText('Sin unidad');
});
