import { expect, test } from '@playwright/test';

test.use({ timezoneId: 'America/Bogota' });

// 20:30 on 10 March in Colombia, when the UTC date is already 11 March.
const evening = new Date('2026-03-11T01:30:00Z');

test('an evening inspection uses the Colombian day for the next visit and the laboratory result', async ({ page }) => {
  await page.clock.setFixedTime(evening);
  await page.goto('/#disease');
  await page.getByRole('button', { name: 'Nueva inspección', exact: true }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByRole('combobox', { name: 'Bloque', exact: true }).selectOption('5');
  await dialog.getByLabel('Síntomas observados').fill('Sin síntomas.');
  await dialog.getByLabel('Método de evaluación').fill('Evaluación visual.');
  await dialog.getByLabel('Próxima visita').fill('2026-03-09');
  await dialog.getByRole('button', { name: 'Guardar inspección', exact: true }).click();
  await expect(dialog.getByRole('alert')).toContainText('La próxima visita no puede ser anterior a la inspección.');
  await dialog.getByLabel('Próxima visita').fill('2026-03-10');
  await dialog.getByRole('button', { name: 'Guardar inspección', exact: true }).click();
  await expect(dialog).not.toBeVisible();

  await page.getByRole('button', { name: 'Ver inspección 5', exact: true }).click();
  const laboratory = dialog.getByRole('region', { name: 'Resultados de laboratorio', exact: true });
  await laboratory.getByRole('button', { name: 'Registrar resultado de laboratorio', exact: true }).click();
  await expect(laboratory.getByLabel('Fecha de toma de muestra')).toHaveValue('2026-03-10');
  await expect(laboratory.getByLabel('Fecha del resultado')).toHaveValue('2026-03-10');
  await expect(laboratory.getByLabel('Fecha del resultado')).toHaveAttribute('max', '2026-03-10');
});
