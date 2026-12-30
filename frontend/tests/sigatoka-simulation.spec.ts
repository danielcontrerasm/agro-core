import { expect, test } from '@playwright/test';
import type { Page } from '@playwright/test';

async function openMonitoring(page: Page) {
  await page.goto('/#disease');
  await page.getByRole('button', { name: 'Monitoreo', exact: true }).click();
  return page.getByRole('button', { name: 'Probar Sanidad AI' });
}

test('Sanidad AI prioritizes blocks, hides the visit until revealed and works offline', async ({ page }, testInfo) => {
  const requests: string[] = [];
  page.on('request', request => { if (request.url().includes('/api/v1/')) requests.push(request.url()); });
  const open = await openMonitoring(page);
  await open.click();
  const dialog = page.getByRole('dialog', { name: 'Sanidad AI · Datos sintéticos' });
  const priorities = dialog.getByRole('table', { name: 'Bloques ordenados por prioridad' }).locator('tbody tr');
  await expect(priorities).toHaveCount(5);
  await expect(dialog.getByText('Adelantar')).toHaveCount(2);
  await dialog.getByLabel('Visitas disponibles').selectOption('3');
  await expect(dialog.getByText('Adelantar')).toHaveCount(3);

  await priorities.nth(1).getByRole('button').click();
  const code = await priorities.nth(1).getByRole('button').innerText();
  const detail = dialog.getByRole('region', { name: `Detalle de ${code}` });
  await expect(detail.getByRole('table', { name: 'Últimas siete evaluaciones' }).locator('tbody tr')).toHaveCount(7);
  await expect(detail).not.toContainText('Error de V2');
  await detail.getByRole('button', { name: 'Revelar visita' }).click();
  await expect(detail.locator('[aria-live]')).toContainText(/Error de V2|Sin observación/);
  await dialog.screenshot({ path: testInfo.outputPath('sanidad.png') });
  await detail.scrollIntoViewIfNeeded();
  await dialog.screenshot({ path: testInfo.outputPath('sanidad-detalle.png') });

  // Any change of selection hides the outcome again.
  await dialog.getByLabel('Domingo de cierre').selectOption({ index: 0 });
  await expect(dialog.getByText('Error de V2')).toHaveCount(0);
  await dialog.locator('.map-plot').first().press('Enter');
  await expect(dialog.getByRole('region', { name: 'Detalle de B1' })).toBeVisible();

  await dialog.getByLabel('Escenario').selectOption('no_weather');
  await dialog.getByLabel('Cultivo').selectOption('platano');
  await expect(dialog.getByLabel('Finca de prueba')).toHaveValue('SIM-SP17');
  await dialog.getByText(/¿Aporta algo CatBoost/).click();
  await expect(dialog.getByRole('table', { name: 'Comparación de métodos' }).locator('tbody tr')).toHaveCount(7);
  await dialog.evaluate(element => { element.scrollTop = element.scrollHeight; });
  await dialog.screenshot({ path: testInfo.outputPath('sanidad-validacion.png') });
  expect(await dialog.evaluate(element => element.scrollWidth <= element.clientWidth + 1)).toBeTruthy();
  await page.keyboard.press('Escape');
  await expect(open).toBeFocused();
  expect(requests).toEqual([]);
});

test('Sanidad AI recovers from a failed download', async ({ page }) => {
  await page.route('**/lib/sigatokaSimulation.ts*', route => route.abort(), { times: 1 });
  await (await openMonitoring(page)).click();
  const dialog = page.getByRole('dialog', { name: 'Sanidad AI · Datos sintéticos' });
  await expect(dialog.getByRole('alert')).toContainText('No se pudo cargar el simulador');
  await dialog.getByRole('button', { name: 'Reintentar' }).click();
  await expect(dialog.getByRole('table', { name: 'Bloques ordenados por prioridad' })).toBeVisible();
});
