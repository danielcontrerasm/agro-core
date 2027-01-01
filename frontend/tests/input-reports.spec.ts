import { expect, test, type Page } from '@playwright/test';
import { readFile } from 'node:fs/promises';

const section = (page: Page, name: string) => page.getByLabel('Secciones').getByRole('button', { name, exact: true });
const fitsTheWindow = (page: Page) => page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth + 1);

async function exportedLines(page: Page, panel: string) {
  const downloading = page.waitForEvent('download');
  await page.locator('.panel').filter({ hasText: panel }).getByRole('button', { name: 'Exportar CSV', exact: true }).click();
  return (await readFile((await (await downloading).path())!, 'utf8')).trim().split('\r\n');
}

async function openReports(page: Page) {
  const state = { inventoryFails: false, requested: [] as URL[] };
  const field = { id: 1, name: 'Campo QA', farm: { id: 1, name: 'Finca QA' } };
  await page.addInitScript(() => sessionStorage.setItem('agrovision.live', 'true'));
  await page.route('**/api/v1/**', async route => {
    const url = new URL(route.request().url());
    const period = { farmId: 1, from: url.searchParams.get('from'), until: url.searchParams.get('until'), previousFrom: '2026-01-29', previousUntil: '2026-02-28' };
    state.requested.push(url);
    let body: unknown = [];
    if (url.pathname.endsWith('/auth/me')) body = { user: { id: 1, name: 'Persona QA', email: 'qa@test.local' }, memberships: [{ farmId: 1, farmName: 'Finca QA', role: 'WORKER' }] };
    if (url.pathname.endsWith('/farms')) body = [{ id: 1, name: 'Finca QA' }];
    if (url.pathname.endsWith('/fields')) body = [field];
    if (url.pathname.endsWith('/blocks')) body = [{ id: 7, code: 'N', crop: 'Banano', field }];
    if (url.pathname.endsWith('/farm-report')) { await route.fulfill({ status: 503, contentType: 'application/json', body: '{}' }); return; }
    if (url.pathname.endsWith('/nutrition-report')) body = { ...period,
      products: [{ product: 'Urea', unit: 'kg', current: { applications: 2, quantity: 14.5 }, previous: { applications: 1, quantity: 29 } },
        { product: 'Foliar', unit: 'L', current: { applications: 1, quantity: 7 }, previous: { applications: 0, quantity: 0 } }],
      blocks: [{ blockId: 7, blockCode: 'N', fieldName: 'Campo QA', product: 'Urea', unit: 'kg', use: { applications: 2, quantity: 14.5 } }] };
    if (url.pathname.endsWith('/inventory-report')) {
      if (state.inventoryFails) { await route.fulfill({ status: 500, contentType: 'application/json', body: '{"detail":"Fallo de prueba"}' }); return; }
      body = { ...period, products: [{ productId: 3, code: 'UREA', name: 'Urea granulada', category: 'Fertilizantes', unit: 'kg', entries: 40, exits: 8.125,
        previousEntries: 0, previousExits: 9, available: 12, minimum: 20, lowStock: true }] };
    }
    await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(body) });
  });
  await page.goto('/#reports');
  return state;
}

test('the nutrition report keeps kg and liters apart and exports products and blocks', async ({ page }) => {
  const state = await openReports(page);
  await section(page, 'Nutrición').click();
  await page.getByRole('combobox', { name: 'Bloque', exact: true }).selectOption('7');
  await expect(page.locator('.module-kpi').filter({ hasText: 'Fertilizante aplicado (kg)' })).toContainText('14,5 kg');
  await expect(page.locator('.module-kpi').filter({ hasText: 'Fertilizante aplicado (kg)' })).toContainText('-50%');
  await expect(page.locator('.module-kpi').filter({ hasText: 'Fertilizante aplicado (L)' })).toContainText('7 L');
  await expect.poll(() => state.requested.some(url => url.pathname.endsWith('/nutrition-report') && url.searchParams.get('blockId') === '7')).toBe(true);
  expect(await exportedLines(page, 'Fertilizante por producto')).toHaveLength(3);
  const lines = await exportedLines(page, 'Fertilizante por bloque');
  expect(lines).toHaveLength(2);
  expect(lines[1]).toContain('"Campo QA","N","Urea","kg","2","14.5"');
  expect(await fitsTheWindow(page)).toBeTruthy();
});

test('a late answer for the previous filter does not replace the report on screen', async ({ page }) => {
  await openReports(page);
  let release = () => {};
  const held = new Promise<void>(resolve => { release = resolve; });
  await page.route('**/nutrition-report?*', async route => {
    const parameters = new URL(route.request().url()).searchParams;
    const ofBlock = parameters.get('blockId') === '7';
    if (ofBlock) await held;
    await route.fulfill({ json: { farmId: 1, from: parameters.get('from'), until: parameters.get('until'), previousFrom: '2026-01-29', previousUntil: '2026-02-28', blocks: [],
      products: [{ product: ofBlock ? 'Urea del bloque' : 'Urea de la finca', unit: 'kg', current: { applications: 1, quantity: 1 }, previous: { applications: 0, quantity: 0 } }] } });
  });
  await section(page, 'Nutrición').click();
  await expect(page.getByRole('row').filter({ hasText: 'Urea de la finca' })).toBeVisible();
  const block = page.getByRole('combobox', { name: 'Bloque', exact: true });
  const requested = page.waitForRequest(request => request.url().includes('nutrition-report') && request.url().includes('blockId=7'));
  const answered = page.waitForResponse(response => response.url().includes('nutrition-report') && response.url().includes('blockId=7'));
  await block.selectOption('7');
  await requested;
  await expect(page.getByRole('row').filter({ hasText: 'Urea de la finca' })).toHaveCount(0);
  await block.selectOption('0');
  await expect(page.getByRole('row').filter({ hasText: 'Urea de la finca' })).toBeVisible();
  release();
  await (await answered).finished();
  await expect(page.getByRole('row').filter({ hasText: 'Urea de la finca' })).toBeVisible();
  await expect(page.getByRole('row').filter({ hasText: 'Urea del bloque' })).toHaveCount(0);
});

test('the inventory report covers the whole farm and recovers from a failure', async ({ page }) => {
  const state = await openReports(page);
  state.inventoryFails = true;
  await section(page, 'Nutrición').click();
  await page.getByRole('combobox', { name: 'Bloque', exact: true }).selectOption('7');
  await section(page, 'Inventario').click();
  await expect(page.getByRole('alert').filter({ hasText: 'Fallo de prueba' })).toBeVisible();
  state.inventoryFails = false;
  await page.getByRole('button', { name: 'Reintentar' }).click();

  const row = page.getByRole('row').filter({ hasText: 'Urea granulada' });
  await expect(row).toContainText('8,125 kg');
  await expect(row).toContainText('Bajo el mínimo');
  const block = page.getByRole('combobox', { name: 'Bloque', exact: true });
  await expect(block).toBeDisabled();
  await expect(block).toHaveValue('0');
  await expect(page.locator('.report-print-heading')).toContainText('Toda la finca');
  expect(state.requested.filter(url => url.pathname.endsWith('/inventory-report')).every(url => !url.searchParams.has('blockId'))).toBe(true);
  expect((await exportedLines(page, 'Movimientos y existencias'))[1]).toContain('"UREA","Urea granulada","Fertilizantes","kg","40","8.125"');
  expect(await fitsTheWindow(page)).toBeTruthy();

  await section(page, 'Nutrición').click();
  await expect(block).toHaveValue('7');
});

test('the demonstration explains the missing movements and the empty nutrition report', async ({ page }) => {
  await page.goto('/#reports');
  await section(page, 'Inventario').click();
  await expect(page.getByText('La demostración no guarda movimientos de inventario.')).toBeVisible();
  await section(page, 'Nutrición').click();
  await expect(page.getByText('No hay aplicaciones de fertilizante en este periodo ni en el anterior.')).toBeVisible();
});
