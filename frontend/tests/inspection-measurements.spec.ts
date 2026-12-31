import { expect, test } from '@playwright/test';
import { mockLiveInspection } from './support/live-inspection';

test('demo measurements keep leaves, traps and area apart and survive an annulment', async ({ page }) => {
  await page.goto('/#disease');
  const open = page.getByRole('button', { name: 'Ver inspección 1', exact: true });
  await open.click();
  const dialog = page.getByRole('dialog');
  const section = dialog.getByRole('region', { name: 'Mediciones por unidad de observación' });
  const start = section.getByRole('button', { name: 'Registrar medición', exact: true });
  const save = section.getByRole('button', { name: 'Guardar medición', exact: true });

  await start.click();
  await section.getByLabel('Hojas afectadas').fill('13');
  await section.getByLabel('Hojas evaluadas').fill('12');
  await section.getByLabel('Método de evaluación').fill('Hoja 3');
  await save.click();
  await expect(section.getByRole('alert')).toContainText('La cantidad afectada no puede superar la evaluada.');
  await section.getByLabel('Hojas afectadas').fill('3');
  await save.click();
  await expect(section.getByRole('article')).toContainText('25 % por hojas');

  await start.click();
  await section.getByLabel('Unidad de observación').selectOption('AREA');
  await expect(section.getByLabel('Área afectada (ha)')).toHaveValue('2.4');
  await expect(section.getByLabel('Área afectada (ha)')).not.toBeEditable();
  await section.getByLabel('Área evaluada (ha)').fill('9.6');
  await section.getByLabel('Método de evaluación').fill('Recorrido del lote');
  await save.click();
  await expect(section.getByRole('article').nth(1)).toContainText('25 % por área');

  await start.click();
  await section.getByLabel('Unidad de observación').selectOption('TRAPS');
  await section.getByLabel('Capturas en trampas revisadas').fill('10');
  await section.getByLabel('Trampas revisadas', { exact: true }).fill('4');
  await section.getByLabel('Trampas sin revisión').fill('2');
  await section.getByLabel('Método de evaluación').fill('Trampa de pseudotallo');
  await save.click();
  const traps = section.getByRole('article').nth(2);
  await expect(traps).toContainText('2,5 capturas por trampa revisada');
  await expect(traps).toContainText('Trampas sin revisión: 2');

  await start.click();
  await section.getByLabel('Unidad de observación').selectOption('LEAVES');
  await section.getByLabel('Hojas afectadas').fill('4');
  await section.getByLabel('Método de evaluación').fill('Hoja 3');
  await save.click();
  await expect(section.getByRole('alert')).toContainText('ya tiene una medición con esa unidad y ese método');
  await section.getByLabel('Método de evaluación').fill('Hoja 5');
  await save.click();
  await expect(section.getByRole('article').nth(3)).toContainText('Sin evaluación');

  await dialog.getByRole('button', { name: 'Anular inspección', exact: true }).click();
  await dialog.getByLabel('Motivo de anulación').fill('Duplicada');
  await dialog.getByRole('button', { name: 'Confirmar anulación', exact: true }).click();
  await expect(start).toHaveCount(0);
  await page.reload();
  await open.click();
  await expect(section.getByRole('article')).toHaveCount(4);
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth + 1)).toBeTruthy();
});

test('connected measurements send the amounts and show the evaluation calculated by the server', async ({ page }) => {
  let sent: unknown;
  await mockLiveInspection(page, (path, payload) => {
    if (path !== '/inspections/7/measurements') return undefined;
    sent = payload;
    return { status: 201, body: { ...payload as object, id: 1, inspectionId: 7, value: 2.5, valueUnit: 'CAPTURES_PER_TRAP',
      measuredAt: '2026-03-09T15:00:00Z', createdByUserId: 1, authorName: 'Inspectora QA' } };
  });
  await page.goto('/#disease');
  await page.getByRole('button', { name: 'Ver inspección 7', exact: true }).click();
  const section = page.getByRole('dialog').getByRole('region', { name: 'Mediciones por unidad de observación' });
  await section.getByRole('button', { name: 'Registrar medición', exact: true }).click();
  await section.getByLabel('Unidad de observación').selectOption('TRAPS');
  await section.getByLabel('Capturas en trampas revisadas').fill('10');
  await section.getByLabel('Trampas revisadas', { exact: true }).fill('4');
  await section.getByLabel('Método de evaluación').fill('Trampa de pseudotallo');
  await section.getByRole('button', { name: 'Guardar medición', exact: true }).click();
  await expect(section.getByRole('article')).toContainText('2,5 capturas por trampa revisada');
  expect(sent).toEqual({ unit: 'TRAPS', observedAmount: 10, evaluatedAmount: 4, pendingTraps: null, method: 'Trampa de pseudotallo' });
});

test('a measurement recorded first by another person is shown after the conflict', async ({ page }) => {
  let recorded = false;
  await mockLiveInspection(page, path => {
    if (path !== '/inspections/7/measurements') return undefined;
    recorded = true;
    return { status: 409, body: { detail: 'La visita ya tiene una medición con esa unidad y ese método' } };
  });
  let unavailable = true;
  await page.route('**/api/v1/inspections/7/measurements', async route => {
    if (route.request().method() !== 'GET') return route.fallback();
    if (unavailable) return route.fulfill({ status: 500, contentType: 'application/json', body: '{}' });
    await route.fulfill({ contentType: 'application/json', body: JSON.stringify(recorded ? [{ id: 1, inspectionId: 7, unit: 'LEAVES',
      observedAmount: 4, evaluatedAmount: 16, pendingTraps: null, value: 25, valueUnit: 'PERCENT', method: 'Hoja 3',
      measuredAt: '2026-03-09T15:00:00Z', createdByUserId: 2, authorName: 'Otra persona QA' }] : []) });
  });
  await page.goto('/#disease');
  await page.getByRole('button', { name: 'Ver inspección 7', exact: true }).click();
  const section = page.getByRole('dialog').getByRole('region', { name: 'Mediciones por unidad de observación' });
  await expect(section.getByRole('alert')).toContainText('No se pudieron cargar las mediciones.');
  await expect(section.getByRole('button', { name: 'Registrar medición', exact: true })).toHaveCount(0);
  unavailable = false;
  await section.getByRole('button', { name: 'Reintentar' }).click();
  await expect(section).toContainText('Sin mediciones registradas.');
  await section.getByRole('button', { name: 'Registrar medición', exact: true }).click();
  await section.getByLabel('Hojas afectadas').fill('3');
  await section.getByLabel('Hojas evaluadas').fill('12');
  await section.getByLabel('Método de evaluación').fill('Hoja 3');
  await section.getByRole('button', { name: 'Guardar medición', exact: true }).click();
  await expect(section.getByRole('alert')).toContainText('ya tiene una medición');
  await expect(section.getByRole('article')).toContainText('Otra persona QA');
  await expect(section.getByLabel('Hojas afectadas')).toHaveValue('3');
});

test('the inspected area fits the precision of a measurement', async ({ page }) => {
  let sent: unknown;
  const state = await mockLiveInspection(page, (path, payload) => {
    if (path !== '/inspections/7/measurements') return undefined;
    sent = payload;
    return { status: 400, body: { detail: 'Respuesta QA' } };
  });
  state.inspection = { ...state.inspection, affectedAreaHa: 6.6666666666666 };
  await page.goto('/#disease');
  await page.getByRole('button', { name: 'Ver inspección 7', exact: true }).click();
  const section = page.getByRole('dialog').getByRole('region', { name: 'Mediciones por unidad de observación' });
  await section.getByRole('button', { name: 'Registrar medición', exact: true }).click();
  await section.getByLabel('Unidad de observación').selectOption('AREA');
  await section.getByLabel('Método de evaluación').fill('Recorrido');
  await section.getByRole('button', { name: 'Guardar medición', exact: true }).click();
  await expect(section.getByRole('alert')).toContainText('Respuesta QA');
  expect(sent).toMatchObject({ observedAmount: 6.666667 });
});
