import { expect, test, type Page } from '@playwright/test';
import type { CatalogChange, CropCatalog } from '../src/lib/catalog';
import type { Profile } from '../src/lib/types';

const farm = { id: 1, name: 'Finca QA' };
const field = { id: 1, farm, name: 'Campo QA' };

async function openCatalog(page: Page, role: Profile['memberships'][number]['role'] = 'AGRONOMIST') {
  const profile: Profile = { user: { id: 1, name: 'Persona QA', email: 'qa@example.test' }, memberships: [{ farmId: farm.id, farmName: farm.name, role }] };
  const variety = { id: 7, cropId: 4, code: 'cavendish', name: 'Cavendish', active: true, revision: 2 };
  const crop: CropCatalog = { id: 4, farmId: 1, code: 'banana', name: 'Banano', active: true, revision: 0, varieties: [variety] };
  const cacao: CropCatalog = { id: 5, farmId: 1, code: 'cacao', name: 'Cacao', active: true, revision: 0, varieties: [] };
  const changes: CatalogChange[] = [];
  const sent: { path: string; body: Record<string, unknown> }[] = [];
  const conflict = { next: false };
  await page.addInitScript(() => sessionStorage.setItem('agrovision.live', 'true'));
  await page.route('**/api/v1/**', async route => {
    const request = route.request();
    const path = new URL(request.url()).pathname.slice('/api/v1'.length);
    if (request.method() === 'PUT') {
      if (conflict.next) return route.fulfill({ status: 409, json: { detail: 'El registro cambió. Actualiza la página antes de guardarlo de nuevo.' } });
      const target = path.endsWith('/varieties/7') ? variety : crop;
      const body = request.postDataJSON();
      sent.push({ path, body });
      changes.unshift({ id: changes.length + 1, varietyId: target === variety ? 7 : null, previousName: target.name, name: body.name,
        previousActive: target.active, active: body.active, changedBy: 'Persona QA', changedAt: '2026-01-10T15:00:00Z' });
      Object.assign(target, { name: body.name, active: body.active, revision: body.revision + 1 });
      return route.fulfill({ json: target });
    }
    const responses: Record<string, unknown> = {
      '/auth/me': profile, '/auth/csrf': { token: 'qa-token', headerName: 'X-CSRF-TOKEN' }, '/farms': [farm], '/fields': [field],
      '/catalog/crops': [crop, cacao], '/catalog/crops/4/changes': changes,
    };
    return route.fulfill({ json: responses[path] ?? [] });
  });
  await page.goto('/#settings');
  await page.getByRole('button', { name: 'Catálogo agrícola', exact: true }).click();
  await expect(page.locator('.list-card').filter({ hasText: 'banana' })).toBeVisible();
  return { sent, conflict };
}

test('a crop and a variety are edited, keep their changes and leave new blocks when inactive', async ({ page }) => {
  const { sent } = await openCatalog(page);
  const dialog = page.getByRole('dialog');
  await page.getByRole('button', { name: 'Editar variedad Cavendish', exact: true }).click();
  await expect(dialog.getByLabel('Código interno')).toBeDisabled();
  await dialog.getByLabel('Nombre visible').fill('Gran Enano');
  await dialog.getByRole('button', { name: 'Guardar', exact: true }).click();
  await expect(dialog).toBeHidden();
  await page.getByRole('button', { name: 'Editar variedad Gran Enano', exact: true }).click();
  await expect(dialog.getByText('Cavendish → Gran Enano')).toBeVisible();
  await dialog.getByRole('button', { name: 'Cancelar', exact: true }).click();

  await page.getByRole('button', { name: 'Editar cultivo Banano', exact: true }).click();
  await expect(dialog.getByText('Historial de cambios')).toHaveCount(0);
  await dialog.getByLabel('Estado').selectOption('inactive');
  await dialog.getByRole('button', { name: 'Guardar', exact: true }).click();
  await expect(dialog).toBeHidden();
  const card = page.locator('.list-card').filter({ hasText: 'banana' });
  await expect(card.getByText('Inactivo', { exact: true })).toBeVisible();
  await expect(card.getByRole('button', { name: 'Variedad', exact: true })).toHaveCount(0);
  expect(sent).toEqual([
    { path: '/catalog/crops/4/varieties/7', body: { name: 'Gran Enano', active: true, revision: 2 } },
    { path: '/catalog/crops/4', body: { name: 'Banano', active: false, revision: 0 } },
  ]);

  await page.evaluate(() => { window.location.hash = 'fields'; });
  await page.getByRole('button', { name: 'Vista lista', exact: true }).click();
  await page.locator('.fields-list-panel').getByRole('button', { name: 'Nuevo bloque', exact: true }).click();
  const crops = dialog.getByRole('combobox', { name: 'Cultivo', exact: true });
  await expect(crops).toHaveValue('5');
  await expect(crops.getByRole('option', { name: 'Banano' })).toHaveCount(0);
});

test('an outdated edit stays in the form with its reason', async ({ page }) => {
  const { conflict } = await openCatalog(page);
  conflict.next = true;
  await page.getByRole('button', { name: 'Editar cultivo Banano', exact: true }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByLabel('Nombre visible').fill('Banano orgánico');
  await dialog.getByRole('button', { name: 'Guardar', exact: true }).click();
  await expect(dialog.getByRole('alert')).toHaveText('El registro cambió. Actualiza la página antes de guardarlo de nuevo.');
  await expect(dialog.getByLabel('Nombre visible')).toHaveValue('Banano orgánico');
});

test('field workers read the catalog without editing it', async ({ page }) => {
  await openCatalog(page, 'WORKER');
  await expect(page.getByText('Cavendish', { exact: true })).toBeVisible();
  await expect(page.getByRole('button', { name: /Editar/ })).toHaveCount(0);
});

test('the demo keeps the edited variety and its changes after reload', async ({ page }) => {
  await page.goto('/#settings');
  const dialog = page.getByRole('dialog');
  const catalog = page.getByRole('button', { name: 'Catálogo agrícola', exact: true });
  await catalog.click();
  await page.getByRole('button', { name: 'Editar variedad Cavendish', exact: true }).click();
  await dialog.getByLabel('Estado').selectOption('inactive');
  await dialog.getByRole('button', { name: 'Guardar', exact: true }).click();
  await expect(dialog).toBeHidden();
  await page.reload();
  await catalog.click();
  await expect(page.getByText('Cavendish · Inactiva')).toBeVisible();
  await page.getByRole('button', { name: 'Editar variedad Cavendish', exact: true }).click();
  await expect(dialog.getByText('Activo → Inactivo')).toBeVisible();
});
