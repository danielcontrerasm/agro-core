import { expect, test } from '@playwright/test';
import { localDate } from '../src/lib/domain';

function daysFromToday(days: number) {
  const date = new Date();
  date.setDate(date.getDate() + days);
  return localDate(date);
}

test('a cycle planned for later can be closed today', async ({ page }) => {
  await page.goto('/#planting');
  const dialog = page.getByRole('dialog');
  await page.locator('.planting-reference-heading').getByRole('button', { name: 'Nuevo ciclo' }).click();
  await dialog.getByLabel('Código del ciclo').fill('CICLO-FUTURO');
  await dialog.getByLabel('Inicio de siembra').fill(daysFromToday(30));
  await dialog.getByLabel('Fin de siembra').fill(daysFromToday(40));
  await dialog.getByRole('button', { name: 'Crear ciclo' }).click();
  await expect(page.locator('.planting-detail-code')).toHaveText('CICLO-FUTURO');
  await page.getByRole('button', { name: 'Más opciones del ciclo' }).click();
  await page.getByRole('button', { name: 'Actualizar etapa' }).click();
  await dialog.getByLabel('Nueva etapa').selectOption('CLOSED');
  await dialog.getByRole('button', { name: 'Actualizar etapa' }).click();
  await expect(page.getByText('Ciclo cerrado.', { exact: true })).toBeVisible();
  await expect(page.locator('.planting-detail-title')).toContainText('Cerrado');
});

test('the plan form warns about a window outside the cycle and checks start at the first workday', async ({ page }) => {
  await page.goto('/#planting');
  const dialog = page.getByRole('dialog');
  const actions = page.getByRole('button', { name: 'Más opciones del ciclo' });
  await page.locator('.planting-reference-cycle-card').filter({ hasText: 'CICLO-2026-01' }).click();
  await actions.click();
  await page.getByRole('button', { name: 'Nuevo plan' }).click();
  const warning = dialog.getByText(/se sale de la prevista para el ciclo/);
  await expect(warning).toHaveCount(0);
  await dialog.getByLabel('Ventana hasta').fill(daysFromToday(3));
  await expect(warning).toBeVisible();
  await dialog.getByRole('button', { name: 'Cancelar' }).click();
  await actions.click();
  await page.locator('.planting-action-menu').getByRole('button', { name: 'Seguimiento' }).click();
  await expect(dialog.getByLabel('Fecha de seguimiento')).toHaveAttribute('min', localDate());
});
