import { expect, test, type Page } from '@playwright/test';

const section = (page: Page, name: string) => page.getByLabel('Secciones').getByRole('button', { name, exact: true });
const metric = (page: Page, label: string) =>
  page.locator('.module-kpi').filter({ has: page.getByText(label, { exact: true }) });
const printButton = (page: Page) => page.getByRole('button', { name: 'Imprimir o guardar PDF' });
const fitsTheWindow = (page: Page) => page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth + 1);

/** A farm with two blocks and one WORKER or ADMIN. The sheet fails while `sheetFails` is on. */
async function mockFarm(page: Page, role: 'ADMIN' | 'WORKER') {
  const state = { sheetFails: false, requested: [] as string[] };
  const field = { id: 1, name: 'Campo QA', farm: { id: 1, name: 'Finca QA' } };
  const totals = { inspections: 0, discarded: 0, inspectedPlants: 0, affectedPlants: 0, incidencePercent: null, averageSeverityPercent: null };
  const activity = { harvests: 0, inspections: 0, irrigations: 2, fertilizerApplications: 1 };
  await page.addInitScript(() => sessionStorage.setItem('agrovision.live', 'true'));
  await page.route('**/api/v1/**', async route => {
    const url = new URL(route.request().url());
    const period = { from: url.searchParams.get('from'), until: url.searchParams.get('until') };
    state.requested.push(url.pathname);
    let body: unknown = [];
    if (url.pathname.endsWith('/auth/me')) body = { user: { id: 1, name: 'Persona QA', email: 'qa@test.local' }, memberships: [{ farmId: 1, farmName: 'Finca QA', role }] };
    if (url.pathname.endsWith('/farms')) body = [{ id: 1, name: 'Finca QA' }];
    if (url.pathname.endsWith('/fields')) body = [field];
    if (url.pathname.endsWith('/blocks')) body = [{ id: 7, code: 'N', crop: 'Banano', field }, { id: 8, code: 'S', crop: 'Banano', field }];
    if (url.pathname.endsWith('/block-sheet')) {
      if (state.sheetFails) { await route.fulfill({ status: 500, contentType: 'application/json', body: '{"detail":"Fallo de prueba"}' }); return; }
      const blockId = Number(url.searchParams.get('blockId'));
      body = { farmId: 1, healthStatus: 'NO_RECENT_INSPECTION', irrigationSectors: [], cycles: [], soilAnalysis: null,
        block: { blockId, blockCode: blockId === 7 ? 'N' : 'S', fieldName: 'Campo QA', crop: 'Banano', variety: null, areaHa: null, rows: 0, plantsEstimated: null } };
    }
    if (url.pathname.endsWith('/farm-report')) body = { farmId: 1, ...period, previousFrom: period.from, previousUntil: period.until, activity, previousActivity: activity,
      months: [], production: { units: [], blocks: [], quality: [] }, water: { appliedVolumeM3: 12, previousAppliedVolumeM3: 10 },
      health: { current: totals, previous: totals, problems: [], blocks: [], overdueVisits: [] } };
    if (url.pathname.endsWith('/finances/report')) {
      const totals = { income: 0, expenses: 50000, margin: -50000, entryCount: 1 };
      body = { farmId: 1, ...period, currency: 'COP', totals, previousTotals: totals, unassignedTotals: totals, expensesByCategory: [], blockMargins: [], months: [] };
    }
    await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(body) });
  });
  return state;
}

test('the block sheet joins the stored records of one block', async ({ page }) => {
  await page.goto('/#reports');
  await section(page, 'Ficha de bloque').click();
  await expect(page.getByText('Elige un bloque')).toBeVisible();
  await expect(printButton(page)).toBeDisabled();

  await page.getByRole('combobox', { name: 'Bloque', exact: true }).selectOption('1');
  await expect(page.getByRole('heading', { name: 'Bloque A', exact: true })).toBeVisible();
  const facts = page.locator('.block-sheet-facts');
  await expect(facts).toContainText('Campo Norte');
  await expect(facts).toContainText('Banano · Cavendish');
  await expect(facts).toContainText('28 ha');
  await expect(facts).toContainText('76');
  await expect(page.getByRole('row').filter({ hasText: 'CICLO-2026-01' })).toContainText('Establecimiento');
  await expect(metric(page, 'Incidencia')).toContainText('20%');
  await expect(metric(page, 'Margen')).toBeVisible();
  await expect(printButton(page)).toBeEnabled();
  expect(await fitsTheWindow(page)).toBeTruthy();
});

test('printing keeps the report and hides the navigation and the controls', async ({ page }) => {
  await page.addInitScript(() => {
    window.print = () => {
      (window as unknown as { printedTitle: string }).printedTitle = document.title;
      window.dispatchEvent(new Event('afterprint'));
    };
  });
  await page.goto('/#reports');
  await section(page, 'Ficha de bloque').click();
  await page.getByRole('combobox', { name: 'Bloque', exact: true }).selectOption('1');
  const title = await page.title();
  await printButton(page).focus();
  await page.keyboard.press('Enter');
  expect(await page.evaluate(() => (window as unknown as { printedTitle: string }).printedTitle)).toMatch(/^agrovision-demo-Ficha-de-bloque-Bloque-A-\d{4}-\d{2}-\d{2}-\d{4}-\d{2}-\d{2}$/);
  expect(await page.title()).toBe(title);

  await expect(page.locator('.report-print-heading')).toBeHidden();
  await page.emulateMedia({ media: 'print' });
  const heading = page.locator('.report-print-heading');
  await expect(heading).toContainText('Ficha de bloque');
  await expect(heading).toContainText('Bloque: Bloque A');
  await expect(heading).toContainText('Datos de demostración');
  await expect(page.locator('.sidebar')).toBeHidden();
  await expect(page.locator('.topbar')).toBeHidden();
  await expect(page.locator('.record-filters')).toBeHidden();
  await expect(page.locator('.reports-page button:visible')).toHaveCount(0);
  await expect(page.locator('.block-sheet-facts')).toBeVisible();
  expect(await fitsTheWindow(page)).toBeTruthy();
});

test('the printed water report fits the paper and names its sector filter', async ({ page }) => {
  await page.goto('/#reports');
  await section(page, 'Agua').click();
  await expect(printButton(page)).toBeEnabled();
  await page.setViewportSize({ width: 690, height: 900 });
  await page.emulateMedia({ media: 'print' });
  await expect(page.getByLabel('Filtrar sector')).toBeVisible();
  expect(await page.locator('.water-report-table').evaluate(table => table.scrollWidth <= table.clientWidth + 1)).toBeTruthy();
});

test('a failed sheet can be retried and a worker never requests the costs', async ({ page }) => {
  const state = await mockFarm(page, 'WORKER');
  state.sheetFails = true;
  await page.goto('/#reports');
  await section(page, 'Ficha de bloque').click();
  await page.getByRole('combobox', { name: 'Bloque', exact: true }).selectOption('7');
  await expect(page.getByRole('alert').filter({ hasText: 'Fallo de prueba' })).toBeVisible();
  await expect(printButton(page)).toBeDisabled();

  state.sheetFails = false;
  await page.getByRole('button', { name: 'Reintentar' }).click();
  await expect(page.getByRole('heading', { name: 'Bloque N', exact: true })).toBeVisible();
  for (const empty of ['Este bloque no tiene ciclos registrados.', 'Este bloque no tiene análisis de suelo.', 'Este bloque no tiene sectores de riego.']) {
    await expect(page.getByText(empty)).toBeVisible();
  }
  await expect(metric(page, 'Agua aplicada')).toContainText('12 m³');
  await expect(metric(page, 'Margen')).toHaveCount(0);
  expect(state.requested).not.toContain('/api/v1/finances/report');
});

test('an administrator sees the margin of the block and the sheet follows the selected block', async ({ page }) => {
  await mockFarm(page, 'ADMIN');
  await page.goto('/#reports');
  await section(page, 'Ficha de bloque').click();
  await page.getByRole('combobox', { name: 'Bloque', exact: true }).selectOption('7');
  await expect(metric(page, 'Margen')).toContainText('50.000');
  await page.getByRole('combobox', { name: 'Bloque', exact: true }).selectOption('8');
  await expect(page.getByRole('heading', { name: 'Bloque S', exact: true })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Bloque N', exact: true })).toHaveCount(0);
});
