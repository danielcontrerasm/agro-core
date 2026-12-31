import { expect, test, type Page } from '@playwright/test';
import type { FertilizerProduct } from '../src/lib/fertilization';
import type { Profile } from '../src/lib/types';

const farm = { id: 1, name: 'Finca QA' };
const field = { id: 1, farm, name: 'Campo QA' };
const block = { id: 1, field, code: 'A', crop: 'Banano', areaHa: 3 };

async function openCatalog(page: Page, role: Profile['memberships'][number]['role'] = 'ADMIN') {
  const profile: Profile = { user: { id: 1, name: 'Persona QA', email: 'qa@example.test' },
    memberships: [{ farmId: farm.id, farmName: farm.name, role }] };
  const product: FertilizerProduct = { id: 4, farmId: 1, code: 'NPK-1', name: 'NPK Uno', composition: '10-10-10', defaultDoseUnit: 'KG_HA',
    active: true, createdBy: 1, createdAt: '2026-01-10T12:00:00Z', revision: 0 };
  const reference = { id: 5, farmId: 1, name: 'Banano suelo', crop: 'Banano', variety: null, sampleType: 'SOIL', version: 'v1', source: 'Laboratorio QA',
    active: true, revision: 0, ranges: [{ nutrient: 'K', unit: 'CMOL_KG', method: 'Acetato', lowerBound: 0.3, upperBound: 0.6 }] };
  const analysis = { id: 1, blockId: 1, sampleType: 'SOIL', sampledOn: '2026-01-10', laboratory: 'Lab QA', reference: 'QA-01', depthCm: 20, results: [], createdBy: 1 };
  const sent: { path: string; method: string; body: Record<string, unknown> }[] = [];
  await page.addInitScript(() => sessionStorage.setItem('agrovision.live', 'true'));
  await page.route('**/api/v1/**', async route => {
    const request = route.request();
    const path = new URL(request.url()).pathname.slice('/api/v1'.length);
    const responses: Record<string, unknown> = {
      '/auth/me': profile, '/auth/csrf': { token: 'qa-token', headerName: 'X-CSRF-TOKEN' }, '/farms': [farm], '/fields': [field], '/blocks': [block],
      '/fertilization': { analyses: [analysis], plans: [], applications: [] }, '/fertilization/products': [product], '/fertilization/profiles': [reference],
      '/inventory': { products: [], lots: [], movements: { entries: [], nextBeforeId: null } },
    };
    const target = path.startsWith('/fertilization/products/') ? product : path.startsWith('/fertilization/profiles/') ? reference : undefined;
    if (target && request.method() !== 'GET') {
      const body = request.postDataJSON();
      sent.push({ path, method: request.method(), body });
      if (path.endsWith('activate')) target.active = path.endsWith('/activate');
      else Object.assign(target, body);
      target.revision = Number(body.revision) + 1;
      return route.fulfill({ json: target });
    }
    return route.fulfill({ json: responses[path] ?? [] });
  });
  await page.goto('/#fertilization');
  await page.getByRole('button', { name: 'Análisis', exact: true }).click();
  return sent;
}

test('a product is edited and leaves new plans when it is deactivated', async ({ page }) => {
  const sent = await openCatalog(page);
  await page.getByRole('button', { name: 'Editar producto NPK-1', exact: true }).click();
  const dialog = page.getByRole('dialog', { name: 'Editar producto fertilizante', exact: true });
  await expect(dialog.getByLabel('Código interno')).toHaveValue('NPK-1');
  await dialog.getByLabel('Composición declarada (N-P-K y otros)').fill('12-12-12');
  await dialog.getByRole('button', { name: 'Guardar producto', exact: true }).click();
  await expect(dialog).toBeHidden();
  await expect(page.getByText('12-12-12 · kg/ha')).toBeVisible();

  await page.getByRole('button', { name: 'Desactivar producto NPK-1', exact: true }).click();
  await expect(page.getByRole('button', { name: 'Activar producto NPK-1', exact: true })).toBeVisible();
  expect(sent.map(item => [item.method, item.path, item.body.revision])).toEqual([
    ['PUT', '/fertilization/products/4', 0], ['POST', '/fertilization/products/4/deactivate', 1],
  ]);

  await page.getByRole('button', { name: 'Planes', exact: true }).click();
  await page.getByRole('button', { name: 'Nuevo plan', exact: true }).click();
  await expect(page.getByLabel('Producto del catálogo (opcional)').getByRole('option')).toHaveCount(1);
});

test('a reference profile keeps its ranges in the edit form and can be deactivated', async ({ page }) => {
  const sent = await openCatalog(page);
  await page.getByRole('button', { name: 'Editar perfil Banano suelo', exact: true }).click();
  const dialog = page.getByRole('dialog', { name: 'Editar perfil nutricional', exact: true });
  const potassium = dialog.getByRole('group', { name: 'Potasio (K)' });
  await expect(potassium.getByLabel('Límite inferior')).toHaveValue('0.3');
  await potassium.getByLabel('Límite superior').fill('0.7');
  await dialog.getByLabel('Versión').fill('v2');
  await dialog.getByRole('button', { name: 'Guardar perfil', exact: true }).click();
  await expect(dialog).toBeHidden();
  await page.getByRole('button', { name: 'Desactivar perfil Banano suelo', exact: true }).click();
  await expect(page.getByRole('button', { name: 'Activar perfil Banano suelo', exact: true })).toBeVisible();
  expect(sent[0]).toMatchObject({ method: 'PUT', path: '/fertilization/profiles/5', body: { revision: 0, version: 'v2',
    ranges: [{ nutrient: 'K', unit: 'CMOL_KG', method: 'Acetato', lowerBound: 0.3, upperBound: 0.7 }] } });
  expect(sent[1]).toMatchObject({ path: '/fertilization/profiles/5/deactivate', body: { revision: 1 } });
});

test('field workers cannot change the catalog', async ({ page }) => {
  await openCatalog(page, 'WORKER');
  await expect(page.getByRole('button', { name: 'Ver análisis 1', exact: true })).toBeVisible();
  await expect(page.getByRole('button', { name: /producto NPK-1/ })).toHaveCount(0);
});
