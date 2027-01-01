import { expect, test, type Page, type Route } from '@playwright/test';

const farm = { id: 21, name: 'Finca de prueba' };
const field = { id: 2, name: 'Norte', farm };
const block = { id: 5, code: 'B5', crop: 'Banano', field };
const sensor = { id: 9, name: 'Sonda B5', active: true, block };
const reading = { id: 'sensor-1-1', sectorId: 1, recordedAt: '2026-12-30T14:00:00Z', value: 18,
  unit: 'VWC_PERCENT', depthCm: 20, source: 'SENSOR', instrument: sensor.name };
const check = { id: 7, version: 0, sectorId: 1, sensorDeviceId: sensor.id, checkedOn: '2026-12-30',
  calibrationStatus: 'VALID', technician: 'QA' };
const sector = { id: 1, blockId: block.id, name: 'Goteo norte', areaHa: 2, system: 'Goteo', waterSource: 'Pozo',
  unit: reading.unit, depthCm: 20, maxAgeHours: 24, technicalBasis: 'Ensayo', version: 0, condition: 'IN_RANGE',
  lowerBound: 16, upperBound: 21, latest: reading, sensorDeviceId: sensor.id, createdBy: 1, createdAt: '2026-01-01T12:00:00Z' };
const plan = { id: 3, sectorId: 1, scheduledOn: '2026-12-31', scheduledTime: '14:00', durationMinutes: 60,
  volumeM3: 5, status: 'SCHEDULED', actualVolumeM3: 0, actualDurationMinutes: 0, version: 0 };
const initial = { sectors: [sector], measurements: [reading], sensorChecks: [check], plans: [plan], executions: [] };
const failedCheck = { ...check, calibrationStatus: 'FAILED', version: 1 };
const afterFailure = { ...initial, sectors: [{ ...sector, condition: 'NO_DATA', latest: null }],
  measurements: [{ ...reading, calibrationFailed: true }], sensorChecks: [failedCheck] };

async function openIrrigation(page: Page) {
  await page.clock.setFixedTime(new Date('2026-12-30T15:00:00Z'));
  await page.addInitScript(() => sessionStorage.setItem('agrovision.live', 'true'));
  const responses: Record<string, unknown> = {
    '/auth/me': { user: { id: 1, name: 'QA', email: 'qa@example.com' },
      memberships: [{ farmId: farm.id, farmName: farm.name, role: 'SUPERVISOR' }] },
    '/auth/csrf': { token: 'test-token', headerName: 'X-CSRF-TOKEN' },
    '/farms': [farm], '/fields': [field], '/blocks': [block], '/sensors': [sensor], '/irrigation': initial,
    '/irrigation/plans': { items: [plan], nextCursor: null, total: 1 },
    '/irrigation/plans/3/task': { ...plan, taskId: 12, taskStatus: 'pending' },
  };
  await page.route('**/api/v1/**', route => {
    const path = new URL(route.request().url()).pathname.slice('/api/v1'.length);
    return route.fulfill({ json: responses[path] ?? [] });
  });
  await page.goto('/#irrigation');
  await expect(page.getByRole('button', { name: 'Ver Goteo norte' })).toBeVisible();
}

async function saveCalibration(page: Page, respond: (route: Route) => Promise<void>) {
  await page.route('**/api/v1/irrigation/sensor-checks/7', async route => {
    expect(route.request().method()).toBe('PATCH');
    expect(route.request().postDataJSON()).toMatchObject({ calibrationStatus: 'FAILED', version: 0 });
    await respond(route);
  });
  await page.getByRole('button', { name: 'Infraestructura', exact: true }).click();
  await page.getByRole('row').filter({ hasText: 'Vigente' }).getByRole('button', { name: 'Editar' }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByRole('combobox', { name: 'Estado de calibración' }).selectOption('FAILED');
  await dialog.getByRole('button', { name: 'Guardar', exact: true }).click();
}

async function openSources(page: Page) {
  await page.getByRole('button', { name: 'Probar Water AI' }).click();
  const dialog = page.getByRole('dialog', { name: 'Water AI · Humedad del suelo' });
  await dialog.getByRole('button', { name: 'Simulación libre' }).click();
  return dialog.getByLabel('Origen de la humedad').locator('option');
}

test('CR-001 removes cached Water AI readings after a calibration conflict, even when reload fails', async ({ page }) => {
  await openIrrigation(page);
  const before = await openSources(page);
  await expect(before.filter({ hasText: sector.name })).toHaveJSProperty('disabled', false);
  await page.getByRole('button', { name: 'Cerrar', exact: true }).click();
  await page.route('**/api/v1/irrigation?*', route => route.fulfill({ status: 503, json: {} }));
  await saveCalibration(page, route => route.fulfill({ status: 409, json: { detail: 'La verificación del sensor cambió' } }));
  await expect(page.getByText(/La verificación del sensor cambió/)).toBeVisible();
  await page.getByRole('dialog').getByRole('button', { name: 'Cancelar' }).click();
  await expect(await openSources(page)).toHaveText(['Entrada manual']);
  await expect(page.getByLabel('Humedad volumétrica (%)')).toBeEditable();
});

test('CR-001 imports only the refreshed value after a calibration conflict is recovered', async ({ page }) => {
  await openIrrigation(page);
  const manual = { ...reading, id: 2, source: 'MANUAL', value: 21, recordedAt: '2026-12-30T13:00:00Z' };
  await page.route('**/api/v1/irrigation?*', route => route.fulfill({ json: {
    ...afterFailure, sectors: [{ ...sector, latest: manual }], measurements: [...afterFailure.measurements, manual],
  } }));
  await saveCalibration(page, route => route.fulfill({ status: 409, json: { detail: 'La verificación del sensor cambió' } }));
  await expect(page.getByText(/La verificación del sensor cambió/)).toBeVisible();
  await page.getByRole('dialog').getByRole('button', { name: 'Cancelar' }).click();
  const sources = await openSources(page);
  await page.getByLabel('Origen de la humedad').selectOption({ label: await sources.filter({ hasText: sector.name }).innerText() });
  await expect(page.getByLabel('Humedad volumétrica (%)')).toHaveValue('21');
});

async function holdTaskRefresh(page: Page) {
  let release!: () => void;
  const hold = new Promise<void>(resolve => { release = resolve; });
  const irrigation = '**/api/v1/irrigation?*';
  await page.route(irrigation, async route => {
    await hold;
    await route.fulfill({ json: initial, headers: { 'X-Test-Snapshot': 'old' } });
  }, { times: 1 });
  await page.route('**/api/v1/auth/me', route => route.fulfill({ status: 503, json: {} }), { times: 1 });
  await page.getByRole('button', { name: 'Programación', exact: true }).click();
  const taskRead = page.waitForRequest(irrigation);
  await page.getByRole('button', { name: 'Generar tarea', exact: true }).click();
  await taskRead;
  await expect(page.getByText('El registro se guardó. Recarga para actualizar la vista.')).toBeVisible();
  return async () => {
    const older = page.waitForResponse(response => response.headers()['x-test-snapshot'] === 'old');
    release();
    await (await older).finished();
  };
}

test('CR-002 a delayed task refresh cannot restore a reading after calibration fails', async ({ page }) => {
  await openIrrigation(page);
  const deliverOldSnapshot = await holdTaskRefresh(page);
  await page.route('**/api/v1/irrigation?*', route => route.fulfill({ json: afterFailure }));
  await saveCalibration(page, route => route.fulfill({ json: failedCheck }));
  const current = page.getByRole('row').filter({ hasText: 'Fallida' });
  await expect(current).toBeVisible();
  await deliverOldSnapshot();
  const sources = await openSources(page);
  await expect(sources.filter({ hasText: sector.name })).toHaveJSProperty('disabled', true);
  await page.getByRole('dialog').getByRole('button', { name: 'Cerrar', exact: true }).click();
  await expect(current).toBeVisible();
});

test('CR-002 a delayed response cannot re-enable imports if the latest reload failed', async ({ page }) => {
  await openIrrigation(page);
  const deliverOldSnapshot = await holdTaskRefresh(page);
  await page.route('**/api/v1/irrigation?*', route => route.fulfill({ status: 503, json: {} }));
  await saveCalibration(page, route => route.fulfill({ json: failedCheck }));
  await expect(page.getByRole('dialog')).not.toBeVisible();
  await expect(page.getByText('El registro se guardó. Recarga para actualizar la vista.')).toBeVisible();
  await deliverOldSnapshot();
  await expect(await openSources(page)).toHaveText(['Entrada manual']);
});
