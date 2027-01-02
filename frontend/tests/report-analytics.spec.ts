import { expect, test, type Page } from '@playwright/test';
import { readFile } from 'node:fs/promises';
import type { ReportFilters } from '../src/lib/farm-report';
import { reportBlocks, reportFarm, reportFields, yearOfReports } from './support/report-fixture';

const section = (page: Page, name: string) => page.getByLabel('Secciones').getByRole('button', { name, exact: true });
const metric = (page: Page, label: string) => page.locator('.module-kpi').filter({ has: page.getByText(label, { exact: true }) });
const panel = (page: Page, title: string) => page.locator('.panel').filter({ has: page.getByRole('heading', { name: title, exact: true }) });
const fitsTheWindow = (page: Page) => page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth + 1);

/** A connected farm with a year of records, on 15 December 2026. */
async function openReports(page: Page, role: 'ADMIN' | 'WORKER' = 'ADMIN') {
  const state = { failsCostTrend: false, requested: [] as URL[] };
  await page.clock.setFixedTime(new Date('2026-12-15T17:00:00Z'));
  await page.addInitScript(() => sessionStorage.setItem('agrovision.live', 'true'));
  await page.route('**/api/v1/**', async route => {
    const url = new URL(route.request().url());
    const value = (name: string) => url.searchParams.get(name) ?? '';
    const filters: ReportFilters = { from: value('from'), until: value('until'), fieldId: Number(value('fieldId')), blockId: Number(value('blockId')) };
    state.requested.push(url);
    let body: unknown = [];
    if (url.pathname.endsWith('/auth/me')) body = { user: { id: 1, name: 'Persona QA', email: 'qa@test.local' }, memberships: [{ farmId: 1, farmName: 'Finca QA', role }] };
    if (url.pathname.endsWith('/farms')) body = [reportFarm];
    if (url.pathname.endsWith('/fields')) body = reportFields;
    if (url.pathname.endsWith('/blocks')) body = reportBlocks;
    if (url.pathname.endsWith('/farm-report')) body = yearOfReports(filters);
    if (url.pathname.endsWith('/finances/report')) {
      const trend = filters.from === '2026-01-01';
      if (trend && state.failsCostTrend) { await route.fulfill({ status: 500, contentType: 'application/json', body: '{"detail":"Fallo de prueba"}' }); return; }
      const totals = { income: 30e6, expenses: 42e6, margin: -12e6, entryCount: 4 };
      body = { farmId: 1, from: filters.from, until: filters.until, currency: 'COP', totals, previousTotals: { ...totals, expenses: 35e6, margin: -5e6 }, unassignedTotals: totals,
        expensesByCategory: [], blockMargins: [], months: Array.from({ length: trend ? 12 : 2 }, (_, index) => ({ month: `2026-${String(index + (trend ? 1 : 11)).padStart(2, '0')}`,
          income: 30e6, expenses: (20 + index * 2) * 1e6, margin: (10 - index * 2) * 1e6, budget: null })) };
    }
    await route.fulfill({ json: body });
  });
  await page.goto('/#reports');
  return state;
}

test('the summary puts Moko first and names the blocks at both ends', async ({ page }, testInfo) => {
  await openReports(page);
  const hero = page.locator('.report-hero');
  await expect(hero.getByRole('heading', { level: 2 })).toContainText('Sigatoka negra aumenta');
  const attention = hero.locator('div').filter({ has: page.getByRole('heading', { name: 'Lo que necesita atención' }) });
  await expect(attention.getByRole('listitem').first()).toContainText('Moko: 1 planta afectada');
  await expect(attention).toContainText('Visitas vencidas: 2 pendientes hoy');
  await expect(hero).toContainText('Marchitez por Fusarium: sin plantas afectadas en 1.000 inspeccionadas');
  await expect(metric(page, 'Labores completadas')).toContainText('12 programadas');
  await expect(metric(page, 'Margen')).toContainText('Empeora');
  const production = panel(page, 'Mayor y menor por bloque').getByRole('listitem').filter({ hasText: 'Producción' });
  await expect(production).toContainText('Menor: A1');
  await expect(production).toContainText('Mayor: B3');

  const chart = panel(page, 'Producción frente al estimado');
  await expect(chart).toContainText('El último mes está incompleto');
  await chart.getByRole('group').focus();
  await page.keyboard.press('End');
  await expect(chart.getByRole('status')).toContainText('diciembre de 2026');
  await page.keyboard.press('ArrowLeft');
  await expect(chart.getByRole('status')).toContainText('noviembre de 2026');
  await chart.getByRole('button', { name: 'Ver datos' }).click();
  await expect(chart.getByRole('row')).toHaveCount(13);
  expect(await fitsTheWindow(page)).toBeTruthy();
  await page.screenshot({ path: testInfo.outputPath('resumen.png'), fullPage: true });
});

test('pests and diseases show the rise, the fall and the months without inspections', async ({ page }, testInfo) => {
  await openReports(page);
  await section(page, 'Plagas y enfermedades').click();
  const changes = panel(page, 'Qué sube y qué baja').getByRole('listitem');
  await expect(changes.first()).toContainText('Sigatoka negra');
  await expect(changes.first()).toContainText('Empeora');
  await expect(changes.last()).toContainText('Picudos');
  await expect(changes.last()).toContainText('Mejora');
  await expect(panel(page, 'Evolución por enfermedad y plaga').locator('h4')).toHaveCount(5);
  await expect(panel(page, 'Evolución por enfermedad y plaga').locator('h4').filter({ hasText: 'Picudos' })).toContainText('Plaga');
  await expect(panel(page, 'Incidencia por bloque y mes')).toContainText('Bloques sin inspecciones en estos meses: 1 de 6');
  await expect(panel(page, 'Estado de los hallazgos')).toContainText('Confirmados');
  await expect(panel(page, 'Visitas vencidas').getByRole('button', { name: 'Abrir inspección' })).toHaveCount(2);
  expect(await fitsTheWindow(page)).toBeTruthy();
  await page.screenshot({ path: testInfo.outputPath('plagas.png'), fullPage: true });

  await page.getByRole('combobox', { name: 'Bloque', exact: true }).selectOption('6');
  await expect(panel(page, 'Evolución por enfermedad y plaga')).toContainText('No hay inspecciones en los doce meses que terminan con el periodo.');
  await expect(metric(page, 'Incidencia')).toContainText('Sin dato');
});

test('the trends follow the selected indicator and cover twelve months of costs', async ({ page }, testInfo) => {
  const state = await openReports(page);
  await section(page, 'Tendencias').click();
  const signals = panel(page, 'Señales de la finca');
  await expect(signals.getByRole('button', { name: /^Producción/ })).toHaveAttribute('aria-pressed', 'true');
  await page.screenshot({ path: testInfo.outputPath('tendencias.png'), fullPage: true });
  await signals.getByRole('button', { name: /^Sigatoka negra/ }).click();
  await expect(panel(page, 'Lectura de la tendencia')).toContainText('El cambio es desfavorable');
  await expect(panel(page, 'Lectura de la tendencia')).toContainText('el más alto fue noviembre de 2026');
  await expect(panel(page, 'Cambio por bloque')).toHaveCount(0);

  await signals.getByRole('button', { name: /^Margen/ }).click();
  await panel(page, 'Margen').getByRole('button', { name: 'Ver datos' }).click();
  await expect(panel(page, 'Margen').getByRole('row')).toHaveCount(13);
  expect(state.requested.some(url => url.pathname.endsWith('/finances/report') && url.searchParams.get('from') === '2026-01-01')).toBe(true);
  expect(await fitsTheWindow(page)).toBeTruthy();

  const downloading = page.waitForEvent('download');
  await signals.getByRole('button', { name: 'Exportar CSV' }).click();
  const csv = await readFile((await (await downloading).path())!, 'utf8');
  expect(csv).toContain('"Margen","2026-12","-12000000"');
});

test('a worker sees the own tasks and never requests the costs', async ({ page }) => {
  const state = await openReports(page, 'WORKER');
  await expect(metric(page, 'Mis labores completadas')).toBeVisible();
  await expect(panel(page, 'Estado de mis labores')).toContainText('Tareas asignadas a ti');
  await expect(metric(page, 'Agua aplicada')).toBeVisible();
  await section(page, 'Tendencias').click();
  const signals = panel(page, 'Señales de la finca');
  await expect(signals.getByRole('button', { name: /^Mis labores completadas/ })).toBeVisible();
  await expect(signals.getByRole('button', { name: /^Margen/ })).toHaveCount(0);
  expect(state.requested.some(url => url.pathname.includes('/finances'))).toBe(false);
});

test('a failed cost trend leaves the other indicators on screen', async ({ page }) => {
  const state = await openReports(page);
  state.failsCostTrend = true;
  await section(page, 'Tendencias').click();
  await expect(page.getByRole('alert').filter({ hasText: 'No se pudieron cargar los costos' })).toBeVisible();
  await expect(panel(page, 'Señales de la finca').getByRole('button', { name: /^Producción/ })).toBeVisible();
  await expect(panel(page, 'Señales de la finca').getByRole('button', { name: /^Margen/ })).toHaveCount(0);

  state.failsCostTrend = false;
  await page.getByRole('button', { name: 'Reintentar' }).click();
  const margin = panel(page, 'Señales de la finca').getByRole('button', { name: /^Margen/ });
  await margin.click();
  // A new filter keeps the chosen indicator.
  await page.getByRole('combobox', { name: 'Bloque', exact: true }).selectOption('2');
  await expect(margin).toHaveAttribute('aria-pressed', 'true');
});

test('the printed tabs keep their charts and fit the paper', async ({ page }) => {
  await openReports(page);
  for (const tab of ['Resumen', 'Plagas y enfermedades', 'Tendencias']) {
    await page.emulateMedia({ media: 'screen' });
    await section(page, tab).click();
    await expect(page.locator('.report-chart svg').first()).toBeVisible();
    await page.setViewportSize({ width: 690, height: 900 });
    await page.emulateMedia({ media: 'print' });
    await expect(page.locator('.report-chart svg').first()).toBeVisible();
    await expect(page.locator('.report-print-heading')).toContainText(tab);
    expect(await fitsTheWindow(page), tab).toBeTruthy();
    for (const table of await page.locator('.reports-page .table-wrap').all()) {
      const box = (await table.locator('table').boundingBox())!;
      expect(box.x + box.width, `${tab}: a table is cut`).toBeLessThanOrEqual(691);
    }
  }
  await expect(panel(page, 'Señales de la finca').getByRole('button', { name: /^Rechazo/ })).toBeVisible();
});

test('no part of the three tabs is wider than the screen', async ({ page }) => {
  await openReports(page);
  for (const tab of ['Resumen', 'Plagas y enfermedades', 'Tendencias']) {
    await section(page, tab).click();
    await expect(page.locator('.report-chart svg').first()).toBeVisible();
    // A mobile page grows to fit its content, so the size is compared with the one of the device. The heads of the tables are hidden on mobile.
    const width = page.viewportSize()!.width;
    const wide = await page.evaluate(limit => [...document.querySelectorAll('.reports-page *')].filter(element => element.getBoundingClientRect().right > limit + 1
      && !element.closest('.report-heatmap, thead')).map(element => `${element.tagName}.${element.getAttribute('class')}`), width);
    expect(wide, tab).toEqual([]);
  }
});
