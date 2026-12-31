import { expect, test, type Page } from '@playwright/test';
import { mockEventHistory } from './support/event-history';

const harvest = (id: number, harvestedQuantity: number, yieldUnit: string | null) => ({
  id, recordType: 'HARVEST', fieldId: 1, blockId: 1, cropCycleId: 1, crop: 'Banano', recordedAt: '2026-10-05T12:00:00Z',
  actualHarvestDate: '2026-10-05', harvestedAreaHa: 1, estimatedYield: harvestedQuantity, harvestedQuantity, yieldUnit,
  qualityGrade: 'A', rejectedQuantity: 0,
});

async function openHarvests(page: Page, records: ReturnType<typeof harvest>[]) {
  await page.addInitScript(saved => {
    if (!localStorage.getItem('agrovision.production-v1.v1')) localStorage.setItem('agrovision.production-v1.v1', saved);
  }, JSON.stringify(records));
  await page.goto('/#harvest');
}

test('harvest totals never add quantities of different or unknown units', async ({ page }) => {
  await openHarvests(page, [harvest(3, 40, null), harvest(2, 100, 'kg'), harvest(1, 5, 'cajas')]);
  const harvested = page.locator('.production-stat-grid .panel').filter({ hasText: 'Cosechado' });

  await expect(harvested).toContainText('100');
  await expect(harvested).toContainText('Kilogramos (kg)');
  await page.locator('.record-filters').getByLabel('Unidad').selectOption('cajas');
  await expect(harvested.locator('strong')).toHaveText('5');
  await expect(harvested).toContainText('Cajas');
});

test('harvests without a unit have no total', async ({ page }) => {
  await openHarvests(page, [harvest(2, 40, null), harvest(1, 5, null)]);
  const harvested = page.locator('.production-stat-grid .panel').filter({ hasText: 'Cosechado' });

  await expect(harvested.locator('strong')).toHaveText('—');
  await expect(harvested).toContainText('Sin unidad');
  await expect(page.locator('tbody')).not.toContainText('null');
  await page.getByRole('button', { name: 'Ver cosecha 2' }).click();
  await expect(page.getByRole('dialog', { name: 'Detalle de cosecha' })).not.toContainText('null');
});

test('editing an older harvest keeps a unit and grade saved in another case', async ({ page }) => {
  await openHarvests(page, [{ ...harvest(1, 40, 'CAJAS'), qualityGrade: 'b' }]);
  await page.getByRole('button', { name: 'Editar cosecha 1' }).click();
  const editor = page.getByRole('dialog', { name: 'Editar cosecha' });
  await expect(editor.getByLabel('Unidad')).toHaveValue('cajas');
  await expect(editor.getByLabel('Calidad o grado')).toHaveValue('B');
});

test('a correction requires a reason and keeps the previous values', async ({ page }, testInfo) => {
  await openHarvests(page, [harvest(1, 100, 'kg')]);
  await page.getByRole('button', { name: 'Editar cosecha 1' }).click();
  const editor = page.getByRole('dialog', { name: 'Editar cosecha' });
  await editor.getByLabel('Cantidad cosechada').fill('120.5');
  const reason = editor.getByLabel('Motivo de la corrección');
  await reason.fill('   ');
  await editor.getByRole('button', { name: 'Guardar cambios' }).click();
  await expect(editor.getByRole('alert')).toHaveText('Indica el motivo de la corrección.');
  await reason.fill('Pesaje repetido');
  await editor.getByRole('button', { name: 'Guardar cambios' }).click();
  await expect(editor).toBeHidden();

  await page.reload();
  await page.getByRole('button', { name: 'Ver cosecha 1' }).click();
  const corrections = page.getByRole('dialog', { name: 'Detalle de cosecha' }).getByRole('region', { name: 'Correcciones' });
  await expect(corrections.getByRole('article')).toHaveCount(1);
  await expect(corrections).toContainText('Pesaje repetido');
  const quantity = corrections.getByRole('listitem').filter({ hasText: 'Cantidad cosechada' });
  await expect(quantity).toContainText('Antes: 100 kg');
  await expect(quantity).toContainText('Después: 120,5 kg');
  await expect(corrections).not.toContainText('Fecha y hora del registro');
  await corrections.scrollIntoViewIfNeeded();
  await page.getByRole('dialog').screenshot({ path: testInfo.outputPath('harvest-corrections.png') });
});

test('a new harvest does not ask for a correction reason', async ({ page }) => {
  await openHarvests(page, []);
  await page.getByRole('button', { name: 'Registrar cosecha' }).click();
  const editor = page.getByRole('dialog', { name: 'Registrar cosecha' });
  await expect(editor.getByLabel('Cantidad cosechada')).toBeVisible();
  await expect(editor.getByLabel('Motivo de la corrección')).toHaveCount(0);
});

test('a connected farm sends the reason and reads the corrections from the server', async ({ page }) => {
  const farm = { id: 21, name: 'Finca de prueba' };
  const field = { id: 10, name: 'Campo norte', farm, areaHa: 10 };
  const block = { id: 11, code: 'B1', field, crop: 'Banano' };
  const saved = { ...harvest(13, 40, 'cajas'), fieldId: 10, blockId: 11, cropCycleId: 12, recordedAt: '2026-10-05T12:00:34.567Z', version: 3 };
  let sent: Record<string, unknown> = {};
  let unavailable = true;
  await page.addInitScript(() => sessionStorage.setItem('agrovision.live', 'true'));
  await page.route('**/api/v1/**', async route => {
    const path = new URL(route.request().url()).pathname;
    let response: unknown = [];
    if (path.endsWith('/auth/me')) response = { user: { id: 1, name: 'Persona de prueba', email: 'qa@example.com' },
      memberships: [{ farmId: farm.id, farmName: farm.name, role: 'SUPERVISOR' }] };
    else if (path.endsWith('/auth/csrf')) response = { token: 'test', headerName: 'X-CSRF-TOKEN' };
    else if (path.endsWith('/farms')) response = [farm];
    else if (path.endsWith('/fields')) response = [field];
    else if (path.endsWith('/blocks')) response = [block];
    else if (path.endsWith('/planting')) response = { cycles: [{ id: 12, code: 'C1', crop: 'Banano', blockId: 11 }] };
    else if (path.endsWith('/monitoring-records')) response = [saved];
    else if (path.endsWith('/monitoring-records/13')) {
      sent = route.request().postDataJSON();
      response = { ...saved, ...sent, version: 4 };
    } else if (path.endsWith('/monitoring-records/13/corrections')) {
      if (unavailable) return route.fulfill({ status: 503, json: {} });
      response = [
        { version: 4, correctedAt: '2026-10-06T12:00:00Z', correctedByUserId: 1, correctedByName: 'Persona de prueba', reason: 'Bloque equivocado',
          before: { ...saved, blockId: null }, after: saved },
        { version: 3, correctedAt: '2026-10-05T18:00:00Z', correctedByUserId: 2, correctedByName: 'Otra persona', reason: null,
          before: { ...saved, yieldUnit: 'kg' }, after: saved },
      ];
    }
    await route.fulfill({ json: response });
  });
  await mockEventHistory(page);
  await page.goto('/#harvest');

  await page.getByRole('button', { name: 'Editar cosecha 13' }).click();
  const editor = page.getByRole('dialog', { name: 'Editar cosecha' });
  await editor.getByLabel('Cantidad cosechada').fill('52');
  await editor.getByLabel('Motivo de la corrección').fill(' Conteo repetido ');
  await editor.getByRole('button', { name: 'Guardar cambios' }).click();
  await expect(editor).toBeHidden();
  expect(sent).toMatchObject({ harvestedQuantity: 52, correctionReason: 'Conteo repetido', version: 3, recordedAt: saved.recordedAt });

  await page.getByRole('button', { name: 'Ver cosecha 13' }).click();
  const corrections = page.getByRole('dialog', { name: 'Detalle de cosecha' }).getByRole('region', { name: 'Correcciones' });
  await expect(corrections.getByRole('alert')).toContainText('No se pudieron cargar las correcciones');
  unavailable = false;
  await corrections.getByRole('button', { name: 'Reintentar' }).click();
  const entries = corrections.getByRole('article');
  await expect(entries).toHaveCount(2);
  await expect(entries.first()).toContainText('Bloque equivocado');
  await expect(entries.first()).toContainText('Antes: Campo norte. Después: Campo norte · B1.');
  await expect(entries.last()).toContainText('Otra persona');
  await expect(entries.last()).toContainText('Sin motivo registrado.');
  await expect(entries.last()).toContainText('Antes: Kilogramos (kg). Después: Cajas.');
});
