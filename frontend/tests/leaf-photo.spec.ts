import { expect, test } from '@playwright/test';
import type { Page } from '@playwright/test';

const leaf = 'tests/fixtures/leaf-sigatoka.jpg';

async function openDialog(page: Page) {
  await page.goto('/#disease');
  await page.getByRole('button', { name: 'Monitoreo', exact: true }).click();
  const open = page.getByRole('button', { name: 'Revisar foto de hoja' });
  await open.click();
  return { open, dialog: page.getByRole('dialog', { name: 'Sanidad AI · Foto de hoja' }) };
}

test('a leaf photo gets a suggestion without leaving the browser', async ({ page }, testInfo) => {
  const sent: string[] = [];
  page.on('request', request => { if (request.method() !== 'GET' || request.url().includes('/api/v1/')) sent.push(request.url()); });
  const { open, dialog } = await openDialog(page);
  await dialog.getByLabel('Foto de una hoja').setInputFiles(leaf);
  await expect(dialog.getByRole('heading', { name: 'Síntomas parecidos a Sigatoka' })).toBeVisible({ timeout: 20_000 });
  await expect(dialog.getByRole('list', { name: 'Parecido con cada categoría' }).getByRole('listitem')).toHaveCount(3);
  await dialog.screenshot({ path: testInfo.outputPath('foto.png') });

  await dialog.getByText('¿Cuánto acierta en otro país?').click();
  await expect(dialog.getByRole('table', { name: 'Comparación de métodos' }).locator('tbody tr')).toHaveCount(5);
  await dialog.evaluate(element => { element.scrollTop = element.scrollHeight; });
  await dialog.screenshot({ path: testInfo.outputPath('foto-validacion.png') });
  expect(await dialog.evaluate(element => element.scrollWidth <= element.clientWidth + 1)).toBeTruthy();
  await page.keyboard.press('Escape');
  await expect(open).toBeFocused();
  expect(sent).toEqual([]);
});

test('a wrong file and a failed download are explained and can be retried', async ({ page }) => {
  await page.route('**/models/leaf-disease.onnx', route => route.abort(), { times: 1 });
  const { dialog } = await openDialog(page);
  const input = dialog.getByLabel('Foto de una hoja');
  await input.setInputFiles({ name: 'nota.txt', mimeType: 'text/plain', buffer: Buffer.from('hola') });
  await expect(dialog.getByRole('alert')).toContainText('Selecciona una foto JPEG o PNG');
  await input.setInputFiles(leaf);
  await expect(dialog.getByRole('alert')).toContainText('No se pudo revisar la foto', { timeout: 20_000 });
  await input.setInputFiles(leaf);
  await expect(dialog.getByRole('heading', { name: 'Síntomas parecidos a Sigatoka' })).toBeVisible({ timeout: 20_000 });
});
