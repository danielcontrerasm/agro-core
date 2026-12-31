import { test, expect, type Page } from '@playwright/test';
import { demoProfile, demoTasks } from '../src/lib/demo';
import { farmDateTimeInput } from '../src/lib/farm-business-date';
import { demoIrrigation, type IrrigationData, type IrrigationPlan } from '../src/lib/irrigation';
import { createQaFarm, signInAsNewQaUser } from './support/qa-account';
import { mockEventHistory } from './support/event-history';

test('overdue irrigation stays visible after assignment until execution or task review', async ({ page }) => {
  await page.clock.setFixedTime(new Date('2026-11-24T12:00:00-05:00'));
  const records = demoIrrigation();
  const plan = { ...records.plans[0], scheduledOn: '2026-11-24', scheduledTime: '08:00:00' };
  const assigned = { ...plan, taskId: 100, taskStatus: 'pending' };
  records.plans = [
    { ...plan, id: 1 },
    { ...assigned, id: 2, recurringScheduleId: 9 },
    { ...assigned, id: 3, taskId: 101, taskStatus: 'progress' },
    { ...assigned, id: 4, taskId: 102, taskStatus: 'blocked' },
    { ...assigned, id: 5, taskId: 103, taskStatus: 'progress', actualDurationMinutes: 15, actualVolumeM3: 3 },
    { ...assigned, id: 6, taskId: 104, taskStatus: 'review' },
    { ...assigned, id: 7, taskId: 105 },
    { ...plan, id: 8, status: 'CANCELED' },
    { ...assigned, id: 9, taskId: 106, scheduledTime: '12:00' },
    { ...assigned, id: 10, taskId: 107, scheduledTime: '13:00' },
  ];
  const completedTask = { ...demoTasks[0], id: '105', activity: 'irrigation', status: 'completed' };
  await page.addInitScript(({ records, completedTask }) => {
    localStorage.setItem('agrovision.irrigation.v1', JSON.stringify(records));
    localStorage.setItem('agrovision.tasks.v1', JSON.stringify([completedTask]));
  }, { records, completedTask });
  await page.goto('/#irrigation');
  await page.getByRole('button', { name: 'Ver todas', exact: true }).click();
  const alerts = page.locator('.irrigation-alert-center').getByText(/^Programación #\d+ pendiente$/);
  await expect(alerts).toHaveText([
    'Programación #1 pendiente', 'Programación #2 pendiente', 'Programación #3 pendiente', 'Programación #4 pendiente',
  ]);
});

async function openTwoOverdueIrrigationPlans(page: Page) {
  await page.clock.setFixedTime(new Date('2026-11-24T12:00:00-05:00'));
  const records = demoIrrigation();
  records.sectors = [records.sectors[0]];
  records.measurements = [{ ...records.measurements[0], recordedAt: '2026-11-24T10:00:00-05:00', value: 30 }];
  const basePlan = { ...records.plans[0], scheduledOn: '2026-11-24', taskStatus: 'pending' };
  records.plans = [
    { ...basePlan, id: 41, taskId: 741, scheduledTime: '07:00' },
    { ...basePlan, id: 42, taskId: 742, scheduledTime: '08:30' },
  ];
  const tasks = records.plans.map(plan => ({
    ...demoTasks[2], id: String(plan.taskId), title: `Regar el turno #${plan.id}`,
    date: plan.scheduledOn, time: plan.scheduledTime, assigneeId: plan.assigneeId,
  }));
  await page.addInitScript(({ records, tasks }) => {
    if (!localStorage.getItem('agrovision.irrigation.v1')) {
      localStorage.setItem('agrovision.irrigation.v1', JSON.stringify(records));
      localStorage.setItem('agrovision.tasks.v1', JSON.stringify(tasks));
    }
  }, { records, tasks });
  await page.goto('/#irrigation');
}

test('reviewing the second overdue alert records execution against that plan', async ({ page }) => {
  await openTwoOverdueIrrigationPlans(page);
  const alerts = page.locator('.irrigation-dashboard-alert');
  await alerts.filter({ hasText: 'Programación #42 pendiente' }).getByRole('button', { name: 'Revisar' }).click();
  const plan = page.getByRole('dialog', { name: 'Programación #42', exact: true });
  await expect(plan).toContainText('#742');
  await plan.getByRole('button', { name: 'Registrar ejecución' }).click();

  const execution = page.getByRole('dialog');
  await execution.getByLabel('Inicio real', { exact: true }).fill('2026-11-24T08:30');
  await execution.getByLabel('Fin real', { exact: true }).fill('2026-11-24T09:00');
  await execution.getByLabel('Lectura inicial del contador', { exact: true }).fill('100');
  await execution.getByLabel('Lectura final del contador', { exact: true }).fill('106');
  await execution.getByRole('button', { name: 'Guardar', exact: true }).click();
  await expect(execution).toContainText('Programación #42');
  await expect(execution).toContainText('6 m³ · Medido por contador · 30 min efectivos');
  await page.reload();
  await expect(alerts.filter({ hasText: 'Programación #41 pendiente' })).toBeVisible();
  await expect(alerts.filter({ hasText: 'Programación #42 pendiente' })).toHaveCount(0);
  await page.getByRole('button', { name: 'Ejecuciones', exact: true }).click();
  await page.getByRole('button', { name: /^Ver ejecución/ }).click();
  await expect(execution).toContainText('Programación #42');
});

test('a rain reschedule persists the reason and moves only the selected irrigation task', async ({ page }) => {
  await openTwoOverdueIrrigationPlans(page);
  await page.getByRole('button', { name: 'Ver todas', exact: true }).click();
  const alerts = page.locator('.irrigation-alert');
  await alerts.filter({ hasText: 'Programación #42 pendiente' }).getByRole('button', { name: 'Revisar' }).click();
  const plan = page.getByRole('dialog', { name: 'Programación #42', exact: true });
  await plan.getByRole('button', { name: 'Reprogramar por lluvia', exact: true }).click();
  const form = page.getByRole('dialog', { name: 'Reprogramar por lluvia', exact: true });
  await form.getByLabel('Nueva fecha', { exact: true }).fill('2026-11-25');
  await form.getByLabel('Nueva hora', { exact: true }).fill('10:45');
  const reason = 'Lluvia en el sector durante el turno de la mañana.';
  await form.getByLabel('Motivo', { exact: true }).fill(reason);
  await form.getByRole('button', { name: 'Guardar', exact: true }).click();
  await expect(plan).toContainText(reason);

  await page.reload();
  await page.getByRole('button', { name: 'Ver todas', exact: true }).click();
  await expect(alerts.filter({ hasText: 'Programación #41 pendiente' })).toBeVisible();
  await expect(alerts.filter({ hasText: 'Programación #42 pendiente' })).toHaveCount(0);
  await page.getByRole('button', { name: 'Programación', exact: true }).click();
  await page.getByRole('button', { name: 'Ver programación 42', exact: true }).click();
  await expect(plan).toContainText('Historial de reprogramaciones');
  const change = plan.getByRole('listitem').filter({ hasText: reason });
  await expect(change).toContainText('2026-11-24 08:30 → 2026-11-25 10:45');
  await expect(change).toContainText(demoProfile.user.name);

  await page.goto('/#tasks');
  const workDate = page.locator('input[aria-label^="Fecha de trabajo"]:visible');
  await workDate.fill('2026-11-24');
  await expect(page.getByRole('button', { name: /Regar el turno #41/ })).toContainText('07:00');
  await expect(page.getByRole('button', { name: /Regar el turno #42/ })).toHaveCount(0);
  await workDate.fill('2026-11-25');
  await page.getByRole('button', { name: /Regar el turno #42/ }).click();
  await expect(page.getByRole('dialog')).toContainText('2026-11-25 · 10:45');
});

test('connected rain rescheduling preserves the selected plan history and updates its original task', async ({ page }) => {
  test.skip(process.env.AGRO_LIVE_TEST !== '1', 'Requiere la API con PostgreSQL/PostGIS de QA.');
  test.setTimeout(90_000);
  await signInAsNewQaUser(page);
  await createQaFarm(page, 'Finca QA de turnos de riego');
  const farmId = Number(await page.getByLabel('Seleccionar finca').inputValue());
  const profile = await page.request.get('/api/v1/auth/me');
  await expect(profile).toBeOK();
  const { user } = await profile.json() as { user: { id: number; name: string } };
  const csrf = await page.request.get('/api/v1/auth/csrf');
  await expect(csrf).toBeOK();
  const { headerName, token } = await csrf.json();
  async function post<T = { id: number }>(path: string, data?: object): Promise<T> {
    const result = await page.request.post(`/api/v1/${path}`, { data, headers: { [headerName]: token } });
    await expect(result, path).toBeOK();
    return await result.json() as T;
  }

  const polygon = { coordinates: [[[-74.12, 10.49], [-74.10, 10.49], [-74.10, 10.51], [-74.12, 10.49]]] };
  const field = await post('fields', { farmId, name: 'Campo de riego', polygon, areaHa: 4 });
  const block = await post('blocks', { fieldId: field.id, code: 'RIE-QA', polygon, areaHa: 2 });
  const sector = await post('irrigation/sectors', { blockId: block.id, name: 'Sector de la bomba', areaHa: 2,
    system: 'Goteo', waterSource: 'Reservorio', unit: 'VWC_PERCENT', depthCm: 20, maxAgeHours: 24,
    technicalBasis: 'Mediciones a profundidad fija.' });
  const previousDate = farmDateTimeInput(new Date(Date.now() - 86_400_000)).slice(0, 10);
  const newDate = farmDateTimeInput(new Date(Date.now() + 2 * 86_400_000)).slice(0, 10);
  const assignedPlan = async (scheduledTime: string) => {
    const plan = await post('irrigation/plans', { sectorId: sector.id, scheduledOn: previousDate, scheduledTime,
      durationMinutes: 60, volumeM3: 12, assigneeId: user.id, justification: 'Programación por sector.',
      instructions: 'Registrar la lectura del contador.' });
    return post<IrrigationPlan>(`irrigation/plans/${plan.id}/task`);
  };
  const first = await assignedPlan('07:00');
  const second = await assignedPlan('08:30');
  await page.goto('/#irrigation');
  await page.reload();
  await page.getByRole('button', { name: 'Ver todas', exact: true }).click();
  const alertFor = (id: number) => page.locator('.irrigation-alert').filter({
    has: page.getByText(`Programación #${id} pendiente`, { exact: true }),
  });
  await expect(alertFor(first.id)).toBeVisible();
  await alertFor(second.id).getByRole('button', { name: 'Revisar' }).click();
  const detail = page.getByRole('dialog', { name: `Programación #${second.id}`, exact: true });
  await detail.getByRole('button', { name: 'Reprogramar por lluvia' }).click();
  const form = page.getByRole('dialog', { name: 'Reprogramar por lluvia', exact: true });
  const reason = 'La lluvia de la mañana dejó saturado el sector de la bomba.';
  await form.getByLabel('Nueva fecha', { exact: true }).fill(newDate);
  await form.getByLabel('Nueva hora', { exact: true }).fill('10:45');
  await form.getByLabel('Motivo', { exact: true }).fill(reason);
  await form.getByRole('button', { name: 'Guardar', exact: true }).click();
  await expect(detail).toContainText(reason);

  await page.reload();
  await page.getByRole('button', { name: 'Programación', exact: true }).click();
  await page.getByRole('button', { name: `Ver programación ${second.id}`, exact: true }).click();
  const change = detail.getByRole('listitem').filter({ hasText: reason });
  await expect(change).toContainText(`${previousDate} 08:30 → ${newDate} 10:45`);
  await expect(change).toContainText(user.name);
  const irrigation = await page.request.get(`/api/v1/irrigation?farmId=${farmId}`);
  await expect(irrigation).toBeOK();
  const { plans } = await irrigation.json() as IrrigationData;
  expect(plans).toHaveLength(2);
  expect(plans.find(plan => plan.id === first.id)).toEqual(first);
  expect(plans.find(plan => plan.id === second.id)).toMatchObject({ taskId: second.taskId, scheduledOn: newDate });
  const tasks = await page.request.get(`/api/v1/tasks?farmId=${farmId}`);
  await expect(tasks).toBeOK();
  const savedTasks = await tasks.json();
  expect(savedTasks).toHaveLength(2);
  expect(savedTasks).toEqual(expect.arrayContaining([
    expect.objectContaining({ id: String(first.taskId), date: previousDate, time: expect.stringMatching(/^07:00(:00)?$/) }),
    expect.objectContaining({ id: String(second.taskId), date: newDate, time: expect.stringMatching(/^10:45(:00)?$/) }),
  ]));
});

test('failed sensor readings remain in history while the sector and map use eligible moisture', async ({ page }) => {
  await page.clock.setFixedTime(new Date('2026-11-24T15:00:00Z'));
  const records = demoIrrigation();
  const sector = { ...records.sectors[0], name: 'Sector del pozo', sensorDeviceId: 9 };
  const manual = { ...records.measurements[0], id: 1, value: 28, recordedAt: '2026-11-23T18:00:00Z' };
  const sensor = { ...manual, source: 'SENSOR' as const, instrument: 'Sonda del pozo' };
  records.sectors = [sector];
  records.measurements = [
    manual,
    { ...sensor, id: 2, value: 32, recordedAt: '2026-11-22T12:00:00Z' },
    { ...sensor, id: 3, value: 98, recordedAt: '2026-11-23T00:05:00Z' },
    { ...sensor, id: 4, value: 91, recordedAt: '2026-11-24T01:00:00Z' },
  ];
  const check = { sectorId: sector.id, sensorDeviceId: 9, checkedOn: '2026-11-23' };
  records.sensorChecks = [
    { ...check, id: 1, calibrationStatus: 'VALID' },
    { ...check, id: 2, calibrationStatus: 'FAILED' },
    { ...check, id: 3, checkedOn: '2026-11-24', calibrationStatus: 'DUE' },
  ];
  await page.addInitScript(data => {
    if (!localStorage.getItem('agrovision.irrigation.v1')) localStorage.setItem('agrovision.irrigation.v1', JSON.stringify(data));
  }, records);
  await page.goto('/#irrigation');
  await page.getByRole('button', { name: 'Sectores', exact: true }).click();
  const sectorRow = page.getByRole('row').filter({ has: page.getByRole('button', { name: 'Ver sector Sector del pozo' }) });
  await expect(sectorRow).toContainText('28 % volumétrico');
  const excluded = 'Excluida por calibración fallida';
  const sensorRows = page.getByRole('row').filter({ hasText: 'Sonda del pozo' });
  await expect(sensorRows).toHaveCount(3);
  await expect(sensorRows.filter({ hasText: '98 %' })).toContainText(excluded);
  await expect(sensorRows.filter({ hasText: '91 %' })).toContainText(excluded);
  await expect(sensorRows.filter({ hasText: '32 %' })).not.toContainText(excluded);

  await page.goto('/#maps');
  await page.getByRole('button', { name: 'Humedad del suelo', exact: true }).click();
  await expect(page.getByRole('row').filter({ hasText: sector.name })).toContainText('28 % volumétrico');

  await page.goto('/#reports');
  await page.getByRole('button', { name: 'Agua', exact: true }).click();
  const report = page.locator('.water-analytics-panel');
  await expect(report).toContainText('2 lecturas de humedad');
  await expect(report.getByRole('row').filter({ hasText: sector.name })).toContainText('30 VWC_PERCENT');

  await page.goto('/#irrigation');
  await page.getByRole('button', { name: 'Infraestructura', exact: true }).click();
  await page.getByRole('row').filter({ hasText: 'Por verificar' }).getByRole('button', { name: 'Editar' }).click();
  const verification = page.getByRole('dialog');
  await verification.getByRole('combobox', { name: 'Estado de calibración', exact: true }).selectOption('VALID');
  await verification.getByRole('button', { name: 'Guardar', exact: true }).click();
  await expect(verification).not.toBeVisible();
  await page.getByRole('button', { name: 'Sectores', exact: true }).click();
  await expect(sectorRow).toContainText('91 % volumétrico');
  await expect(sensorRows.filter({ hasText: '98 %' })).toContainText(excluded);
  await expect(sensorRows.filter({ hasText: '91 %' })).not.toContainText(excluded);
});

test('sector, manual reading, programming, measured partial execution, photos and followup persist', async ({ page }) => {
  await page.goto('/#irrigation');
  await page.getByRole('button', { name: 'Sectores', exact: true }).click();
  await page.getByRole('button', { name: 'Nuevo sector', exact: true }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByLabel('Nombre del sector', { exact: true }).fill('Sector E2E');
  await dialog.getByLabel('Área del sector (ha)', { exact: true }).fill('2');
  await dialog.getByLabel('Sistema de riego', { exact: true }).fill('Goteo');
  await dialog.getByLabel('Fuente de agua', { exact: true }).fill('Reservorio de prueba');
  await dialog.getByLabel('Caudal de referencia (m³/h, opcional)', { exact: true }).fill('12');
  await dialog.getByLabel('Límite inferior (opcional)', { exact: true }).fill('21');
  await dialog.getByLabel('Límite superior (opcional)', { exact: true }).fill('33');
  await dialog.getByLabel('Fundamento técnico / motivo de configuración').fill('Configuración de prueba validada.');
  await dialog.getByRole('button', { name: 'Guardar', exact: true }).click();
  await expect(dialog).not.toBeVisible();
  await page.getByRole('button', { name: 'Nueva medición', exact: true }).click();
  await dialog.getByRole('combobox', { name: 'Sector', exact: true }).selectOption({ label: 'Sector E2E · Bloque A' });
  await dialog.getByLabel('Valor de humedad', { exact: true }).fill('27');
  await dialog.getByLabel('Instrumento o método', { exact: true }).fill('Instrumento E2E');
  await dialog.getByLabel('Lluvia registrada (mm, opcional)', { exact: true }).fill('3');
  await dialog.getByLabel('Observación de drenaje').fill('Canales revisados.');
  await dialog.getByRole('button', { name: 'Guardar', exact: true }).click();
  await expect(dialog).not.toBeVisible();
  await expect(page.getByRole('row').filter({ hasText: 'Instrumento E2E' })).toContainText('27 % volumétrico');
  await page.getByRole('button', { name: 'Programación', exact: true }).click();
  await page.getByRole('button', { name: 'Programar riego', exact: true }).click();
  await dialog.getByRole('combobox', { name: 'Sector', exact: true }).selectOption({ label: 'Sector E2E · Bloque A' });
  await dialog.getByLabel('Duración prevista (min)', { exact: true }).fill('60');
  await dialog.getByLabel('Volumen previsto (m³)', { exact: true }).fill('12');
  await dialog.getByLabel('Justificación técnica').fill('Revisión de humedad, lluvia y drenaje.');
  await dialog.getByLabel('Instrucciones de ejecución').fill('Registrar lecturas del contador.');
  await dialog.getByRole('button', { name: 'Guardar', exact: true }).click();
  await expect(dialog).not.toBeVisible();
  const row = page.getByRole('row').filter({ hasText: 'Sector E2E' });
  await expect(row).toContainText('12 / 0');
  await row.getByRole('button', { name: 'Generar tarea', exact: true }).click();
  await row.getByRole('button', { name: 'Registrar ejecución', exact: true }).click();
  await dialog.getByLabel('Inicio real', { exact: true }).fill('2026-01-10T08:00');
  await dialog.getByLabel('Fin real', { exact: true }).fill('2026-01-10T08:40');
  await dialog.getByLabel('Interrupciones (min)', { exact: true }).fill('10');
  await dialog.getByRole('combobox', { name: 'Unidad del contador', exact: true }).selectOption('L');
  await dialog.getByLabel('Lectura inicial del contador', { exact: true }).fill('1000');
  await dialog.getByLabel('Lectura final del contador', { exact: true }).fill('7000');
  await dialog.getByRole('button', { name: 'Guardar', exact: true }).click();
  await expect(dialog).toContainText('6 m³ · Medido por contador · 30 min efectivos');
  const png = await page.evaluate(() => { const canvas = document.createElement('canvas'); canvas.width = 16; canvas.height = 12; canvas.getContext('2d')!.fillRect(0, 0, 16, 12); return canvas.toDataURL('image/png').split(',')[1]; });
  await dialog.getByLabel('Seleccionar fotos').setInputFiles({ name: 'riego.png', mimeType: 'image/png', buffer: Buffer.from(png, 'base64') });
  await expect(dialog.getByRole('img', { name: 'riego.png', exact: true })).toHaveJSProperty('naturalWidth', 16);
  await dialog.getByRole('button', { name: 'Cerrar', exact: true }).click();
  await page.getByRole('button', { name: 'Programación', exact: true }).click();
  await expect(row).toContainText('12 / 6');
  await page.reload();
  await page.getByRole('button', { name: 'Ejecuciones', exact: true }).click();
  await page.getByRole('button', { name: /^Ver ejecución/ }).click();
  await expect(dialog.getByRole('img', { name: 'riego.png', exact: true })).toHaveJSProperty('naturalWidth', 16);
  await dialog.getByRole('button', { name: 'Cerrar', exact: true }).click();
  await page.goto('/#maps');
  await page.getByRole('button', { name: 'Humedad del suelo', exact: true }).click();
  await expect(page.getByRole('table')).toContainText('Sector E2E');
  await expect(page.getByRole('row').filter({ hasText: 'Sector E2E' })).toContainText('Dentro del rango configurado');
  await expect(page.getByRole('table')).toContainText('Medición antigua');
  await expect(page.getByRole('table')).toContainText('kPa (tensión)');
});

test('estimated executions subtract interruptions and require explanation for overruns', async ({ page }) => {
  await page.goto('/#irrigation');
  await page.getByRole('button', { name: 'Programación', exact: true }).click();
  await page.getByRole('button', { name: 'Generar tarea', exact: true }).click();
  await page.getByRole('button', { name: 'Registrar ejecución', exact: true }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByLabel('Inicio real', { exact: true }).fill('2026-01-10T08:00');
  await dialog.getByLabel('Fin real', { exact: true }).fill('2026-01-10T10:00');
  await dialog.getByLabel('Interrupciones (min)', { exact: true }).fill('30');
  await dialog.getByRole('combobox', { name: 'Origen del volumen', exact: true }).selectOption('FLOW');
  await dialog.getByLabel('Caudal utilizado para estimación (m³/h)', { exact: true }).fill('12');
  await dialog.getByRole('button', { name: 'Guardar', exact: true }).click();
  await expect(dialog.getByRole('alert')).toContainText('Documenta la razón');
  await dialog.getByLabel('Justificación de desviación (obligatoria si supera lo previsto)').fill('Tiempo adicional documentado por operador.');
  await dialog.getByRole('button', { name: 'Guardar', exact: true }).click();
  await expect(dialog).toContainText('18 m³ · Estimado por caudal · 90 min efectivos');
  await dialog.getByRole('button', { name: 'Cerrar', exact: true }).click();
  const execution = page.getByRole('row').filter({ hasText: 'Estimado por caudal' });
  await expect(execution).toContainText('18 m³');
  await expect(execution).toContainText('90 min');
  await expect(page.getByRole('row').filter({ hasText: 'Medido por contador' })).toHaveCount(0);
});

test('water balance derives millimetres from the sector area when the deficit is left blank', async ({ page }) => {
  await page.goto('/#irrigation');
  await page.getByRole('button', { name: 'Infraestructura', exact: true }).click();
  await page.getByRole('button', { name: 'Nuevo balance', exact: true }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByLabel('Sector', { exact: true }).selectOption('1');
  await dialog.getByLabel('Fecha', { exact: true }).fill('2025-05-10');
  await dialog.getByLabel('Lluvia (mm)', { exact: true }).fill('0');
  await dialog.getByLabel('Volumen requerido (m³, opcional)').fill('560');
  await dialog.getByLabel('Volumen aplicado (m³, opcional)').fill('280');
  await dialog.getByRole('button', { name: 'Guardar', exact: true }).click();
  const row = page.getByRole('row').filter({ hasText: '2025-05-10' });
  await expect(row.getByRole('cell', { name: '1 mm', exact: true })).toBeVisible();

  await row.getByRole('button', { name: 'Editar', exact: true }).click();
  await dialog.getByLabel('Volumen aplicado (m³, opcional)').fill('700');
  await dialog.getByLabel('Déficit (mm, opcional)').fill('');
  await dialog.getByRole('button', { name: 'Guardar', exact: true }).click();
  await expect(row.getByRole('cell', { name: '-0.5 mm', exact: true })).toBeVisible();
});

test('water management records can be edited from each management table', async ({ page }) => {
  await page.goto('/#irrigation');
  await page.getByRole('button', { name: 'Infraestructura', exact: true }).click();
  const managementTables = page.locator('.water-management-grid table');

  let row = managementTables.nth(0).getByRole('row').filter({ hasText: 'Reservorio principal' });
  await row.getByRole('button', { name: 'Editar', exact: true }).click();
  let dialog = page.getByRole('dialog');
  await dialog.getByLabel('Nombre de la fuente', { exact: true }).fill('Reservorio actualizado');
  await dialog.getByRole('button', { name: 'Guardar', exact: true }).click();
  await expect(managementTables.nth(0).getByRole('row').filter({ hasText: 'Reservorio actualizado' })).toBeVisible();

  row = managementTables.nth(1).getByRole('row').filter({ hasText: 'LAB-DEMO-001' });
  await row.getByRole('button', { name: 'Editar', exact: true }).click();
  dialog = page.getByRole('dialog');
  await dialog.getByLabel('pH', { exact: true }).fill('7');
  await dialog.getByRole('button', { name: 'Guardar', exact: true }).click();
  await expect(managementTables.nth(1).getByRole('row').filter({ hasText: '7' })).toBeVisible();

  row = managementTables.nth(2).getByRole('row').filter({ hasText: 'FIL-N-01' });
  await row.getByRole('button', { name: 'Editar', exact: true }).click();
  dialog = page.getByRole('dialog');
  await dialog.getByLabel('Código del activo', { exact: true }).fill('FIL-N-02');
  await dialog.getByRole('button', { name: 'Guardar', exact: true }).click();
  await expect(managementTables.nth(2).getByRole('row').filter({ hasText: 'FIL-N-02' })).toBeVisible();

  row = managementTables.nth(3).getByRole('row').filter({ hasText: 'Sector demo 1' });
  await row.getByRole('button', { name: 'Editar', exact: true }).click();
  dialog = page.getByRole('dialog');
  await dialog.getByLabel('Lluvia (mm)', { exact: true }).fill('6');
  await dialog.getByRole('button', { name: 'Guardar', exact: true }).click();
  await expect(managementTables.nth(3).getByRole('row').filter({ hasText: '6 mm' })).toBeVisible();

  row = managementTables.nth(4).getByRole('row').filter({ hasText: 'Lavado de filtro' });
  await row.getByRole('button', { name: 'Editar', exact: true }).click();
  dialog = page.getByRole('dialog');
  await dialog.getByRole('combobox', { name: 'Estado', exact: true }).selectOption('COMPLETED');
  await dialog.getByLabel('Fecha de finalización (opcional)', { exact: true }).fill('2026-01-11');
  await dialog.getByRole('button', { name: 'Guardar', exact: true }).click();
  await expect(managementTables.nth(4).getByRole('row').filter({ hasText: 'Completado' })).toBeVisible();

  row = managementTables.nth(5).getByRole('row').filter({ hasText: 'Sensor #1' });
  await row.getByRole('button', { name: 'Editar', exact: true }).click();
  dialog = page.getByRole('dialog');
  await dialog.getByLabel('Técnico', { exact: true }).fill('Técnico actualizado');
  await dialog.getByRole('button', { name: 'Guardar', exact: true }).click();
  row = managementTables.nth(5).getByRole('row').filter({ hasText: 'Sensor #1' });
  await expect(row).toContainText('Vigente');
  await row.getByRole('button', { name: 'Editar', exact: true }).click();
  dialog = page.getByRole('dialog');
  await expect(dialog.getByLabel('Técnico', { exact: true })).toHaveValue('Técnico actualizado');
  await dialog.getByRole('button', { name: 'Cancelar', exact: true }).click();
});

test('recurring irrigation schedules generate occurrences and can be paused and resumed', async ({ page }) => {
  await page.goto('/#irrigation');
  await page.getByRole('button', { name: 'Programación', exact: true }).click();
  await page.getByRole('button', { name: 'Nueva recurrencia', exact: true }).click();
  const dialog = page.getByRole('dialog');
  const today = new Date(); const dateValue = (date: Date) => `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
  await dialog.getByRole('combobox', { name: 'Sector', exact: true }).selectOption({ index: 0 });
  await dialog.getByLabel('Fecha de inicio', { exact: true }).fill(dateValue(today));
  await dialog.getByLabel('Fecha final', { exact: true }).fill(dateValue(new Date(today.getTime() + 4 * 86400000)));
  await dialog.getByLabel('Hora programada', { exact: true }).fill('08:00');
  await dialog.getByLabel('Frecuencia', { exact: true }).selectOption('DAILY');
  await dialog.getByLabel('Cada cuántos días o semanas', { exact: true }).fill('2');
  await dialog.getByLabel('Duración por ocurrencia (min)', { exact: true }).fill('45');
  await dialog.getByLabel('Volumen por ocurrencia (m³)', { exact: true }).fill('9');
  await dialog.getByRole('combobox', { name: 'Responsable', exact: true }).selectOption({ index: 0 });
  await dialog.getByLabel('Justificación técnica', { exact: true }).fill('Turno recurrente documentado.');
  await dialog.getByLabel('Instrucciones de ejecución', { exact: true }).fill('Registrar el contador en cada ocurrencia.');
  await dialog.getByRole('button', { name: 'Guardar', exact: true }).click();
  await expect(dialog).not.toBeVisible();
  const schedulePanel = page.locator('.panel').filter({ hasText: 'Programaciones recurrentes' });
  const row = schedulePanel.getByRole('row').filter({ hasText: 'Sector demo 1' });
  await expect(row).toContainText('2 días');
  await expect(row).toContainText('planes');
  await row.getByRole('button', { name: 'Pausar', exact: true }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Guardar', exact: true }).click();
  await expect(row).toContainText('Pausada');
  await row.getByRole('button', { name: 'Reanudar', exact: true }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Guardar', exact: true }).click();
  await expect(row).toContainText('Activa');
});

test('water usage report compares plans, execution origins, rainfall and deficits', async ({ page }) => {
  await page.goto('/#reports');
  await page.getByRole('button', { name: 'Agua', exact: true }).click();
  const report = page.locator('.water-analytics-panel');
  await expect(report).toContainText('Consumo y balance de agua');
  await expect(report.getByRole('row').filter({ hasText: 'Sector demo 1' })).toContainText('12 m³');
  await expect(report).toContainText('Lluvia acumulada');
  await report.getByRole('combobox', { name: 'Filtrar sector' }).selectOption('1');
  await expect(report.getByRole('row').filter({ hasText: 'Sector demo 1' })).toBeVisible();
  await expect(report.getByRole('row')).toHaveCount(2);
  const downloadPromise = page.waitForEvent('download');
  await report.getByRole('button', { name: 'Exportar consumo', exact: true }).click();
  await expect((await downloadPromise).suggestedFilename()).toContain('consumo-agua');
});

test('live worker records a unit-aware reading without requesting management permissions', async ({ page }) => {
  const farm = { id: 1, name: 'Finca conectada' }; const field = { id: 1, farm, name: 'Norte' }; const block = { id: 1, field, crop: 'banana', code: 'A' };
  const sector = { id: 9, blockId: 1, name: 'Sector conectado', areaHa: 2, system: 'Goteo', waterSource: 'Reservorio', unit: 'KPA', depthCm: 30, maxAgeHours: 24, technicalBasis: 'Calibración', version: 0, condition: 'NO_DATA', createdBy: 2, createdAt: '2026-01-01T12:00:00Z' };
  const records = { sectors: [sector], measurements: [] as unknown[], plans: [], executions: [] }; let saved = false;
  await page.addInitScript(() => sessionStorage.setItem('agrovision.live', 'true'));
  await page.route('**/api/v1/**', async route => {
    const request = route.request(); const path = new URL(request.url()).pathname; let body: unknown = [];
    expect(path).not.toContain('/members');
    if (path.endsWith('/auth/me')) body = { user: { id: 1, name: 'Trabajador', email: 'worker@test.local' }, memberships: [{ farmId: 1, farmName: farm.name, role: 'WORKER' }] };
    if (path.endsWith('/auth/csrf')) body = { token: 'irrigation-token', headerName: 'X-CSRF-TOKEN' };
    if (path.endsWith('/farms')) body = [farm]; if (path.endsWith('/fields')) body = [field]; if (path.endsWith('/blocks')) body = [block];
    if (path.endsWith('/irrigation')) body = records;
    if (path.endsWith('/irrigation/measurements')) {
      expect(request.headers()['x-csrf-token']).toBe('irrigation-token'); const payload = request.postDataJSON(); expect(payload.unit).toBe('KPA'); expect(payload.depthCm).toBe(30); expect(payload.value).toBe(17);
      body = { ...payload, id: 31, source: 'MANUAL', createdBy: 1 }; records.measurements.push(body); saved = true;
    }
    await route.fulfill({ status: path.endsWith('/irrigation/measurements') ? 201 : 200, contentType: 'application/json', body: JSON.stringify(body) });
  });
  await mockEventHistory(page);
  await page.goto('/#irrigation');
  await expect(page.locator('.environment-bar')).toContainText('Conectado a tu finca');
  await page.getByRole('button', { name: 'Sectores', exact: true }).click();
  await expect(page.getByRole('button', { name: 'Nuevo sector', exact: true })).toHaveCount(0);
  await page.getByRole('button', { name: 'Nueva medición', exact: true }).click();
  const dialog = page.getByRole('dialog'); await dialog.getByLabel('Valor de humedad', { exact: true }).fill('17'); await dialog.getByLabel('Instrumento o método', { exact: true }).fill('Tensiómetro conectado');
  await dialog.getByRole('button', { name: 'Guardar', exact: true }).click(); await expect(dialog).not.toBeVisible();
  await expect(page.getByRole('row').filter({ hasText: 'Tensiómetro conectado' })).toContainText('17 kPa (tensión)'); expect(saved).toBe(true);
});
