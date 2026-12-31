import { expect, test } from '@playwright/test';
import { mockLiveInspection } from './support/live-inspection';

test('a review that loses against an annulment shows the saved state', async ({ page }) => {
  const state = await mockLiveInspection(page, path => {
    if (path !== '/inspections/7') return undefined;
    state.inspection = { ...state.inspection, version: 1, canceledAt: '2026-03-10T15:00:00Z', canceledByUserId: 2, cancellationReason: 'Registro duplicado' };
    return { status: 409, body: { detail: 'La inspección está anulada' } };
  });
  await page.goto('/#disease');
  await page.getByRole('button', { name: 'Ver inspección 7', exact: true }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByLabel('Justificación de la revisión').fill('Hallazgo atendido.');
  await dialog.getByRole('button', { name: 'Guardar revisión' }).click();
  await expect(dialog.getByRole('alert').filter({ hasText: 'La inspección está anulada' })).toBeVisible();
  await expect(dialog).toContainText('Anulada: Registro duplicado');
  await expect(dialog.getByRole('button', { name: 'Guardar revisión' })).toHaveCount(0);
  await expect(dialog.getByRole('button', { name: 'Anular inspección', exact: true })).toHaveCount(0);
});

test('an annulment that loses against a review can be repeated with the saved version', async ({ page }) => {
  let attempts = 0;
  const state = await mockLiveInspection(page, path => {
    if (path !== '/inspections/7/cancel') return undefined;
    attempts++;
    if (attempts === 1) {
      state.inspection = { ...state.inspection, version: 1, resolved: true, assessmentStatus: 'CONFIRMED', reviewNotes: 'Atendido por otra persona.' };
      return { status: 409, body: { detail: 'La inspección cambió; actualiza antes de anular' } };
    }
    state.inspection = { ...state.inspection, version: 2, canceledAt: '2026-03-10T15:00:00Z', canceledByUserId: 1, cancellationReason: 'Duplicada' };
    return { status: 200, body: state.inspection };
  });
  await page.goto('/#disease');
  await page.getByRole('button', { name: 'Ver inspección 7', exact: true }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByRole('button', { name: 'Anular inspección', exact: true }).click();
  await dialog.getByLabel('Motivo de anulación').fill('Duplicada');
  await dialog.getByRole('button', { name: 'Confirmar anulación', exact: true }).click();
  await expect(dialog.getByRole('alert').filter({ hasText: 'La inspección cambió' })).toBeVisible();
  await expect(dialog.locator('.inspection-detail-heading')).toContainText('Resuelta');
  await expect(dialog.getByLabel('Justificación de la revisión')).toHaveValue('Atendido por otra persona.');
  const retry = page.waitForRequest(request => request.url().endsWith('/inspections/7/cancel'));
  await dialog.getByRole('button', { name: 'Confirmar anulación', exact: true }).click();
  expect((await retry).postDataJSON()).toEqual({ reason: 'Duplicada', version: 1 });
  await expect(dialog).toContainText('Anulada: Duplicada');
});

test('a review that loses against another review takes the saved values the person had not changed', async ({ page }) => {
  let attempts = 0;
  const state = await mockLiveInspection(page, path => {
    if (path !== '/inspections/7') return undefined;
    attempts++;
    if (attempts === 1) {
      state.inspection = { ...state.inspection, version: 1, assessmentStatus: 'CONFIRMED', reviewNotes: 'Confirmado por laboratorio.' };
      return { status: 409, body: { detail: 'La inspección cambió; actualiza antes de revisar' } };
    }
    return { status: 200, body: { ...state.inspection, version: 2, resolved: true } };
  });
  await page.goto('/#disease');
  await page.getByRole('button', { name: 'Ver inspección 7', exact: true }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByLabel('Hallazgo resuelto').check();
  await dialog.getByLabel('Justificación de la revisión').fill('Hallazgo atendido.');
  await dialog.getByRole('button', { name: 'Guardar revisión' }).click();
  await expect(dialog.getByRole('alert').filter({ hasText: 'La inspección cambió' })).toBeVisible();
  await expect(dialog.getByLabel('Estado de evaluación')).toHaveValue('CONFIRMED');
  await expect(dialog.getByLabel('Hallazgo resuelto')).toBeChecked();
  await expect(dialog.getByLabel('Justificación de la revisión')).toHaveValue('Hallazgo atendido.');
  const retry = page.waitForRequest(request => request.method() === 'PATCH' && request.url().endsWith('/inspections/7'));
  await dialog.getByRole('button', { name: 'Guardar revisión' }).click();
  expect((await retry).postDataJSON()).toEqual({ assessmentStatus: 'CONFIRMED', resolved: true, reviewNotes: 'Hallazgo atendido.', version: 1 });
});
