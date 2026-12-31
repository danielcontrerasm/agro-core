import { expect, test, type Page } from '@playwright/test';
import { mockEventHistory } from './support/event-history';

const farm = { id: 1, name: 'Finca con historial' };
const field = { id: 1, name: 'Norte', farm };
const block = { id: 1, code: 'A', field, crop: 'banana' };
const sector = { id: 1, blockId: 1, name: 'Sector norte', areaHa: 2, system: 'Goteo', waterSource: 'Pozo', unit: 'KPA',
  depthCm: 20, maxAgeHours: 24, technicalBasis: 'Ensayo', version: 0, condition: 'NO_DATA', createdBy: 1, createdAt: '2020-01-01T12:00:00Z' };
const south = { ...sector, id: 2, name: 'Sector sur' };
const basePlan = { sectorId: 1, scheduledTime: '08:00:00', durationMinutes: 60, volumeM3: 10, assigneeId: 1, justification: 'Humedad medida',
  instructions: 'Leer el contador', status: 'SCHEDULED', version: 1, actualVolumeM3: 10, actualDurationMinutes: 60, taskId: 9,
  taskStatus: 'completed', createdBy: 1, createdAt: '2020-01-01T12:00:00Z' };
const plans = Array.from({ length: 120 }, (_, index) => ({ ...basePlan, id: 120 - index, sectorId: index % 4 ? 1 : 2,
  scheduledOn: new Date(Date.UTC(2026, 5, 1) - index * 86_400_000).toISOString().slice(0, 10) }));
const executions = plans.flatMap(plan => [0, 1].map(part => ({ id: plan.id * 2 - part, planId: plan.id, sectorId: plan.sectorId, eventId: plan.id * 2 - part,
  startedAt: `${plan.scheduledOn}T1${4 - part}:00:00Z`, endedAt: `${plan.scheduledOn}T1${4 - part}:30:00Z`, interruptionMinutes: 0,
  volumeMode: part ? 'FLOW' : 'METER', durationMinutes: 30, volumeM3: 5, createdBy: 1, createdAt: plan.createdAt })));
const overdue = { ...basePlan, id: 500, scheduledOn: '2021-03-04', actualVolumeM3: 0, actualDurationMinutes: 0, taskStatus: 'pending' };
const exceeded = { ...basePlan, id: 501, scheduledOn: '2022-05-06', actualVolumeM3: 14 };
const dayPlan = { ...basePlan, id: 502, scheduledOn: '2026-06-10', volumeM3: 7, actualVolumeM3: 0, actualDurationMinutes: 0, taskStatus: 'pending' };

async function openFarm(page: Page) {
  const requests: URL[] = [];
  await page.clock.setFixedTime(new Date('2026-06-02T15:00:00Z'));
  await page.addInitScript(() => sessionStorage.setItem('agrovision.live', 'true'));
  await page.route('**/api/v1/**', route => {
    const url = new URL(route.request().url());
    const path = url.pathname.slice('/api/v1'.length);
    const query = url.searchParams;
    if (path.startsWith('/irrigation')) requests.push(url);
    const ofSector = <T extends { sectorId: number }>(items: T[]) => items.filter(item => !query.has('sectorId') || item.sectorId === Number(query.get('sectorId')));
    const pageOf = <T>(items: T[]) => {
      const start = Number(query.get('cursor') ?? 0);
      const end = start + Number(query.get('limit'));
      return { items: items.slice(start, end), nextCursor: end < items.length ? String(end) : null };
    };
    const responses: Record<string, () => unknown> = {
      '/auth/me': () => ({ user: { id: 1, name: 'QA', email: 'qa@example.com' }, memberships: [{ farmId: 1, farmName: farm.name, role: 'SUPERVISOR' }] }),
      '/farms': () => [farm], '/fields': () => [field], '/blocks': () => [block],
      '/irrigation': () => {
        const onDay = query.get('summaryDate') === '2026-06-10';
        const day = { plans: [overdue, exceeded, ...(onDay ? [dayPlan] : [])],
          // 23:30 on June 10 in Colombia.
          executions: [executions[0], ...(onDay ? [{ ...executions[1], id: 900, endedAt: '2026-06-11T04:30:00Z', volumeM3: 3 }] : [])] };
        return query.has('include') ? day : { sectors: [sector, south], measurements: [], ...day };
      },
      '/irrigation/plans': () => ({ ...pageOf(ofSector(plans)), total: query.has('cursor') ? null : ofSector(plans).length }),
      '/irrigation/executions': () => {
        const selected = ofSector(executions);
        return { ...pageOf(selected), totals: query.has('cursor') ? null : { count: selected.length, volumeM3: selected.length * 5,
          durationMinutes: selected.length * 30, sectorCount: new Set(selected.map(item => item.sectorId)).size, meteredCount: selected.length / 2 } };
      },
      '/irrigation/plans/120': () => ({ ...plans[0], sectorSnapshot: { ...south, system: 'Goteo anterior' } }),
    };
    return route.fulfill({ json: responses[path]?.() ?? [] });
  });
  await mockEventHistory(page);
  await page.goto('/#irrigation');
  await expect(page.getByRole('button', { name: 'Ver Sector norte' })).toBeVisible();
  return requests;
}

const listings = (requests: URL[]) => requests.filter(url => url.pathname.endsWith('/irrigation'));

test('the summary asks only for its date and keeps old overdue turns and variances', async ({ page }) => {
  const requests = await openFarm(page);
  await expect(page.getByText('Programación #500 pendiente')).toBeVisible();
  await expect(page.getByText('Desviación en programación #501')).toBeVisible();
  await expect(page.getByRole('row').filter({ hasText: 'Sector sur' })).toContainText(/1 de jun|1 jun/);
  expect(listings(requests).every(url => url.searchParams.has('summaryDate'))).toBeTruthy();
  expect(requests.filter(url => url.pathname.endsWith('/plans') || url.pathname.endsWith('/executions'))).toEqual([]);
});

test('changing the date loads only its plans and executions and a failure is not shown as zero', async ({ page, isMobile }) => {
  test.skip(isMobile, 'La página de Riego no muestra la fecha de trabajo en móvil.');
  const requests = await openFarm(page);
  let failing = true;
  await page.route('**/api/v1/irrigation?*summaryDate=2026-06-10*', route => failing
    ? route.fulfill({ status: 503, json: { detail: 'Riego temporalmente no disponible' } }) : route.fallback());
  const consumption = page.locator('.module-kpi').filter({ hasText: 'Consumo registrado' });
  await page.getByLabel('Fecha de trabajo', { exact: true }).fill('2026-06-10');
  await expect(page.getByRole('alert')).toContainText('Riego temporalmente no disponible');
  await expect(consumption).toContainText('—');
  failing = false;
  await page.getByRole('button', { name: 'Reintentar', exact: true }).click();
  await expect(consumption).toContainText('3 m³');
  await expect(page.locator('.module-kpi').filter({ hasText: 'Volumen pendiente' })).toContainText('7 m³');
  expect(listings(requests).at(-1)?.searchParams.get('include')).toBe('PLANS,EXECUTIONS');
});

test('plans load by pages and their detail brings the configuration of the sector', async ({ page }) => {
  await openFarm(page);
  await page.getByRole('button', { name: 'Programación', exact: true }).click();
  const rows = page.getByRole('button', { name: /^Ver programación/ });
  await expect(rows).toHaveCount(50);
  await expect(page.getByText('Mostrando 50 de 120 programaciones')).toBeVisible();
  await page.getByRole('button', { name: 'Cargar más', exact: true }).click();
  await expect(rows).toHaveCount(100);
  await page.getByRole('button', { name: 'Ver programación 120', exact: true }).click();
  await expect(page.getByRole('dialog', { name: 'Programación #120' })).toContainText('Goteo anterior');
  await page.getByRole('dialog').getByRole('button', { name: 'Cerrar', exact: true }).click();
  await page.getByRole('combobox', { name: 'Filtrar sector' }).selectOption('2');
  await expect(rows).toHaveCount(30);
  await expect(page.getByRole('button', { name: 'Cargar más', exact: true })).toHaveCount(0);
});

test('executions total and export the whole history from their first page', async ({ page }) => {
  await openFarm(page);
  await page.getByRole('button', { name: 'Ejecuciones', exact: true }).click();
  const rows = page.getByRole('button', { name: /^Ver ejecución/ });
  await expect(rows).toHaveCount(50);
  await expect(page.locator('.irrigation-execution-metrics')).toContainText('1.200 m³');
  await expect(page.locator('.irrigation-execution-metrics')).toContainText('240');
  await expect(page.locator('.irrigation-execution-methods')).toContainText('120');

  const download = page.waitForEvent('download');
  await page.getByRole('button', { name: 'Exportar CSV', exact: true }).click();
  const chunks: Buffer[] = [];
  for await (const chunk of await (await download).createReadStream()) chunks.push(chunk as Buffer);
  const lines = Buffer.concat(chunks).toString('utf8').trim().split('\r\n');
  expect(lines).toHaveLength(241);
  expect(lines[1]).toContain('Sector sur');
  expect(lines[240]).toContain('Sector norte');

  await page.getByRole('button', { name: 'Ver ejecución 240', exact: true }).click();
  await expect(page.getByRole('dialog')).toContainText('Sector sur');
  await expect(page.getByRole('dialog')).toContainText('Programación #120');
});

test('a failed history says so and can be retried', async ({ page }) => {
  await openFarm(page);
  let failing = true;
  await page.route('**/api/v1/irrigation/*?*', route => failing
    ? route.fulfill({ status: 503, json: { detail: 'Historial temporalmente no disponible' } }) : route.fallback());
  await page.getByRole('button', { name: 'Programación', exact: true }).click();
  await expect(page.getByRole('alert')).toContainText('Historial temporalmente no disponible');
  await expect(page.getByText('Sin programaciones para la selección actual.')).toHaveCount(0);
  await page.getByRole('button', { name: 'Ejecuciones', exact: true }).click();
  await expect(page.getByRole('alert')).toContainText('Historial temporalmente no disponible');
  await expect(page.getByText('Aún no hay ejecuciones en esta selección')).toHaveCount(0);
  failing = false;
  await page.getByRole('button', { name: 'Reintentar', exact: true }).click();
  await expect(page.getByRole('button', { name: /^Ver ejecución/ })).toHaveCount(50);
});

test('a turn that only its page has receives a task and shows it after the reload', async ({ page }) => {
  await openFarm(page);
  let saved = { ...plans[0], taskId: undefined as number | undefined, taskStatus: undefined as string | undefined,
    actualVolumeM3: 0, actualDurationMinutes: 0 };
  await page.route('**/api/v1/irrigation/plans?*', route => route.fulfill({ json: { items: [saved], nextCursor: null, total: 1 } }));
  await page.route('**/api/v1/irrigation/plans/120', route => route.fulfill({ json: { ...saved, sectorSnapshot: south } }));
  await page.route('**/api/v1/irrigation/plans/120/task', route => {
    saved = { ...saved, taskId: 77, taskStatus: 'pending', version: 2 };
    return route.fulfill({ json: saved });
  });
  await page.getByRole('button', { name: 'Programación', exact: true }).click();
  await page.getByRole('button', { name: 'Ver programación 120', exact: true }).click();
  const detail = page.getByRole('dialog', { name: 'Programación #120' });
  await detail.getByRole('button', { name: 'Generar tarea', exact: true }).click();
  await expect(detail).toContainText('#77');
  await expect(detail.getByRole('button', { name: 'Registrar ejecución', exact: true })).toBeVisible();
  await detail.getByRole('button', { name: 'Cerrar', exact: true }).click();
  await expect(page.getByRole('row').filter({ hasText: 'Sector sur' })).toContainText('Tarea #77');
});

test('loading more while a reload arrives keeps the reloaded rows', async ({ page }) => {
  await openFarm(page);
  let saved = { ...plans[0], taskId: undefined as number | undefined, taskStatus: undefined as string | undefined,
    actualVolumeM3: 0, actualDurationMinutes: 0 };
  let holdReload = false;
  const release: Array<() => void> = [];
  await page.route('**/api/v1/irrigation/plans?*', async route => {
    const cursor = Number(new URL(route.request().url()).searchParams.get('cursor') ?? 0);
    if (holdReload) await new Promise<void>(resolve => { release[cursor ? 1 : 0] = resolve; });
    const all = [saved, ...plans.slice(1)];
    await route.fulfill({ json: { items: all.slice(cursor, cursor + 50), nextCursor: cursor + 50 < all.length ? String(cursor + 50) : null,
      total: cursor ? null : all.length } });
  });
  await page.route('**/api/v1/irrigation/plans/120/task', route => {
    saved = { ...saved, taskId: 77, taskStatus: 'pending', version: 2 };
    holdReload = true;
    return route.fulfill({ json: saved });
  });
  await page.getByRole('button', { name: 'Programación', exact: true }).click();
  const first = page.getByRole('row').filter({ has: page.getByRole('button', { name: 'Ver programación 120', exact: true }) });
  await first.getByRole('button', { name: 'Generar tarea', exact: true }).click();
  await expect(page.getByText('Registro de riego guardado.')).toBeVisible();
  await expect.poll(() => Boolean(release[0])).toBeTruthy();
  await page.getByRole('button', { name: 'Cargar más', exact: true }).click();
  await expect.poll(() => Boolean(release[1])).toBeTruthy();
  release[0]();
  await expect(first).toContainText('Tarea #77');
  release[1]();
  await expect(page.getByRole('button', { name: /^Ver programación/ })).toHaveCount(100);
  await expect(first).toContainText('Tarea #77');
});
