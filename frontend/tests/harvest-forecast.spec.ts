import { expect, test } from '@playwright/test';
import { mockEventHistory } from './support/event-history';

test('Harvest AI does not present demo data as a forecast', async ({ page }) => {
  const requests: string[] = [];
  page.on('request', request => { if (request.url().includes('/harvest-forecasts')) requests.push(request.url()); });
  await page.goto('/#harvest');
  const panel = page.getByRole('region', { name: /Harvest AI/ });
  await expect(panel).toContainText('Conecta tu finca');
  await expect(panel.getByRole('list')).toHaveCount(0);
  expect(requests).toEqual([]);
});

test('Harvest AI loads CatBoost on demand and compares seven synthetic weeks offline', async ({ page }, testInfo) => {
  const requests: string[] = [];
  page.on('request', request => { if (request.url().includes('/api/v1/')) requests.push(request.url()); });
  let release!: () => void;
  const pending = new Promise<void>(resolve => { release = resolve; });
  let loaded = false;
  await page.route('**/lib/harvestSimulation.ts*', async route => {
    loaded = true;
    await pending;
    await route.continue();
  });
  await page.goto('/#harvest');
  const open = page.getByRole('button', { name: 'Probar CatBoost' });
  await expect(open).toBeVisible();
  expect(loaded).toBe(false);
  await open.focus();
  await page.keyboard.press('Enter');
  const dialog = page.getByRole('dialog', { name: 'CatBoost · Datos sintéticos' });
  await expect(dialog.getByRole('status')).toContainText('Cargando CatBoost');
  release();
  const scenario = dialog.getByRole('combobox', { name: 'Escenario' });
  const crop = dialog.getByLabel('Cultivo');
  const farm = dialog.getByLabel('Finca de prueba');
  const cutoff = dialog.getByLabel('Fecha de corte');
  await expect(crop).toHaveValue('Banano');
  await expect(farm).toHaveValue('SIM-B17');
  await expect(cutoff.locator('option')).toHaveCount(46);
  await expect(cutoff).toHaveValue('2025-11-09');
  const rows = dialog.getByRole('table', { name: 'Comparación semanal con datos sintéticos' }).locator('tbody tr');
  await expect(rows).toHaveCount(7);
  await expect(scenario).toHaveValue('compare');
  await expect(rows.first().getByRole('cell')).toHaveText(['671,43', '716,38', '718,08']);
  const v1 = dialog.getByRole('region', { name: /V1 · Historial/ });
  const v2 = dialog.getByRole('region', { name: /V2 · Historial/ });
  await expect(v1).toContainText('83,19 kg');
  await expect(v1).toContainText('10,42 %');
  await expect(v2).toContainText('93,41 kg');
  await expect(v2).toContainText('11,7 %');
  const close = dialog.getByRole('button', { name: 'Cerrar' });
  const validation = dialog.getByText('Comparar resultados en las cuatro fincas de banano');
  await expect(close).toBeFocused();
  await page.keyboard.press('Shift+Tab');
  await expect(validation).toBeFocused();
  await page.keyboard.press('Tab');
  await expect(close).toBeFocused();
  await page.keyboard.press('Tab');
  await expect(scenario).toBeFocused();
  await page.keyboard.press('Tab');
  await expect(crop).toBeFocused();
  const conditions = dialog.getByText('Variables de V2 en la semana de corte');
  await conditions.click();
  await expect(dialog.locator('.simulation-conditions dd')).toHaveText([
    '28,18 °C', '46 mm', '38,85 %', '0 mm', '0 kg/ha', '8,78 semanas', '5,65 %',
  ]);
  await dialog.screenshot({ path: testInfo.outputPath('catboost-variables.png') });
  await conditions.click();
  await validation.click();
  const global = dialog.getByRole('table', { name: 'Error por plazo para Banano en %' });
  await expect(global.locator('tbody tr')).toHaveCount(7);
  await expect(global.locator('tbody tr').first().getByRole('cell')).toHaveText(['6,23', '5,68', '13,33']);
  await dialog.getByLabel('Medida de error').selectOption('mae');
  const mae = dialog.getByRole('table', { name: 'Error por plazo para Banano en kg' });
  await expect(mae.locator('tbody tr').first().getByRole('cell')).toHaveText(['151,72', '138,3', '324,72']);
  await dialog.evaluate(element => { element.scrollTop = element.scrollHeight; });
  await dialog.screenshot({ path: testInfo.outputPath('catboost-validation.png') });
  await validation.click();
  await scenario.selectOption('original');
  await expect(conditions).toHaveCount(0);
  await expect(validation).toHaveCount(0);
  await expect(rows.first().getByRole('cell')).toHaveText(['639,25', '723,4']);
  await expect(dialog).toContainText('68,93 kg');
  await expect(dialog).toContainText('9,05 %');
  await cutoff.selectOption('2024-12-29');
  await expect(rows.first().getByRole('cell')).toHaveText(['769,83', '757,83']);
  await crop.selectOption('Plátano');
  await expect(farm).toHaveValue('SIM-P17');
  await farm.selectOption('SIM-P18');
  await expect(rows.first().getByRole('cell')).toHaveText(['1.651,4', '1.550,78']);
  await expect(dialog).toContainText('375,61 kg');
  await expect(dialog).toContainText('32,9 %');
  await scenario.selectOption('compare');
  await expect(rows.first().getByRole('cell')).toHaveText(['1.414,2', '1.494,39', '1.206,91']);
  await expect(v1).toContainText('342,63 kg');
  await expect(v2).toContainText('461,07 kg');
  await expect(dialog.getByText('Comparar resultados en las cuatro fincas de plátano')).toBeVisible();
  expect(await dialog.evaluate(element => element.scrollWidth <= element.clientWidth + 1)).toBeTruthy();
  await dialog.evaluate(element => { element.scrollTop = 0; });
  await dialog.screenshot({ path: testInfo.outputPath('catboost.png') });
  await page.keyboard.press('Escape');
  await expect(open).toBeFocused();
  expect(requests).toEqual([]);
});

test('Harvest AI recovers from a failed CatBoost download', async ({ page }) => {
  await page.route('**/lib/harvestSimulation.ts*', route => route.abort(), { times: 1 });
  await page.goto('/#harvest');
  const open = page.getByRole('button', { name: 'Probar CatBoost' });
  await open.click();
  const dialog = page.getByRole('dialog', { name: 'CatBoost · Datos sintéticos' });
  await expect(dialog.getByRole('alert')).toContainText('No se pudo cargar el simulador');
  await dialog.getByRole('button', { name: 'Reintentar' }).click();
  await expect(dialog.getByRole('table')).toBeVisible();
});

test('Harvest AI isolates queries, handles missing history, retries and refreshes after a correction', async ({ page }, testInfo) => {
  const farm = { id: 21, name: 'Finca de prueba' };
  const farms = [farm, { id: 22, name: 'Segunda finca' }];
  const field = { id: 10, name: 'Campo norte', farm, areaHa: 10 };
  const block = { id: 11, code: 'B1', field, crop: 'Plátano' };
  const cycle = { id: 12, code: 'C1', crop: 'Plátano', blockId: block.id };
  const harvest = {
    id: 13, fieldId: field.id, blockId: block.id, cropCycleId: cycle.id, crop: 'plantain',
    actualHarvestDate: '2026-09-30', recordedAt: '2026-09-30T12:00:00Z', harvestedAreaHa: 1,
    harvestedQuantity: 40, estimatedYield: 50, yieldUnit: 'cajas', qualityGrade: 'A',
  };
  const date = (day: number) => new Date(Date.UTC(2026, 9, day)).toISOString().slice(0, 10);
  let unavailable = true;
  let corrected = false;
  let release!: () => void;
  const waiting = new Promise<void>(resolve => { release = resolve; });
  let finishLateQuery!: () => void;
  const lateQuery = new Promise<void>(resolve => { finishLateQuery = resolve; });
  await page.clock.setFixedTime(new Date('2026-10-06T12:00:00Z'));
  await page.addInitScript(() => sessionStorage.setItem('agrovision.live', 'true'));
  await page.route('**/api/v1/**', async route => {
    const url = new URL(route.request().url());
    const path = url.pathname;
    const farmId = Number(url.searchParams.get('farmId'));
    let response: unknown = [];
    if (path.endsWith('/auth/me')) response = { user: { id: 1, name: 'Persona de prueba', email: 'qa@example.com' },
      memberships: farms.map(item => ({ farmId: item.id, farmName: item.name, role: 'ADMIN' })) };
    else if (path.endsWith('/auth/csrf')) response = { token: 'test', headerName: 'X-CSRF-TOKEN' };
    else if (path.endsWith('/farms')) response = farms;
    else if (path.endsWith('/fields')) response = [field];
    else if (path.endsWith('/blocks')) response = [block];
    else if (path.endsWith('/planting')) response = { cycles: farmId === farm.id ? [cycle] : [] };
    else if (path.endsWith('/monitoring-records')) response = farmId === farm.id ? [harvest] : [];
    else if (path.endsWith('/monitoring-records/13')) {
      corrected = true;
      response = { ...harvest, ...route.request().postDataJSON() };
    } else if (path.endsWith('/analytics/harvest-forecasts')) {
      await waiting;
      if (unavailable) return route.fulfill({ status: 503, json: {} });
      const crop = url.searchParams.get('crop');
      const yieldUnit = url.searchParams.get('yieldUnit');
      if (yieldUnit === 't') await lateQuery;
      const ready = farmId === farm.id && crop === 'Plátano' && yieldUnit === 'cajas';
      const shortHistory = farmId === farm.id && crop === 'Banano' && yieldUnit === 'kg';
      response = {
        farmId, crop, yieldUnit, historyThrough: yieldUnit === 'lb' ? 'invalid' : '2026-10-04', requiredWeeks: 4,
        consecutiveWeeks: ready ? 62 : shortHistory ? 4 : farmId === farm.id ? 2 : 0,
        weeks: shortHistory ? Array.from({ length: 7 }, (_, index) => ({
          weekStart: date(5 + index * 7), weekEnd: date(11 + index * 7), quantity: 100,
          method: 'MOVING_AVERAGE', mae: null, validationWeeks: 0,
        })) : ready ? [corrected ? 105 : 95, 89, 91, 75, 84, 97, 103].map((quantity, index) => ({
          weekStart: date(5 + index * 7), weekEnd: date(11 + index * 7), quantity,
          method: ['KNN', 'LAST_WEEK', 'SEASONAL_AVERAGE'][index] ?? 'MOVING_AVERAGE',
          mae: 1.25, validationWeeks: 8,
        })) : [],
      };
    }
    await route.fulfill({ json: response });
  });
  await mockEventHistory(page);

  await page.goto('/#harvest');
  const panel = page.getByRole('region', { name: /Harvest AI/ });
  const crop = panel.getByLabel('Cultivo');
  const unit = panel.getByLabel('Unidad');
  await expect(panel.getByRole('status')).toContainText('Calculando');
  release();
  await expect(panel.getByRole('alert')).toContainText('No se pudo consultar');
  await expect(page.getByRole('button', { name: 'Registrar cosecha' })).toBeEnabled();
  unavailable = false;
  await panel.getByRole('button', { name: 'Reintentar proyección' }).click();
  await expect(crop).toHaveValue('Plátano');
  await expect(unit).toHaveValue('cajas');
  const weeks = panel.getByRole('list', { name: 'Cosecha proyectada por semana' }).getByRole('listitem');
  await expect(weeks).toHaveCount(7);
  await expect(weeks.first()).toContainText('95 cajas');
  await expect(weeks.last()).toContainText('103 cajas');
  await expect(panel).toContainText('4 de octubre de 2026');
  await crop.focus();
  await page.keyboard.press('Tab');
  await expect(unit).toBeFocused();
  await page.keyboard.press('Tab');
  await expect(panel.locator('summary')).toBeFocused();
  await page.keyboard.press('Enter');
  await expect(panel.getByText(/Semanas similares.*MAE de 1,25 cajas en 8 semanas/)).toBeVisible();
  await expect(panel.getByText(/Promedio estacional de cinco semanas/)).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth + 1)).toBeTruthy();
  await panel.screenshot({ path: testInfo.outputPath('harvest-forecast.png') });

  const simulationRequests: string[] = [];
  const monitor = (request: import('@playwright/test').Request) => {
    if (request.url().includes('/api/v1/')) simulationRequests.push(request.url());
  };
  page.on('request', monitor);
  await panel.getByRole('button', { name: 'Probar CatBoost' }).click();
  const simulation = page.getByRole('dialog', { name: 'CatBoost · Datos sintéticos' });
  await expect(simulation.getByLabel('Cultivo')).toHaveValue('Banano');
  await expect(simulation.getByRole('table')).toBeVisible();
  await simulation.getByRole('button', { name: 'Cerrar' }).click();
  await expect(crop).toHaveValue('Plátano');
  await expect(unit).toHaveValue('cajas');
  await expect(weeks.first()).toContainText('95 cajas');
  page.off('request', monitor);
  expect(simulationRequests).toEqual([]);

  await page.getByRole('button', { name: 'Editar cosecha 13' }).click();
  const editor = page.getByRole('dialog', { name: 'Editar cosecha' });
  await editor.getByLabel('Cantidad cosechada').fill('52');
  await editor.getByLabel('Motivo de la corrección').fill('Conteo repetido');
  await editor.getByRole('button', { name: 'Guardar cambios' }).click();
  await expect(weeks.first()).toContainText('105 cajas');
  await page.locator('.record-filters').getByLabel('Unidad').selectOption('kg');
  await expect(page.getByText('Sin cosechas para esta selección')).toBeVisible();
  await expect(weeks.first()).toContainText('105 cajas');

  const lateResponse = page.waitForResponse(response => response.url().includes('yieldUnit=t'));
  await unit.selectOption('t');
  await expect(panel.getByRole('status')).toContainText('Calculando');
  await expect(weeks).toHaveCount(0);
  await unit.selectOption('kg');
  await expect(panel).toContainText('2 de 4 necesarias');
  finishLateQuery();
  await lateResponse;
  await expect(panel).toContainText('este cultivo en kg');
  await expect(weeks).toHaveCount(0);
  await crop.selectOption('Banano');
  await expect(weeks.first()).toContainText('100 kg');
  await panel.locator('summary').click();
  await expect(panel.getByText(/Sin validación histórica/)).toHaveCount(7);
  await unit.selectOption('lb');
  await expect(panel.getByRole('alert')).toContainText('No se pudo consultar');
  await expect(page.getByRole('button', { name: 'Registrar cosecha' })).toBeEnabled();
  await unit.selectOption('cajas');
  await expect(panel).toContainText('este cultivo en cajas');
  if (testInfo.project.name === 'desktop') {
    await page.getByLabel('Seleccionar finca').selectOption('22');
    await expect(panel).toContainText('0 de 4 necesarias');
    await expect(unit).toHaveValue('kg');
  }
});
