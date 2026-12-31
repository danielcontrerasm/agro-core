import { expect, test, type Page } from '@playwright/test';
import type { IrrigationSector } from '../src/lib/irrigation';
import { mockEventHistory } from './support/event-history';

const openWater = (page: Page) => page.getByRole('button', { name: 'Probar Water AI' });
const waterDialog = (page: Page) => page.getByRole('dialog', { name: 'Water AI · Humedad del suelo' });

test('Water AI loads on demand, hides the next measurement and reuses trial conditions locally', async ({ page, isMobile }, testInfo) => {
  const requests: string[] = [];
  let loaded = false;
  page.on('request', request => {
    if (request.url().includes('/api/v1/')) requests.push(request.url());
    if (new URL(request.url()).pathname.endsWith('/lib/waterSimulation.ts')) loaded = true;
  });
  await page.goto('/#irrigation');
  const open = openWater(page);
  await expect(open).toBeEnabled();
  expect(loaded).toBe(false);
  await open.focus();
  await page.keyboard.press('Enter');
  const dialog = waterDialog(page);
  const node = dialog.getByLabel('Nodo de medición');
  const week = dialog.getByLabel('Semana de referencia');
  await expect(node.locator('option')).toHaveCount(26);
  await expect(week.locator('option')).toHaveCount(5);
  expect(loaded).toBe(true);
  await page.context().setOffline(true);
  if (!isMobile) {
    await expect(page.locator('.irrigation-map-legend')).toBeVisible();
    const dialogOnTop = await dialog.evaluate(modal => {
      const legend = document.querySelector('.irrigation-map-legend')!.getBoundingClientRect();
      const bounds = modal.getBoundingClientRect();
      const left = Math.max(legend.left, bounds.left, 0);
      const right = Math.min(legend.right, bounds.right, innerWidth);
      const top = Math.max(legend.top, bounds.top, 0);
      const bottom = Math.min(legend.bottom, bounds.bottom, innerHeight);
      if (left >= right || top >= bottom) throw new Error('La leyenda y el diálogo no coinciden en la pantalla.');
      return modal.contains(document.elementFromPoint((left + right) / 2, (top + bottom) / 2));
    });
    expect(dialogOnTop, 'El diálogo debe cubrir la leyenda del mapa').toBe(true);
  }
  await node.selectOption('1');
  await week.selectOption('2024-08-19');
  const forecast = dialog.getByRole('region', { name: 'Pronóstico de humedad a siete días' });
  const reveal = forecast.getByRole('button', { name: 'Revelar medición' });
  await expect(forecast.locator('dd')).toHaveText(['19,268 %', '19,171 %']);
  await expect(forecast).not.toContainText('Medición observada');
  await reveal.click();
  await expect(forecast.locator('[aria-live] dt')).toHaveText(['Medición observada', 'Error de LightGBM', 'Error al repetir']);
  await expect(forecast.locator('[aria-live] dd')).toHaveText(['19,313 %', '0,0447 pp', '0,1421 pp']);
  await week.selectOption('2024-08-26');
  await expect(forecast).not.toContainText('Medición observada');
  await reveal.click();
  await expect(forecast).toContainText('Medición observada');
  await node.selectOption('9');
  await expect(week).toHaveValue('2024-08-26');
  await expect(dialog.getByText('Fuera del rango de entrenamiento')).toBeVisible();
  await expect(forecast).not.toContainText('Medición observada');
  await expect(forecast).not.toContainText('Error de LightGBM');
  await dialog.getByText('Comparar los 130 pares del ensayo').click();
  await expect(dialog.getByRole('table', { name: 'Validación del ensayo de Varela' }).locator('tbody tr')).toHaveCount(2);
  await dialog.screenshot({ path: testInfo.outputPath('water-varela.png') });
  expect(await dialog.evaluate(element => element.scrollWidth <= element.clientWidth + 1)).toBeTruthy();

  await dialog.getByRole('button', { name: 'Ajustar condiciones' }).click();
  const moisture = dialog.getByLabel('Humedad volumétrica (%)');
  const temperature = dialog.getByLabel('Temperatura del suelo (°C)');
  await expect(moisture).toHaveValue(/\d/);
  await expect(temperature).toHaveValue(/\d/);
  await dialog.getByRole('button', { name: 'Calcular estimación' }).click();
  const result = dialog.getByRole('region', { name: 'Resultado de la simulación' });
  await expect(result.locator('dd')).toHaveText(['23,047 %', '23,156 %', '-0,1098 pp']);
  await expect(result).toContainText('Fuera del rango de entrenamiento');
  await dialog.screenshot({ path: testInfo.outputPath('water-libre.png') });
  expect(await dialog.evaluate(element => element.scrollWidth <= element.clientWidth + 1)).toBeTruthy();
  await temperature.fill('');
  await expect(result).not.toBeVisible();
  await page.keyboard.press('Escape');
  await expect(open).toBeFocused();
  expect(requests).toEqual([]);
});

test('free simulation validates manual inputs and withdraws an estimate when the demo reading expires', async ({ page }) => {
  await page.clock.install({ time: new Date('2026-12-30T15:00:00Z') });
  await page.goto('/#irrigation');
  await openWater(page).click();
  const dialog = waterDialog(page);
  await dialog.getByRole('button', { name: 'Simulación libre' }).click();
  const source = dialog.getByLabel('Origen de la humedad');
  const moisture = dialog.getByLabel('Humedad volumétrica (%)');
  const temperature = dialog.getByLabel('Temperatura del suelo (°C)');
  const calculate = dialog.getByRole('button', { name: 'Calcular estimación' });
  const result = dialog.getByRole('region', { name: 'Resultado de la simulación' });

  await expect(source.locator('option:checked')).toHaveText('Entrada manual');
  await expect(source.locator('option:checked')).toHaveJSProperty('disabled', false);
  for (const field of [moisture, temperature]) {
    await expect(field).toHaveValue('');
    await expect(field).toHaveJSProperty('required', true);
  }
  for (const [value, valid] of [['-0.1', false], ['0', true], ['100', true], ['100.1', false]] as const) {
    await moisture.fill(value);
    expect(await moisture.evaluate(input => input.matches(':valid')), `Humedad ${value} %`).toBe(valid);
  }
  await moisture.fill('19');
  await temperature.fill('30');
  await calculate.click();
  await expect(result).toContainText('%');
  await moisture.clear();
  await expect(result).not.toBeVisible();

  const sector = source.locator('option').filter({ hasText: 'Sector demo 2' });
  await expect(sector).toHaveJSProperty('disabled', false);
  await source.selectOption({ label: await sector.innerText() });
  await expect(moisture).toHaveValue('29');
  await expect(moisture).toHaveJSProperty('readOnly', true);
  await temperature.fill('30');
  await calculate.click();
  await expect(result).toContainText('Fuera del rango de entrenamiento');

  // The demo reading is two hours old and its maximum age is 24 hours.
  await page.clock.fastForward(23 * 60 * 60 * 1000);
  await expect(dialog.getByRole('alert')).toContainText('Medición antigua');
  await expect(sector).toHaveJSProperty('disabled', true);
  await expect(calculate).toBeDisabled();
  await expect(result).not.toBeVisible();
  await source.selectOption({ label: 'Entrada manual' });
  await expect(moisture).toBeEditable();
  await expect(moisture).toHaveValue('');
  await expect(temperature).toHaveValue('');
  await expect(dialog.getByRole('alert')).not.toBeVisible();
});

test('CR-003 accepts both displayed weekly change limits and warns just outside them', async ({ page }) => {
  await page.goto('/#irrigation');
  await openWater(page).click();
  const dialog = waterDialog(page);
  await dialog.getByRole('button', { name: 'Simulación libre' }).click();
  await dialog.getByLabel('Humedad volumétrica (%)').fill('19');
  await dialog.getByLabel('Temperatura del suelo (°C)').fill('30');
  const result = dialog.getByRole('region', { name: 'Resultado de la simulación' });
  const change = dialog.getByLabel('Cambio de humedad (pp)');
  for (const [value, outside] of [['-0.4043', true], ['-0.4042', false], ['0.4097', false], ['0.4098', true]] as const) {
    await change.fill(value);
    await dialog.getByRole('button', { name: 'Calcular estimación' }).click();
    await expect(result).toBeVisible();
    const warning = result.getByText('Fuera del rango de entrenamiento');
    if (outside) {
      await expect(warning).toBeVisible();
      await expect(result.getByRole('listitem')).toContainText('Cambio de humedad (pp)');
    } else {
      await expect(warning, `Cambio semanal ${value} pp`).not.toBeVisible();
    }
  }
});

test('Water AI can retry a failed simulator download', async ({ page }) => {
  await page.route('**/lib/waterSimulation.ts*', route => route.abort(), { times: 1 });
  await page.goto('/#irrigation');
  await openWater(page).click();
  const dialog = waterDialog(page);
  await expect(dialog.getByRole('alert')).toBeVisible();
  await dialog.getByRole('button', { name: 'Reintentar' }).click();
  await expect(dialog.getByLabel('Nodo de medición')).toBeVisible();
});

async function mockConnectedWorker(page: Page) {
  await page.clock.install({ time: new Date('2026-12-30T15:00:00Z') });
  const farms = [{ id: 21, name: 'Finca norte' }, { id: 22, name: 'Finca sur' }];
  const fields = farms.map(farm => ({ id: farm.id, name: farm.name, farm }));
  const blocks = fields.map(field => ({ id: field.id, code: 'B' + field.id, crop: 'Banano', field }));
  blocks.push({ id: 31, code: 'N-UNO', crop: 'Banano', field: fields[0] },
    { id: 32, code: 'N-DOS', crop: 'Banano', field: fields[0] });
  const reading = { id: 1, sectorId: 1, recordedAt: '2026-12-30T14:00:00Z', value: 28,
    unit: 'VWC_PERCENT', depthCm: 20, source: 'SENSOR', instrument: 'Sonda' } as const;
  const north: IrrigationSector = { id: 1, blockId: 21, name: 'Sector norte', areaHa: 2, system: 'Goteo',
    waterSource: 'Pozo', unit: 'VWC_PERCENT', depthCm: 20, maxAgeHours: 24, technicalBasis: 'Ensayo',
    version: 0, condition: 'IN_RANGE', lowerBound: 20, upperBound: 35, latest: reading,
    createdBy: 1, createdAt: '2026-01-01T12:00:00Z' };
  const sectors: IrrigationSector[] = [
    north,
    { ...north, id: 2, name: 'Tensiómetro', unit: 'KPA', latest: { ...reading, sectorId: 2, unit: 'KPA' } },
    { ...north, id: 3, name: 'Lectura antigua', condition: 'STALE',
      latest: { ...reading, sectorId: 3, recordedAt: '2026-12-29T14:00:00Z' } },
    { ...north, id: 4, name: 'Sonda fallida', latest: { ...reading, sectorId: 4, calibrationFailed: true } },
    { ...north, id: 5, name: 'Sector sur', blockId: 22, latest: { ...reading, sectorId: 5, value: 31 } },
    { ...north, id: 41, name: 'Sector espejo', blockId: 31, latest: { ...reading, id: 41, sectorId: 41 } },
    { ...north, id: 42, name: 'Sector espejo', blockId: 32, latest: { ...reading, id: 42, sectorId: 42 } },
  ];
  const calls: string[] = [];
  await page.addInitScript(() => sessionStorage.setItem('agrovision.live', 'true'));
  await page.route('**/api/v1/**', async route => {
    const url = new URL(route.request().url());
    calls.push(url.pathname);
    expect(route.request().method()).toBe('GET');
    let json: unknown = [];
    if (url.pathname.endsWith('/auth/me')) json = { user: { id: 1, name: 'QA', email: 'qa@example.com' },
      memberships: farms.map(farm => ({ farmId: farm.id, farmName: farm.name, role: 'WORKER' })) };
    else if (url.pathname.endsWith('/auth/csrf')) json = { token: 'test-token', headerName: 'X-CSRF-TOKEN' };
    else if (url.pathname.endsWith('/farms')) json = farms;
    else if (url.pathname.endsWith('/fields')) json = fields;
    else if (url.pathname.endsWith('/blocks')) json = blocks;
    else if (url.pathname.endsWith('/irrigation')) {
      const farmId = Number(url.searchParams.get('farmId'));
      const selected = sectors.filter(sector => blocks.some(block => block.id === sector.blockId && block.field.farm.id === farmId));
      json = { sectors: selected, measurements: selected.map(sector => sector.latest), plans: [], executions: [] };
    }
    await route.fulfill({ json });
  });
  await mockEventHistory(page);
  await page.goto('/#irrigation');
  return calls;
}

test('CR-004 withdraws a sector estimate exactly one millisecond after its age limit', async ({ page }) => {
  await mockConnectedWorker(page);
  await expect(page.getByRole('button', { name: 'Ver Sector norte' })).toBeVisible();
  // The 24-hour limit includes exactly 14:00 UTC on the day after this reading.
  await page.clock.pauseAt(new Date('2026-12-31T13:59:59Z'));
  await openWater(page).click();
  const dialog = waterDialog(page);
  await dialog.getByRole('button', { name: 'Simulación libre' }).click();
  const source = dialog.getByLabel('Origen de la humedad');
  const sector = source.locator('option').filter({ hasText: 'Sector norte' });
  await source.selectOption({ label: await sector.innerText() });
  await dialog.getByLabel('Temperatura del suelo (°C)').fill('30');
  const calculate = dialog.getByRole('button', { name: 'Calcular estimación' });
  await calculate.click();
  const result = dialog.getByRole('region', { name: 'Resultado de la simulación' });
  await expect(result).toBeVisible();
  await page.clock.runFor(1000);
  await expect(result).toBeVisible();
  await expect(calculate).toBeEnabled();
  await page.clock.runFor(1);
  await expect(result).not.toBeVisible();
  await expect(dialog.getByRole('alert')).toContainText('Medición antigua');
  await expect(sector).toHaveJSProperty('disabled', true);
  await expect(calculate).toBeDisabled();
});

test('CR-005 distinguishes same-name sectors by visible block code and sector ID', async ({ page }) => {
  await mockConnectedWorker(page);
  await expect(page.getByRole('button', { name: 'Ver Sector norte' })).toBeVisible();
  await openWater(page).click();
  const dialog = waterDialog(page);
  await dialog.getByRole('button', { name: 'Simulación libre' }).click();
  const source = dialog.getByLabel('Origen de la humedad');
  const twins = source.locator('option').filter({ hasText: 'Sector espejo' });
  await expect(twins).toHaveCount(2);
  for (const [block, id] of [['N-UNO', '41'], ['N-DOS', '42']]) {
    const option = twins.filter({ hasText: block });
    await expect(option).toContainText('#' + id);
    await source.selectOption({ label: await option.innerText() });
    await expect(source).toHaveValue(id);
    await expect(dialog.getByLabel('Humedad volumétrica (%)')).toHaveValue('28');
  }
});

test('a connected worker can only import current, reliable VWC from the selected farm', async ({ page, isMobile }) => {
  const calls = await mockConnectedWorker(page);
  const search = page.getByLabel('Buscar sector', { exact: true });
  await search.fill('norte');
  await expect(page.getByRole('button', { name: 'Ver Sector norte' })).toBeVisible();
  calls.length = 0;
  await openWater(page).click();
  const dialog = waterDialog(page);
  const free = dialog.getByRole('button', { name: 'Simulación libre' });
  await free.click();
  const source = dialog.getByLabel('Origen de la humedad');
  const option = (name: string) => source.locator('option').filter({ hasText: name });
  await expect(option('Entrada manual')).toHaveJSProperty('disabled', false);
  await expect(option('Sector norte')).toHaveJSProperty('disabled', false);
  await expect(option('Sector sur')).toHaveCount(0);
  for (const name of ['Tensiómetro', 'Lectura antigua', 'Sonda fallida']) {
    await expect(option(name)).toHaveJSProperty('disabled', true);
  }
  await source.selectOption({ label: await option('Sector norte').innerText() });
  await expect(dialog.getByLabel('Humedad volumétrica (%)')).toHaveValue('28');
  await dialog.getByLabel('Temperatura del suelo (°C)').fill('28');
  await dialog.getByRole('button', { name: 'Calcular estimación' }).click();
  await expect(dialog.getByRole('region', { name: 'Resultado de la simulación' })).toContainText('%');
  await dialog.getByRole('button', { name: 'Cerrar', exact: true }).click();
  await expect(search).toHaveValue('norte');
  expect(calls).toEqual([]);

  if (!isMobile) {
    await page.getByLabel('Seleccionar finca').selectOption('22');
    await expect(page.getByRole('button', { name: 'Ver Sector sur' })).toBeVisible();
    await openWater(page).click();
    await free.click();
    await expect(option('Sector sur')).toHaveJSProperty('disabled', false);
    await expect(option('Sector norte')).toHaveCount(0);
    await expect(dialog.getByRole('region', { name: 'Resultado de la simulación' })).not.toBeVisible();
  }
});

test('a failed refresh after saving a measurement keeps old readings out of Water AI', async ({ page }) => {
  await mockConnectedWorker(page);
  await expect(page.getByRole('button', { name: 'Ver Sector norte' })).toBeVisible();
  await page.route('**/api/v1/irrigation/measurements', route =>
    route.fulfill({ status: 201, json: { ...route.request().postDataJSON(), id: 8, source: 'MANUAL' } }));
  await page.route('**/api/v1/irrigation?*', route => route.fulfill({ status: 503, json: {} }));
  await page.getByRole('button', { name: 'Sectores', exact: true }).click();
  await page.getByRole('button', { name: 'Nueva medición', exact: true }).click();
  const editor = page.getByRole('dialog');
  await editor.getByLabel('Valor de humedad', { exact: true }).fill('21');
  await editor.getByLabel('Instrumento o método', { exact: true }).fill('Sonda');
  await editor.getByRole('button', { name: 'Guardar', exact: true }).click();
  await expect(page.getByText('El registro se guardó. Recarga para actualizar la vista.')).toBeVisible();
  await openWater(page).click();
  const dialog = waterDialog(page);
  await dialog.getByRole('button', { name: 'Simulación libre' }).click();
  await expect(dialog.getByLabel('Origen de la humedad').locator('option')).toHaveText(['Entrada manual']);
  await expect(dialog.getByLabel('Humedad volumétrica (%)')).toBeEditable();
});
