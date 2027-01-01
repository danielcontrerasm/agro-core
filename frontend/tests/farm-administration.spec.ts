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

test('closing an unconfirmed expense form reloads the month', async ({ page }) => {
  const saved: unknown[] = [];
  await openLive(page, 'ADMIN', 'costs', async (route, path) => {
    if (path === '/finances') await json(route, financeMonth(new URL(route.request().url()).searchParams.get('month')!, saved));
    else if (path === '/finances/entries') { saved.push(jornal); await route.abort('connectionreset'); }
    else if (path === '/finances/entries/7') {
      saved[0] = { ...jornal, description: 'Jornal corregido', version: 1 };
      await route.abort('connectionreset');
    } else return false;
    return true;
  });

  await page.getByRole('button', { name: 'Registrar movimiento' }).click();
  const form = page.getByRole('dialog', { name: 'Registrar movimiento' });
  await form.getByLabel('Valor (COP)').fill('125000');
  await form.getByLabel('Descripción').fill('Jornal de poda');
  await form.getByRole('button', { name: 'Guardar movimiento' }).click();
  await expect(form.getByRole('alert')).toBeVisible();
  await form.getByRole('button', { name: 'Cancelar' }).click();
  await page.getByRole('button', { name: 'Editar Jornal de poda' }).click();

  const editor = page.getByRole('dialog', { name: 'Editar movimiento' });
  await editor.getByLabel('Descripción').fill('Jornal corregido');
  await editor.getByLabel('Motivo de la corrección').fill('Factura revisada');
  await editor.getByRole('button', { name: 'Guardar movimiento' }).click();
  await expect(editor.getByRole('alert')).toContainText('Cierra este formulario');
  await editor.getByRole('button', { name: 'Cerrar' }).click();
  await expect(page.getByRole('button', { name: 'Editar Jornal corregido' })).toBeVisible();
});

test('an edit without changes is not sent and the history tells when versions are missing', async ({ page }) => {
  let writes = 0;
  const entry = { ...jornal, version: 3 };
  const unrecorded = { ...jornal, id: 9, description: 'Transporte', version: 1 };
  const complete = { ...jornal, id: 10, description: 'Flete', version: 1 };
  const change = { id: 1, correctedAt: '2026-11-07T12:00:00Z', correctedByUserId: 42, correctedByName: 'Ana Prueba', reason: 'Factura revisada', before: { ...jornal, amount: 1000 }, after: jornal };
  await openLive(page, 'ADMIN', 'costs', async (route, path) => {
    if (path === '/finances') await json(route, financeMonth(new URL(route.request().url()).searchParams.get('month')!, [entry, unrecorded, complete]));
    else if (path === '/finances/entries/7') { writes++; await json(route, entry); }
    else if (path === '/finances/entries/9/corrections') await json(route, []);
    else if (/^\/finances\/entries\/\d+\/corrections$/.test(path)) await json(route, [change]);
    else return false;
    return true;
  });

  await page.getByRole('button', { name: 'Editar Jornal de poda' }).click();
  const editor = page.getByRole('dialog', { name: 'Editar movimiento' });
  await editor.getByLabel('Motivo de la corrección').fill('Revisión');
  await editor.getByRole('button', { name: 'Guardar movimiento' }).click();
  await expect(editor.getByRole('alert')).toHaveText('No hay cambios para guardar.');
  expect(writes).toBe(0);
  await editor.getByRole('button', { name: 'Cancelar' }).click();

  const history = page.getByRole('dialog', { name: 'Correcciones del movimiento' });
  const missing = 'no conservan sus valores';
  for (const [description, corrections, isIncomplete] of [['Jornal de poda', 1, true], ['Transporte', 0, true], ['Flete', 1, false]] as const) {
    await page.getByRole('button', { name: `Ver correcciones de ${description}` }).click();
    await expect(history.getByRole('status')).toHaveCount(0);
    await expect(history.getByRole('article')).toHaveCount(corrections);
    await expect(history.getByText(missing)).toHaveCount(isIncomplete ? 1 : 0);
    await history.getByRole('button', { name: 'Cerrar' }).click();
  }
});

test('correcting an expense asks for a reason and its history shows the previous values', async ({ page }, testInfo) => {
  let saved = { ...jornal };
  const writes: unknown[] = [];
  const applied = { ...jornal, id: 8, category: 'FERTILIZERS', amount: 750, description: 'Fertilización · Urea', version: 1, sourceType: 'FERTILIZATION_APPLICATION', sourceId: 3 };
  let failHistory = true;
  await openLive(page, 'ADMIN', 'costs', async (route, path) => {
    const request = route.request();
    if (path === '/finances') await json(route, financeMonth(new URL(request.url()).searchParams.get('month')!, [saved, applied]));
    else if (path === '/finances/entries/7' && request.method() === 'PATCH') {
      const body = request.postDataJSON();
      writes.push(body);
      saved = { ...saved, ...body.entry, fieldName: null, blockCode: null, version: 1 };
      await json(route, saved);
    } else if (path === '/finances/entries/7/corrections') {
      if (failHistory) { await json(route, { detail: 'Fallo de prueba' }, 500); return true; }
      await json(route, [{ id: 1, correctedAt: '2026-11-07T02:30:00Z', correctedByUserId: 42, correctedByName: 'Ana Prueba', reason: 'Factura revisada', before: jornal, after: saved }]);
    } else if (path === '/finances/entries/8/corrections') {
      await json(route, [{ id: 1, correctedAt: '2026-11-07T12:00:00Z', correctedByUserId: 42, correctedByName: 'Ana Prueba', reason: 'Bitácora revisada', before: { ...applied, amount: 1000 }, after: applied }]);
    } else return false;
    return true;
  });

  await expect(page.getByRole('button', { name: 'Ver correcciones de Jornal de poda' })).toHaveCount(0);
  await page.getByRole('button', { name: 'Editar Jornal de poda' }).click();
  const editor = page.getByRole('dialog', { name: 'Editar movimiento' });
  await editor.getByLabel('Valor (COP)').fill('110000');
  await editor.getByLabel('Campo').selectOption('0');
  const reason = editor.getByLabel('Motivo de la corrección');
  await reason.fill('   ');
  await editor.getByRole('button', { name: 'Guardar movimiento' }).click();
  await expect(editor.getByRole('alert')).toHaveText('Indica el motivo de la corrección.');
  await reason.fill(' Factura revisada ');
  await editor.getByRole('button', { name: 'Guardar movimiento' }).click();
  await expect(editor).toHaveCount(0);
  expect(writes).toEqual([expect.objectContaining({ version: 0, reason: 'Factura revisada' })]);

  await page.getByRole('button', { name: 'Ver correcciones de Jornal de poda' }).click();
  const history = page.getByRole('dialog', { name: 'Correcciones del movimiento' });
  await expect(history.getByRole('alert')).toContainText('No se pudieron cargar');
  failHistory = false;
  await history.getByRole('alert').getByRole('button', { name: 'Reintentar' }).click();
  await expect(history.getByRole('article')).toContainText('Ana Prueba');
  // 02:30 UTC is still the previous day in Colombia.
  await expect(history.getByRole('article')).toContainText('6/11/2026');
  await expect(history).toContainText('Factura revisada');
  await expect(history.getByRole('listitem')).toHaveCount(2);
  await expect(history.getByRole('listitem').filter({ hasText: 'Valor' })).toContainText(/Antes: COP\s125\.000\. Después: COP\s110\.000/);
  await expect(history.getByRole('listitem').filter({ hasText: 'Ubicación' })).toContainText('Antes: División 1 · A. Después: Sin ubicación vinculada');
  await page.screenshot({ path: testInfo.outputPath('finance-corrections.png') });
  await history.getByRole('button', { name: 'Cerrar' }).click();
  await page.screenshot({ path: testInfo.outputPath('finance-entries.png'), fullPage: true });

  await page.getByRole('button', { name: 'Ver correcciones de Fertilización · Urea' }).click();
  await expect(history).toContainText('Bitácora revisada');
  await expect(history.getByRole('listitem')).toHaveCount(1);
});

const stock = (balance: number, entries: unknown[]) => ({
  products: [{ id: 21, code: 'UREA', name: 'Urea', category: 'Fertilizantes', unit: 'kg', minimum: 0, available: balance, balance, lowStock: false }],
  lots: [{ id: 31, productId: 21, code: 'LOTE-1', expiresOn: null, balance, status: 'AVAILABLE', hasUnitCost: false }],
  movements: { entries, nextBeforeId: null },
});

test('a stock adjustment asks for a reason and the history keeps it after a lost response', async ({ page }, testInfo) => {
  const received: Record<string, unknown>[] = [];
  await openLive(page, 'SUPERVISOR', 'inventory', async (route, path) => {
    if (path === '/inventory/adjustments') {
      received.push(route.request().postDataJSON());
      if (received.length === 1) await route.abort('connectionreset');
      else await json(route, {}, 201);
    } else if (path === '/inventory') {
      await json(route, received.length < 2 ? stock(10, []) : stock(7.5, [{
        id: 1, lotId: 31, direction: 'OUT', quantity: 2.5, balanceAfter: 7.5, reference: null, notes: null, createdAt: '2026-11-07T12:00:00Z',
        createdByUserId: 42, createdBy: 'Ana Prueba', appliedOn: null, adjustmentReason: 'Conteo físico',
      }]));
    } else return false;
    return true;
  });

  await page.getByRole('button', { name: 'Lotes', exact: true }).click();
  await page.getByRole('button', { name: 'Ajustar existencias del lote LOTE-1' }).click();
  const dialog = page.getByRole('dialog', { name: 'Ajustar existencias' });
  await expect(dialog).toContainText('Saldo actual 10 kg');
  await dialog.getByLabel('Tipo de ajuste').selectOption('OUT');
  await dialog.getByLabel('Cantidad').fill('2.5');
  await dialog.getByLabel('Motivo del ajuste').fill('   ');
  await dialog.getByRole('button', { name: 'Guardar' }).click();
  await expect(dialog.getByRole('alert')).toHaveText('Indica el motivo del ajuste.');
  await dialog.getByLabel('Motivo del ajuste').fill('Conteo físico');
  await page.screenshot({ path: testInfo.outputPath('stock-adjustment.png') });
  await dialog.getByRole('button', { name: 'Guardar' }).click();
  await expect(dialog.getByRole('alert')).toContainText('Se perdió la conexión');
  await dialog.getByRole('button', { name: 'Guardar' }).click();
  await expect(dialog).toHaveCount(0);

  expect(received).toHaveLength(2);
  expect(received[1]).toEqual(received[0]);
  expect(received[0]).toMatchObject({ farmId: farm.id, lotId: 31, direction: 'OUT', quantity: '2.5', expectedBalance: 10, reason: 'Conteo físico' });
  const row = page.getByRole('row').filter({ hasText: 'Ajuste · Salida' });
  await expect(row).toContainText('Conteo físico');
  await expect(row).toContainText('Ana Prueba');
  await page.getByRole('button', { name: 'Lotes', exact: true }).click();
  await page.screenshot({ path: testInfo.outputPath('stock-lots.png'), fullPage: true });
});

test('an adjustment over an outdated balance is rejected and closing the form shows the current one', async ({ page }) => {
  let isRejected = false;
  await openLive(page, 'SUPERVISOR', 'inventory', async (route, path) => {
    if (path === '/inventory/adjustments') {
      isRejected = true;
      await json(route, { detail: 'El saldo del lote cambió.' }, 409);
    } else if (path === '/inventory') await json(route, stock(isRejected ? 6 : 10, []));
    else return false;
    return true;
  });

  await page.getByRole('button', { name: 'Lotes', exact: true }).click();
  await page.getByRole('button', { name: 'Ajustar existencias del lote LOTE-1' }).click();
  const dialog = page.getByRole('dialog', { name: 'Ajustar existencias' });
  await dialog.getByLabel('Tipo de ajuste').selectOption('OUT');
  await dialog.getByLabel('Cantidad').fill('4');
  await dialog.getByLabel('Motivo del ajuste').fill('Conteo físico');
  await dialog.getByRole('button', { name: 'Guardar' }).click();
  await expect(dialog.getByRole('alert')).toHaveText('El saldo del lote cambió.');
  await dialog.getByRole('button', { name: 'Cancelar' }).click();
  await page.getByRole('button', { name: 'Ajustar existencias del lote LOTE-1' }).click();
  await expect(dialog).toContainText('Saldo actual 6 kg');
});

test('a worker reads the stock history and its reasons without costs or actions', async ({ page }) => {
  const movement = { lotId: 31, direction: 'OUT', reference: null, notes: null, createdAt: '2026-11-07T12:00:00Z', createdByUserId: 42, createdBy: 'Ana Prueba' };
  await openLive(page, 'WORKER', 'inventory', async (route, path) => {
    if (path !== '/inventory') return false;
    await json(route, stock(10, [
      { ...movement, id: 2, quantity: 1, balanceAfter: 10, appliedOn: null, adjustmentReason: 'Derrame' },
      { ...movement, id: 1, quantity: 2, balanceAfter: 11, appliedOn: '2026-11-06', adjustmentReason: null },
    ]));
    return true;
  });
  await page.getByRole('button', { name: 'Lotes', exact: true }).click();
  await expect(page.getByRole('row').filter({ hasText: 'LOTE-1' })).toContainText('10 kg');
  await expect(page.getByRole('button', { name: /Ajustar existencias/ })).toHaveCount(0);
  await expect(page.getByRole('columnheader', { name: 'Costo unitario' })).toHaveCount(0);
  await page.getByRole('button', { name: 'Movimientos', exact: true }).click();
  await expect(page.getByRole('row').filter({ hasText: 'Ajuste · Salida' })).toContainText('Derrame');
  await expect(page.getByRole('row').filter({ hasText: 'Aplicado el' })).toBeVisible();
  await expect(page.getByRole('columnheader', { name: 'Costo de aplicación' })).toHaveCount(0);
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
