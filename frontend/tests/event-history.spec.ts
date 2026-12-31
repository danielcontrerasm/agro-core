import { expect, test } from '@playwright/test';
import { summarizeWaterUsage } from '../src/lib/analytics';
import { mockEventHistory } from './support/event-history';

const farm = { id: 1, name: 'Finca con historial' };
const field = { id: 1, name: 'Norte', farm };
const block = { id: 1, code: 'A', field, crop: 'banana' };
const events = Array.from({ length: 120 }, (_, index) => ({
  id: 120 - index, eventType: index % 4 ? 'IRRIGATION_EVENT' : 'SCOUTING_OBSERVATION', notes: `Labor ${120 - index}`,
  occurredAt: new Date(Date.UTC(2026, 0, 10) - index * 3_600_000).toISOString(), createdByUserId: 1, block,
}));

async function openFarm(page: import('@playwright/test').Page) {
  const otherRequests: string[] = [];
  await page.addInitScript(() => sessionStorage.setItem('agrovision.live', 'true'));
  await page.route('**/api/v1/**', async route => {
    const path = new URL(route.request().url()).pathname.slice('/api/v1'.length);
    otherRequests.push(path);
    const responses: Record<string, unknown> = {
      '/auth/me': { user: { id: 1, name: 'Operador', email: 'operador@example.com' }, memberships: [{ farmId: 1, farmName: farm.name, role: 'SUPERVISOR' }] },
      '/farms': [farm], '/fields': [field], '/blocks': [block],
      '/analytics/dashboard': { blocks: 1, openAlerts: 0 },
      '/analytics/water-usage': { farmId: 1, sectors: [], summary: summarizeWaterUsage([]) },
    };
    return route.fulfill({ json: responses[path] ?? [] });
  });
  return { otherRequests, historyRequests: await mockEventHistory(page, events) };
}

test('the dashboard shows totals of the whole history without downloading it', async ({ page }) => {
  const { otherRequests, historyRequests } = await openFarm(page);
  await page.goto('/#dashboard');

  await expect(page.locator('.dashboard-empty-summary')).toContainText('120');
  await expect(page.locator('.activity-row')).toHaveCount(3);
  await expect(page.getByText('Observaciones sanitarias').locator('..')).toContainText('30');
  expect(otherRequests).not.toContain('/events');
  expect(historyRequests.every(query => query.get('farmId') === '1' && Number(query.get('limit')) <= 3)).toBeTruthy();
});

test('the activity history loads more pages, filters on the server and exports every record', async ({ page }) => {
  const { historyRequests } = await openFarm(page);
  await page.goto('/#reports');
  await page.getByRole('button', { name: 'Historial', exact: true }).click();
  const rows = page.getByRole('button', { name: /^Ver actividad/ });
  await expect(rows).toHaveCount(50);
  await expect(page.getByText('Mostrando 50 de 120 registros')).toBeVisible();

  const download = page.waitForEvent('download');
  await page.getByRole('button', { name: 'Exportar CSV', exact: true }).click();
  const chunks: Buffer[] = [];
  for await (const chunk of await (await download).createReadStream()) chunks.push(chunk as Buffer);
  expect(Buffer.concat(chunks).toString('utf8').trim().split('\r\n')).toHaveLength(121);

  await page.getByRole('button', { name: 'Cargar más', exact: true }).click();
  await expect(rows).toHaveCount(100);
  await page.getByRole('button', { name: 'Cargar más', exact: true }).click();
  await expect(rows).toHaveCount(120);
  await expect(page.getByRole('button', { name: 'Cargar más', exact: true })).toHaveCount(0);

  await page.getByRole('combobox', { name: 'Actividad', exact: true }).selectOption('SCOUTING_OBSERVATION');
  await expect(rows).toHaveCount(30);
  await page.getByLabel('Desde', { exact: true }).fill('2026-01-09');
  await expect.poll(() => historyRequests.at(-1)?.get('from')).toBeTruthy();
  expect(historyRequests.at(-1)?.getAll('eventType')).toEqual(['SCOUTING_OBSERVATION']);
});

test('a failed history says so and can be retried', async ({ page }) => {
  await openFarm(page);
  let failing = true;
  await page.route('**/api/v1/events/history?**', route => failing
    ? route.fulfill({ status: 503, json: { detail: 'Historial temporalmente no disponible' } }) : route.fallback());
  await page.goto('/#reports');
  await page.getByRole('button', { name: 'Historial', exact: true }).click();
  await expect(page.getByText('No se pudo cargar el historial')).toBeVisible();
  await expect(page.getByText('Cada registro es una semilla')).toHaveCount(0);
  failing = false;
  await page.getByRole('button', { name: 'Reintentar', exact: true }).click();
  await expect(page.getByRole('button', { name: /^Ver actividad/ })).toHaveCount(50);
});

test('registering an activity keeps the history open with its filters and shows the new record', async ({ page }) => {
  await openFarm(page);
  const saved = { ...events[0], id: 121, eventType: 'IRRIGATION_EVENT', notes: 'Riego recién registrado' };
  const history = [...events];
  await page.route('**/api/v1/auth/csrf', route => route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'test-token' } }));
  await mockEventHistory(page, history);
  await page.route('**/api/v1/events', route => {
    history.unshift(saved);
    return route.fulfill({ status: 201, json: saved });
  });
  await page.goto('/#reports');
  await page.getByRole('button', { name: 'Historial', exact: true }).click();
  const activity = page.getByRole('combobox', { name: 'Actividad', exact: true });
  await activity.selectOption('IRRIGATION_EVENT');

  await page.getByRole('button', { name: 'Registrar actividad', exact: true }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByRole('combobox', { name: 'Tipo de actividad', exact: true }).selectOption('IRRIGATION_EVENT');
  await dialog.getByRole('combobox', { name: 'Bloque', exact: true }).selectOption({ label: 'A' });
  await dialog.getByRole('button', { name: 'Registrar actividad', exact: true }).click();

  await expect(dialog).toHaveCount(0);
  await expect(page.getByText(saved.notes, { exact: true })).toBeVisible();
  await expect(activity).toHaveValue('IRRIGATION_EVENT');
});
