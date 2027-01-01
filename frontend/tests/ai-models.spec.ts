import { expect, test, type Page } from '@playwright/test';

const farm = { id: 21, name: 'Finca de prueba' };
const block = { id: 5, code: 'B5', crop: 'Banano', field: { id: 2, name: 'Norte', farm } };

const tile = (page: Page, name: string) => page.getByRole('group', { name: 'Modelos de IA' }).getByRole('button', { name });

async function openCenter(page: Page, responses: Record<string, unknown>, failing: string[] = []) {
  await page.clock.setFixedTime(new Date('2026-12-30T15:00:00Z'));
  await page.addInitScript(() => sessionStorage.setItem('agrovision.live', 'true'));
  await page.route('**/api/v1/**', async route => {
    const path = new URL(route.request().url()).pathname.slice('/api/v1'.length);
    if (failing.includes(path)) return route.fulfill({ status: 500, json: {} });
    const defaults: Record<string, unknown> = {
      '/auth/me': { user: { id: 1, name: 'QA', email: 'qa@example.com' }, memberships: [{ farmId: farm.id, farmName: farm.name, role: 'SUPERVISOR' }] },
      '/farms': [farm], '/fields': [block.field], '/blocks': [block], '/fertilization': { analyses: [], plans: [] },
      '/analytics/map': { type: 'FeatureCollection', features: [] }, '/irrigation': { sectors: [], waterBalances: [] },
    };
    await route.fulfill({ json: responses[path] ?? defaults[path] ?? [] });
  });
  await page.goto('/#insights');
}

test('an empty farm shows every model with a labeled example and what it needs', async ({ page }, testInfo) => {
  await openCenter(page, {});
  const tiles = page.getByRole('group', { name: 'Modelos de IA' });
  await expect(tiles.getByRole('button')).toHaveCount(4);
  await expect(tiles).toBeInViewport();
  for (const [tile, name] of [['Cosecha', 'Harvest AI · Cosecha'], ['Sigatoka', 'Sanidad AI · Prioridad por Sigatoka'], ['Humedad', 'Water AI · Humedad del suelo']]) {
    await tiles.getByRole('button', { name: tile }).click();
    const card = page.getByRole('article', { name });
    await expect(card).toContainText('Esperando datos');
    await expect(card).toContainText('Ejemplo');
    await expect(card).toContainText('No corresponde a tu finca');
    await expect(card).toContainText('Para activarlo');
  }
  await expect(page.getByText('Sin alertas activas')).toBeVisible();
  await expect(page.getByText('Predicción', { exact: true })).toHaveCount(0);
  await tiles.getByRole('button', { name: 'Foto de hoja' }).click();
  await page.getByRole('button', { name: 'Revisar foto de hoja' }).click();
  await expect(page.getByRole('dialog', { name: 'Sanidad AI · Foto de hoja' })).toBeVisible();
  await page.keyboard.press('Escape');
  await page.screenshot({ path: testInfo.outputPath('empty.png'), fullPage: true });
});

test('farm records replace the examples and raise predictive alerts', async ({ page }, testInfo) => {
  const week = { weekStart: '2027-01-04', weekEnd: '2027-01-10', quantity: 750, method: 'KNN', mae: 50, validationWeeks: 8 };
  const reading = { id: 4, sectorId: 1, value: 22.1, unit: 'VWC_PERCENT', depthCm: 20, recordedAt: '2026-12-30T14:00:00Z' };
  await openCenter(page, {
    '/monitoring-records': [{ id: 1, recordType: 'HARVEST', crop: 'banano', yieldUnit: 'kg', harvestedQuantity: 1000, recordedAt: '2026-12-22T12:00:00Z', qualityGrade: 'A' }],
    '/analytics/harvest-forecasts': { farmId: 21, crop: 'Banano', yieldUnit: 'kg', historyThrough: '2026-12-27', consecutiveWeeks: 20, requiredWeeks: 4, recentWeeklyAverage: 1000, weeks: [week, week] },
    '/inspection-monitoring/plans': [{ id: 1, farmId: 21, blockId: 5, problemCode: 'SIGATOKA', active: true, version: 0, startDate: '2026-12-01', intervalDays: 7, incidenceThresholdPercent: 15 }],
    '/inspections': [{ id: 9, farmId: 21, blockId: 5, problemCode: 'SIGATOKA', problemName: 'Sigatoka negra', inspectedAt: '2026-12-28T15:00:00Z', inspectedPlants: 50, affectedPlants: 11, incidencePercent: 22, assessmentStatus: 'SUSPECTED', resolved: false }],
    '/irrigation': { waterBalances: [], sectors: [{ id: 1, blockId: 5, name: 'Goteo norte', unit: 'VWC_PERCENT', depthCm: 20, sensorDeviceId: 7, maxAgeHours: 24, condition: 'IN_RANGE', lowerBound: 22, latest: reading }] },
    '/sensors/7/readings': [{ recordedAt: '2026-12-30T14:00:00Z', soilTemperature: 30.5 }],
  });
  await expect(page.getByText('Menos cosecha de banano la próxima semana')).toBeVisible();
  await expect(page.getByText('Predicción', { exact: true }).first()).toBeVisible();
  await expect(page.getByRole('article', { name: /Harvest AI/ })).toContainText('Banano: 750 kg');
  await tile(page, 'Sigatoka').click();
  await expect(page.getByRole('article', { name: /Prioridad por Sigatoka/ })).toContainText('7 puntos sobre el umbral de 15 %');
  await tile(page, 'Humedad').click();
  await expect(page.getByRole('article', { name: /Water AI/ })).toContainText('Goteo norte');
  await expect(page.getByText('Esperando datos')).toHaveCount(0);
  await expect(page.locator('.ai-hero-counts dd')).toHaveText(['0', '1', '1']);
  await expect(page.getByRole('button', { name: 'Actualizar análisis' })).toBeEnabled();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth + 1)).toBeTruthy();
  await page.getByLabel('Bloque', { exact: true }).selectOption('B5');
  await expect(page.getByText('Menos cosecha de banano la próxima semana')).toHaveCount(0);
  await page.getByLabel('Bloque', { exact: true }).selectOption('0');
  await page.screenshot({ path: testInfo.outputPath('data.png'), fullPage: true });
});

test('a model whose source fails does not hide the others', async ({ page }) => {
  await openCenter(page, {}, ['/monitoring-records']);
  await expect(page.getByRole('article', { name: /Harvest AI/ })).toContainText('No se pudieron consultar');
  await tile(page, 'Humedad').click();
  await expect(page.getByRole('article', { name: /Water AI/ })).toContainText('Esperando datos');
  await expect(page.getByText('Sin alertas activas')).toBeVisible();
});
