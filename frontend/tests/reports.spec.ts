import { expect, test } from '@playwright/test';
import { readFile } from 'node:fs/promises';

const metric = (page: import('@playwright/test').Page, label: string) =>
  page.locator('.module-kpi').filter({ has: page.getByText(label, { exact: true }) });

test('the reports page summarizes production, health and costs from each module', async ({ page }) => {
  await page.goto('/#reports');
  await expect(metric(page, 'Producción')).toContainText('1.180 kg');
  await expect(metric(page, 'Incidencia')).toContainText('4 de 40');
  await expect(page.getByRole('row').filter({ hasText: 'Registros de cosecha' })).toContainText('2');
  await expect(page.locator('.report-hero')).toContainText('Lo que necesita atención');

  await page.getByRole('button', { name: 'Producción', exact: true }).click();
  await expect(metric(page, 'Cumplimiento del estimado')).toContainText('100%');
  await expect(page.getByRole('row').filter({ hasText: 'Bloque A' })).toContainText('60 kg');
  const downloading = page.waitForEvent('download');
  await page.getByRole('button', { name: 'Exportar CSV', exact: true }).click();
  const lines = (await readFile((await (await downloading).path())!, 'utf8')).trim().split('\r\n');
  expect(lines).toHaveLength(2);
  expect(lines[1]).toContain('"Bloque A"');

  await page.getByRole('button', { name: 'Plagas y enfermedades', exact: true }).click();
  await expect(metric(page, 'Bloques sin inspección')).toContainText('2 de 5');
  await page.getByRole('combobox', { name: 'Bloque', exact: true }).selectOption('1');
  await expect(metric(page, 'Incidencia')).toContainText('20%');

  await page.getByLabel('Secciones').getByRole('button', { name: 'Costos', exact: true }).click();
  await expect(metric(page, 'Presupuesto ejecutado')).toContainText('Sin presupuesto');
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth + 1)).toBeTruthy();
});

test('an invalid period explains the problem and hides the report', async ({ page }) => {
  await page.goto('/#reports');
  await page.getByLabel('Desde', { exact: true }).fill('2020-01-01');
  await expect(page.getByRole('alert')).toContainText('366 días');
  await expect(page.locator('.module-kpi')).toHaveCount(0);
});

test('a worker does not see or request the costs', async ({ page }) => {
  await page.addInitScript(() => sessionStorage.setItem('agrovision.live', 'true'));
  const requested: string[] = [];
  await page.route('**/api/v1/**', async route => {
    const url = new URL(route.request().url());
    requested.push(url.pathname);
    let body: unknown = [];
    if (url.pathname.endsWith('/auth/me')) body = { user: { id: 1, name: 'Trabajador', email: 'worker@test.local' }, memberships: [{ farmId: 1, farmName: 'Finca', role: 'WORKER' }] };
    if (url.pathname.endsWith('/farms')) body = [{ id: 1, name: 'Finca' }];
    if (url.pathname.endsWith('/farm-report')) {
      await route.fulfill({ status: 500, contentType: 'application/json', body: '{"detail":"Fallo de prueba"}' });
      return;
    }
    await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(body) });
  });
  await page.goto('/#reports');
  await expect(page.getByRole('alert').filter({ hasText: 'Fallo de prueba' })).toBeVisible();
  await expect(page.getByRole('button', { name: 'Reintentar' })).toBeVisible();
  await expect(page.getByLabel('Secciones').getByRole('button', { name: 'Costos', exact: true })).toHaveCount(0);
  expect(requested).toContain('/api/v1/analytics/farm-report');
  expect(requested).not.toContain('/api/v1/finances/report');
});

test('the planting cycles export has one line per cycle', async ({ page }) => {
  await page.goto('/#planting');
  const downloading = page.waitForEvent('download');
  await page.getByRole('button', { name: /Exportar/ }).first().click();
  const csv = await downloading;
  expect(csv.suggestedFilename()).toBe('agrovision-ciclos.csv');
  const lines = (await readFile((await csv.path())!, 'utf8')).split('\n');
  expect(lines.length).toBeGreaterThan(1);
  expect(lines[1]).not.toContain('Código');
});
