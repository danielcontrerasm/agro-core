import { expect, test, type Page } from '@playwright/test';

async function mockLiveInspection(page: Page, handleWrite: (path: string) => { status: number; body: unknown } | undefined) {
  const farm = { id: 1, name: 'Finca QA' };
  const field = { id: 1, name: 'Norte', farm };
  const state = {
    inspection: {
      id: 7, farmId: 1, blockId: 1, rowId: null, problemCode: 'MOKO', problemName: 'Moko', inspectedAt: '2026-03-09T15:00:00Z',
      inspectedPlants: 20, affectedPlants: 5, affectedAreaHa: .5, incidencePercent: 25, symptoms: 'Marchitez en revisión.',
      severityPercent: 10, severityMethod: 'Evaluación visual', assessmentStatus: 'SUSPECTED', resolved: false,
      nextVisit: '2026-03-20', effectiveNextVisit: '2026-03-20', createdByUserId: 1, inspectorName: 'Inspectora QA', version: 0,
    } as Record<string, unknown>,
  };
  await page.addInitScript(() => sessionStorage.setItem('agrovision.live', 'true'));
  await page.route('**/api/v1/**', async route => {
    const request = route.request();
    const path = new URL(request.url()).pathname.replace('/api/v1', '');
    let status = 200;
    let body: unknown = [];
    if (path === '/auth/me') body = { user: { id: 1, name: 'Inspectora QA', email: 'qa@example.com' }, memberships: [{ farmId: 1, farmName: farm.name, role: 'ADMIN' }] };
    if (path === '/auth/csrf') body = { token: 'qa', headerName: 'X-CSRF-TOKEN' };
    if (path === '/farms') body = [farm];
    if (path === '/fields') body = [field];
    if (path === '/blocks') body = [{ id: 1, code: 'A', field, crop: 'banana' }];
    if (path === '/phytosanitary-problems') body = [{ code: 'MOKO', name: 'Moko', category: 'DISEASE', active: true }];
    if (path === '/inspections') body = [state.inspection];
    if (path === '/inspections/7') body = state.inspection;
    if (path === '/inspections/7/focus') body = { focusId: 7, revisions: [] };
    if (path === '/inspections/7/visit-work') {
      body = { inspectionId: 7, focusId: 7, dueDate: '2026-03-20', effectiveDueDate: '2026-03-20', pending: false, overdue: false, version: 0, events: [] };
    }
    if (request.method() !== 'GET') {
      const written = handleWrite(path);
      if (written) ({ status, body } = written);
    }
    await route.fulfill({ status, contentType: 'application/json', body: JSON.stringify(body) });
  });
  return state;
}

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
