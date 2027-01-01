import { expect, test, type Page } from '@playwright/test';
import type { GeometryChange } from '../src/lib/location-geometry';
import type { Block, Field, Profile, Row } from '../src/lib/types';
import { mockEventHistory } from './support/event-history';

const farm = { id: 1, name: 'Finca QA' };
const box = (west: number, east: number) => [[[west, 4], [east, 4], [east, 4.01], [west, 4.01], [west, 4]]];

async function openFarm(page: Page, role: Profile['memberships'][number]['role'] = 'SUPERVISOR') {
  const profile: Profile = { user: { id: 1, name: 'Persona QA', email: 'qa@example.test' }, memberships: [{ farmId: farm.id, farmName: farm.name, role }] };
  const field: Field = { id: 2, farm, name: 'Campo QA', areaHa: 120, geometryRevision: 0, geom: { type: 'Polygon', coordinates: box(-75, -74.99) } };
  const block: Block = { id: 3, field, code: 'U-A', crop: 'Banano', areaHa: 50, geometryRevision: 4, geom: { type: 'Polygon', coordinates: box(-75, -74.995) } };
  const row: Row = { id: 5, block, rowCode: 'S-1', lengthM: 650, plantsEstimated: 300, geometryRevision: 0, geom: { type: 'LineString', coordinates: [[-74.999, 4.002], [-74.999, 4.008]] } };
  const places: Record<string, Field | Block | Row> = { '/fields/2': field, '/blocks/3': block, '/rows/5': row };
  const changes: GeometryChange[] = [];
  const sent: { path: string; body: Record<string, unknown> }[] = [];
  const rejection = { detail: '' };
  await page.addInitScript(() => sessionStorage.setItem('agrovision.live', 'true'));
  await page.route('**/api/v1/**', async route => {
    const request = route.request();
    const path = new URL(request.url()).pathname.slice('/api/v1'.length);
    if (request.method() === 'PUT') {
      if (rejection.detail) return route.fulfill({ status: 409, json: { detail: rejection.detail } });
      const place = places[path.replace('/geometry', '')];
      const body = request.postDataJSON();
      sent.push({ path, body });
      const geom = { ...place.geom!, coordinates: (body.polygon ?? body.line).coordinates };
      changes.unshift({ id: changes.length + 1, previousGeom: place.geom!, geom, reason: body.reason, changedBy: 'Persona QA', changedAt: '2026-01-10T15:00:00Z' });
      Object.assign(place, { geom, geometryRevision: body.revision + 1 });
      return route.fulfill({ json: { id: place.id, geom, geometryRevision: place.geometryRevision } });
    }
    const responses: Record<string, unknown> = {
      '/auth/me': profile, '/auth/csrf': { token: 'qa-token', headerName: 'X-CSRF-TOKEN' }, '/farms': [farm], '/fields': [field], '/blocks': [block], '/rows': [row],
      '/map/rows/disease': { type: 'FeatureCollection', features: [] }, '/analytics/map': { type: 'FeatureCollection', features: [] },
    };
    return route.fulfill({ json: path.endsWith('/geometry-changes') ? changes : responses[path] ?? [] });
  });
  await mockEventHistory(page);
  await page.goto('/#fields');
  await page.getByRole('button', { name: 'Vista lista', exact: true }).click();
  return { sent, rejection };
}

test('a block outline is corrected with a reason and keeps its area and previous coordinates', async ({ page }) => {
  const { sent, rejection } = await openFarm(page);
  const dialog = page.getByRole('dialog', { name: 'Editar contorno del bloque', exact: true });
  const edit = page.getByRole('button', { name: 'Editar contorno de U-A', exact: true });
  await page.getByRole('button', { name: 'Ver bloques del campo', exact: true }).click();
  await edit.click();
  await expect(dialog.getByText('Se conservan el área registrada (50 ha) y los registros guardados.', { exact: false })).toBeVisible();
  const coordinates = dialog.getByLabel(/Coordenadas del polígono/);
  await expect(coordinates).toHaveValue(JSON.stringify(box(-75, -74.995)));
  await coordinates.fill('sin formato');
  await dialog.getByLabel('Motivo').fill('Medición con GPS');
  await dialog.getByRole('button', { name: 'Guardar contorno', exact: true }).click();
  await expect(dialog.getByRole('alert')).toHaveText('Escribe las coordenadas como una lista JSON.');

  await coordinates.fill(JSON.stringify(box(-75, -74.994)));
  rejection.detail = 'El bloque se superpone con el bloque B.';
  await dialog.getByRole('button', { name: 'Guardar contorno', exact: true }).click();
  await expect(dialog.getByRole('alert')).toHaveText('El bloque se superpone con el bloque B.');
  await expect(coordinates).toHaveValue(JSON.stringify(box(-75, -74.994)));

  rejection.detail = '';
  await coordinates.fill(JSON.stringify(box(-75, -74.996)));
  await dialog.getByRole('button', { name: 'Guardar contorno', exact: true }).click();
  await expect(dialog).toBeHidden();
  expect(sent).toEqual([{ path: '/blocks/3/geometry', body: { polygon: { coordinates: box(-75, -74.996) }, reason: 'Medición con GPS', revision: 4 } }]);

  await edit.click();
  await expect(coordinates).toHaveValue(JSON.stringify(box(-75, -74.996)));
  await dialog.getByText('Ver coordenadas anteriores').click();
  await expect(dialog.getByText(JSON.stringify(box(-75, -74.995)), { exact: true })).toBeVisible();
});

test('a field and a row are edited from their lists', async ({ page }) => {
  const { sent } = await openFarm(page);
  const dialog = page.getByRole('dialog');
  await page.getByRole('button', { name: 'Editar contorno de Campo QA', exact: true }).click();
  await dialog.getByLabel(/Coordenadas del polígono/).fill(JSON.stringify(box(-75, -74.98)));
  await dialog.getByLabel('Motivo').fill('Lindero corregido');
  await dialog.getByRole('button', { name: 'Guardar contorno', exact: true }).click();
  await expect(dialog).toBeHidden();

  await page.evaluate(() => { window.location.hash = 'plants'; });
  await page.getByRole('button', { name: 'Editar línea de S-1', exact: true }).click();
  await expect(dialog.getByText('Se conservan la longitud registrada (650 m)', { exact: false })).toBeVisible();
  await dialog.getByLabel(/Coordenadas de la línea/).fill('[[-74.998,4.002],[-74.998,4.008]]');
  await dialog.getByLabel('Motivo').fill('Surco replanteado');
  await dialog.getByRole('button', { name: 'Guardar contorno', exact: true }).click();
  await expect(dialog).toBeHidden();
  expect(sent.map(({ path, body }) => [path, Object.keys(body)[0], body.revision])).toEqual([['/fields/2/geometry', 'polygon', 0], ['/rows/5/geometry', 'line', 0]]);
});

for (const role of ['WORKER', 'AGRONOMIST'] as const) {
  test(`${role} cannot edit outlines`, async ({ page }) => {
    await openFarm(page, role);
    await expect(page.getByRole('cell', { name: 'Campo QA', exact: true })).toBeVisible();
    await expect(page.getByRole('button', { name: /Editar contorno/ })).toHaveCount(0);
  });
}

test('the demo keeps rows with activities and rejects repeated codes', async ({ page }) => {
  await page.goto('/#plants');
  const dialog = page.getByRole('dialog');
  await page.getByLabel('Filtrar surcos por bloque').selectOption({ label: 'Bloque B' });
  await page.getByRole('button', { name: 'Eliminar R-113', exact: true }).click();
  await dialog.getByRole('button', { name: 'Eliminar registro', exact: true }).click();
  await expect(dialog.getByRole('alert')).toHaveText('La ubicación tiene registros históricos y debe conservarse.');
  await dialog.getByRole('button', { name: 'Cancelar', exact: true }).click();
  await page.getByRole('button', { name: 'Eliminar R-102', exact: true }).click();
  await dialog.getByRole('button', { name: 'Eliminar registro', exact: true }).click();
  await expect(dialog).toBeHidden();
  await expect(page.getByRole('button', { name: 'Eliminar R-102', exact: true })).toHaveCount(0);

  await page.getByRole('button', { name: 'Nuevo surco', exact: true }).click();
  await dialog.locator('[name=name]').fill(' r-113 ');
  await dialog.locator('[name=blockId]').selectOption({ label: 'Bloque B' });
  for (const measure of ['lengthM', 'plantSpacingM', 'plantsEstimated']) await dialog.locator(`[name=${measure}]`).fill('10');
  await dialog.locator('[name=coordinates]').fill('[[-74.1,10.5],[-74.11,10.51]]');
  await dialog.getByRole('button', { name: 'Guardar', exact: true }).click();
  await expect(dialog.getByRole('alert')).toHaveText('Ya existe un surco con ese código en el bloque.');
});
