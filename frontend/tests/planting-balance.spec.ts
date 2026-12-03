import { expect, test } from '@playwright/test';
import { preparePlantingPlan } from './support/planting-qa';

test('connected planting retains two partial executions after a lost response and keeps the cycle open', async ({ page }) => {
  test.skip(process.env.AGRO_LIVE_TEST !== '1', 'Requiere la API y PostGIS de QA.');
  test.setTimeout(90_000);
  const { farmId, planId } = await preparePlantingPlan(page);
  await page.goto('/#planting');
  await page.reload();
  await page.getByRole('tab', { name: 'Plan de siembra' }).click();
  await page.getByRole('button', { name: 'Aprobar o cancelar' }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByLabel('Motivo y observaciones').fill('Reservar las 1.000 plantas recibidas');
  await dialog.getByRole('button', { name: 'Guardar decisión' }).click();
  await page.getByRole('button', { name: 'Generar tarea', exact: true }).click();
  const register = page.getByRole('button', { name: 'Registrar ejecución', exact: true });
  const save = dialog.getByRole('button', { name: 'Guardar ejecución' });
  async function enterPartial(plants: string, area: string, sector: string) {
    await register.click();
    await dialog.getByLabel('Plantas sembradas').fill(plants);
    await dialog.getByLabel('Área ejecutada (ha)').fill(area);
    await dialog.getByLabel('Ubicación, sectores o conteos').fill(sector);
  }
  await enterPartial('400', '0.4', 'Surcos 1 a 4');
  await save.click();
  await expect(dialog).not.toBeVisible();
  await enterPartial('350', '0.35', 'Surcos 5 a 8');

  // The real API commits the second partial, but the browser loses its response.
  const executionPath = '/api/v1/planting/plans/' + planId + '/executions';
  await page.route('**' + executionPath, async route => {
    const committed = await route.fetch();
    await expect(committed).toBeOK();
    await route.abort('connectionreset');
  }, { times: 1 });
  const lost = page.waitForEvent('requestfailed', req => new URL(req.url()).pathname === executionPath);
  await save.click();
  await lost;
  await expect(dialog.getByRole('alert')).toContainText('confirmado');
  await page.reload();
  await page.getByRole('tab', { name: 'Plan de siembra' }).click();
  await register.click();
  await expect(dialog.getByLabel('Plantas sembradas')).toHaveValue('350');
  await expect(dialog.getByRole('alert')).toContainText('confirmado');
  await save.click();
  await expect(dialog).not.toBeVisible();

  await page.getByRole('button', { name: 'Más opciones del ciclo' }).click();
  await page.getByRole('button', { name: 'Seguimiento', exact: true }).click();
  await dialog.getByLabel('Plantas revisadas').fill('100');
  await dialog.getByLabel('Plantas sobrevivientes').fill('96');
  await dialog.getByLabel('Plantas muertas').fill('4');
  await dialog.getByRole('button', { name: 'Guardar seguimiento' }).click();
  await expect(dialog).not.toBeVisible();
  await page.reload();
  const balance = page.getByRole('table', { name: 'Avance de siembra del ciclo' });
  const plants = balance.getByRole('row').filter({ has: page.getByText('Plantas', { exact: true }) });
  await expect(plants.getByRole('cell')).toContainText([/1[.\s,]?000/, '750', '250']);
  await expect(page.locator('.planting-stage-timeline .done').filter({ hasText: 'Cierre' })).toHaveCount(0);
  await expect(page.getByText('Plantas revisadas', { exact: true }).locator('..')).toContainText('100');
  await expect(page.getByText('Plantas vivas', { exact: true }).locator('..')).toContainText('96');
  await page.getByRole('tab', { name: 'Material vegetal' }).click();
  await expect(page.getByText('Saldo físico', { exact: true }).locator('..').locator('dd')).toHaveText('250');
  await expect(page.getByText('Disponible', { exact: true }).locator('..').locator('dd')).toHaveText('0');
  const saved = await page.request.get('/api/v1/planting?farmId=' + farmId);
  await expect(saved).toBeOK();
  const { cycles, materialLots, executions } = await saved.json();
  expect(materialLots[0]).toMatchObject({ quantityConsumed: 750, quantityRemaining: 250, quantityReserved: 250, quantityAvailable: 0 });
  expect(executions).toHaveLength(2);
  expect(cycles[0]).toMatchObject({ status: 'ESTABLISHING', summary: {
    plantsChecked: 100, survivingPlants: 96, plantsPlanted: 750, remainingPlants: 250, executedAreaHa: 0.75, remainingAreaHa: 0.25,
  } });
});
