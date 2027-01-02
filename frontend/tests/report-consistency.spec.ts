import { expect, test, type Page } from '@playwright/test';
import { readFile } from 'node:fs/promises';
import { summarizeWaterUsage } from '../src/lib/analytics';
import { mockEventHistory } from './support/event-history';
import { emptyHealth, emptyWork } from './support/report-fixture';

// A device outside Colombia must see the same days and totals as the farm.
test.use({ timezoneId: 'Europe/Madrid' });

const farm = { id: 1, name: 'Finca de contraste' };
const field = { id: 1, name: 'Norte', farm };
const block = { id: 1, code: 'A', field, crop: 'banana', areaHa: 2 };
const totals = (values: object) => ({ records: 1, harvested: 0, estimated: 0, rejected: 0, achievementPercent: null, rejectedPercent: null, yieldPerHa: null, ...values });
const activity = { harvests: 2, irrigations: 0, fertilizerApplications: 0, inspections: 0 };
const farmReport = {
  farmId: 1, from: '2026-09-16', until: '2026-10-15', previousFrom: '2026-08-17', previousUntil: '2026-09-15', activity, previousActivity: activity,
  water: { appliedVolumeM3: 0, previousAppliedVolumeM3: 0 }, months: [], tasks: emptyWork, prevention: emptyWork,
  production: {
    units: [{ unit: 'kg', current: totals({ harvested: 1500 }), previous: totals({}) }, { unit: 'cajas', current: totals({ harvested: 20 }), previous: totals({}) }],
    blocks: [{ blockId: 1, blockCode: 'A', fieldName: 'Norte', areaHa: 2, unit: 'kg', totals: totals({ harvested: 1500 }), previous: totals({}) },
      { blockId: 1, blockCode: 'A', fieldName: 'Norte', areaHa: 2, unit: 'cajas', totals: totals({ harvested: 20 }), previous: totals({}) }],
    quality: [],
  },
  health: { current: emptyHealth, previous: emptyHealth, problems: [], blocks: [], overdueVisits: [] },
};

async function openFarm(page: Page, harvests: unknown[] = []) {
  const waterDays: (string | null)[] = [];
  await page.addInitScript(() => sessionStorage.setItem('agrovision.live', 'true'));
  await page.route('**/api/v1/**', async route => {
    const url = new URL(route.request().url());
    const path = url.pathname.slice('/api/v1'.length);
    if (path === '/analytics/water-usage') waterDays.push(url.searchParams.get('from'));
    const responses: Record<string, unknown> = {
      '/auth/me': { user: { id: 1, name: 'Operador', email: 'operador@example.com' }, memberships: [{ farmId: 1, farmName: farm.name, role: 'SUPERVISOR' }] },
      '/farms': [farm], '/fields': [field], '/blocks': [block], '/monitoring-records': harvests,
      '/analytics/dashboard': { blocks: 1, openAlerts: 0 },
      '/analytics/farm-report': { ...farmReport, from: url.searchParams.get('from'), until: url.searchParams.get('until') },
      '/analytics/water-usage': { farmId: 1, sectors: [], summary: summarizeWaterUsage([]) },
    };
    return route.fulfill({ json: responses[path] ?? [] });
  });
  return waterDays;
}

test('the dashboard uses the Colombian day and adds weights like the report', async ({ page }) => {
  // 20:30 on September 30 in Colombia, already October in UTC and Madrid.
  await page.clock.setFixedTime(new Date('2026-10-01T01:30:00Z'));
  const waterDays = await openFarm(page, [
    { id: 1, blockId: 1, actualHarvestDate: '2026-09-10', harvestedQuantity: 1, yieldUnit: 't', recordedAt: '2026-09-10T12:00:00Z' },
    { id: 2, blockId: 1, harvestedQuantity: 500, yieldUnit: ' KG ', recordedAt: '2026-10-01T01:00:00Z' },
    { id: 3, blockId: 1, harvestedQuantity: 7000, yieldUnit: 'kg', recordedAt: '2026-09-01T02:00:00Z' },
  ]);
  await mockEventHistory(page);
  await page.goto('/#dashboard');
  await page.getByRole('button', { name: 'Vista operativa' }).click();

  await expect(page.locator('.dashboard-kpi-grid')).toContainText('1.500 kg');
  await expect(page.locator('.dashboard-production-card .detail-list')).toContainText('1.500 kg');
  expect(new Set(waterDays)).toEqual(new Set(['2026-09-30']));
});

test('the history filters and dates every activity by the Colombian day', async ({ page }) => {
  await openFarm(page);
  const requests = await mockEventHistory(page, [
    { id: 1, eventType: 'IRRIGATION_EVENT', occurredAt: '2026-10-02T01:00:00Z', createdByUserId: 1, block, notes: 'Riego de la noche' },
  ]);
  await page.goto('/#reports');
  await page.getByRole('button', { name: 'Historial', exact: true }).click();
  await page.getByLabel('Desde', { exact: true }).fill('2026-10-01');
  await page.getByLabel('Hasta', { exact: true }).fill('2026-10-01');

  await expect.poll(() => requests.at(-1)?.get('to')).toBe('2026-10-02T04:59:59.999Z');
  expect(requests.at(-1)?.get('from')).toBe('2026-10-01T05:00:00.000Z');
  await expect(page.getByRole('row').filter({ hasText: 'Riego de la noche' })).toContainText('1/10/2026');
  await expect(page.getByText('Fechas y horas de Colombia')).toBeVisible();
  const downloading = page.waitForEvent('download');
  await page.getByRole('button', { name: 'Exportar CSV', exact: true }).click();
  expect(await readFile((await (await downloading).path())!, 'utf8')).toContain('1/10/2026');
});

test('the production export only has the unit on screen', async ({ page }) => {
  await openFarm(page);
  await mockEventHistory(page);
  await page.goto('/#reports');
  await page.getByRole('button', { name: 'Producción', exact: true }).click();
  await page.getByRole('combobox', { name: 'Unidad', exact: true }).selectOption('cajas');
  const downloading = page.waitForEvent('download');
  await page.getByRole('button', { name: 'Exportar CSV', exact: true }).click();
  const csv = await downloading;
  const lines = (await readFile((await csv.path())!, 'utf8')).trim().split('\r\n');
  expect(lines).toHaveLength(2);
  expect(lines[1]).toContain('"cajas"');
  expect(csv.suggestedFilename()).toContain('produccion-cajas-');
});

test('the demonstration keeps tasks, rescheduling and harvests on the Colombian day', async ({ page }) => {
  // 20:00 on January 1 in Colombia, already January 2 in Madrid.
  await page.clock.setFixedTime(new Date('2027-01-02T01:00:00Z'));
  await page.goto('/#tasks');
  await expect(page.locator('.date-context')).toContainText('1 de enero');
  await expect(page.getByRole('button', { name: 'Volver a hoy' })).toHaveCount(0);
  const task = page.locator('.task-card').filter({ hasText: 'Revisión del sistema de riego' });
  await task.click();
  const dialog = page.getByRole('dialog');
  await dialog.getByRole('button', { name: 'Cambiar programación' }).click();
  await dialog.getByLabel('Nueva hora').fill('21:30');
  await dialog.getByLabel('Motivo').fill('Turno ocupado');
  await dialog.getByRole('button', { name: 'Guardar programación' }).click();
  await expect(dialog.getByRole('listitem')).toContainText('Motivo: Turno ocupado');

  await page.goto('/#harvest');
  await page.getByRole('button', { name: 'Registrar cosecha' }).first().click();
  const harvestDate = dialog.getByLabel('Fecha de cosecha');
  await expect(harvestDate).toHaveValue('2027-01-01');
  await expect(harvestDate).toHaveAttribute('max', '2027-01-01');
});
