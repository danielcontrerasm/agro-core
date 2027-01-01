import { expect, test, type Page, type Route } from '@playwright/test';
import { mockEventHistory } from './support/event-history';

const farm = { id: 91, name: 'Finca de prueba' };
const field = { id: 11, name: 'División 1', farm };
const block = { id: 12, code: 'A', field };

const json = (route: Route, body: unknown, status = 200) =>
  route.fulfill({ status, contentType: 'application/json', body: JSON.stringify(body) });

/** Answers the session and the farm. Each test handles the requests of its module and returns true when it did. */
async function openLive(page: Page, role: string, hash: string, handle: (route: Route, path: string) => Promise<boolean>) {
  await page.addInitScript(() => sessionStorage.setItem('agrovision.live', 'true'));
  await page.route('**/api/v1/**', async route => {
    const path = new URL(route.request().url()).pathname.replace('/api/v1', '');
    if (await handle(route, path)) return;
    const responses: Record<string, unknown> = {
      '/auth/csrf': { token: 'qa-csrf', headerName: 'X-CSRF-TOKEN' },
      '/auth/me': { user: { id: 42, name: 'Ana Prueba', email: 'ana@example.com' }, memberships: [{ farmId: farm.id, farmName: farm.name, role }] },
      '/farms': [farm], '/fields': [field], '/blocks': [block],
      '/map/rows/disease': { type: 'FeatureCollection', features: [] },
    };
    await json(route, responses[path] ?? []);
  });
  await mockEventHistory(page);
  await page.goto(`/#${hash}`);
}

const jornal = {
  id: 7, farmId: farm.id, entryDate: '2026-11-05', type: 'EXPENSE', category: 'LABOR', amount: 125000, description: 'Jornal de poda',
  fieldId: field.id, fieldName: field.name, blockId: block.id, blockCode: block.code, version: 0, sourceType: null, sourceId: null,
};

const financeMonth = (month: string, entries: unknown[]) => ({
  farmId: farm.id, month, currency: 'COP', totals: { expenses: 125000, income: 0, margin: -125000, entryCount: entries.length },
  budget: null, expensesByCategory: [], blockMargins: [], entries,
});

test('an expense whose response was lost is retried with the same identifier', async ({ page }) => {
  const operations: string[] = [];
  await openLive(page, 'ADMIN', 'costs', async (route, path) => {
    if (path === '/finances') {
      await json(route, financeMonth(new URL(route.request().url()).searchParams.get('month')!, operations.length > 1 ? [jornal] : []));
      return true;
    }
    if (path !== '/finances/entries') return false;
    operations.push(route.request().postDataJSON().operationId);
    if (operations.length === 1) await route.abort('connectionreset');
    else await json(route, jornal, 201);
    return true;
  });

  await page.getByRole('button', { name: 'Registrar movimiento' }).click();
  const dialog = page.getByRole('dialog', { name: 'Registrar movimiento' });
  await dialog.getByLabel('Valor (COP)').fill('125000');
  await dialog.getByLabel('Descripción').fill('Jornal de poda');
  await dialog.getByRole('button', { name: 'Guardar movimiento' }).click();
  await expect(dialog.getByRole('alert')).toContainText('confirmar si quedó registrado');
  await dialog.getByRole('button', { name: 'Guardar movimiento' }).click();
  await expect(dialog).toHaveCount(0);

  expect(operations).toHaveLength(2);
  expect(operations[1]).toBe(operations[0]);
});

for (const role of ['SUPERVISOR', 'AGRONOMIST', 'WORKER']) {
  test(`the costs page neither shows nor requests finances as ${role}`, async ({ page }) => {
    const requested: string[] = [];
    await openLive(page, role, 'costs', async (_route, path) => { requested.push(path); return false; });
    await expect(page.getByRole('heading', { name: 'Acceso restringido' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Registrar movimiento' })).toHaveCount(0);
    expect(requested.filter(path => path.startsWith('/finances'))).toEqual([]);
  });
}
