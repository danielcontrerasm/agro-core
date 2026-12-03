import { randomUUID } from 'node:crypto';
import { expect, test } from '@playwright/test';
import type { Locator, Page } from '@playwright/test';
import type { FocusRevision, FocusVertex } from '../src/lib/inspection-focus';
import { prepareQaInspectionFarm, qaVisitDay } from './support/inspection-qa';

async function addCoordinates(editor: Locator, [longitude, latitude]: FocusVertex) {
  await editor.getByLabel('Latitud del foco').fill(String(latitude));
  await editor.getByLabel('Longitud del foco').fill(String(longitude));
  await editor.getByRole('button', { name: 'Añadir coordenadas', exact: true }).click();
}

const api = '/api/v1';
async function saveRevision(page: Page, focus: Locator, inspectionId: number) {
  const pending = page.waitForResponse(response => new URL(response.url()).pathname === `${api}/inspections/${inspectionId}/focus/revisions`
    && response.request().method() === 'POST');
  await focus.getByRole('button', { name: 'Guardar delimitación', exact: true }).click();
  return await pending;
}

test('connected focus rejects outside points and preserves dated delimitations across follow-up visits', async ({ page }) => {
  test.skip(process.env.AGRO_LIVE_TEST !== '1', 'Requiere el backend de QA con PostGIS.');
  test.setTimeout(90_000);
  const { block, create, visit } = await prepareQaInspectionFarm(page);
  const original = await create('inspections', { ...visit, inspectedAt: `${qaVisitDay(-2)}T15:00:00Z` });
  const followUp = await create('inspections', { ...visit, parentInspectionId: original.id, inspectedAt: `${qaVisitDay(-1)}T15:00:00Z` });

  await page.goto('/#disease');
  // Fields and blocks were created through the API after the app loaded this farm.
  await page.reload();
  const dialog = page.getByRole('dialog', { name: 'Detalle de inspección' });
  const focus = dialog.getByRole('region', { name: 'Foco georreferenciado' });
  const openVisit = (id: number) => page.getByRole('button', { name: `Ver inspección ${id}`, exact: true }).click();
  const close = dialog.getByRole('button', { name: 'Cerrar', exact: true });
  await openVisit(original.id);
  await expect(focus).toContainText('Sin georreferenciar');
  await focus.getByRole('button', { name: 'Georreferenciar foco', exact: true }).click();
  await focus.getByLabel('Método de captura').fill('Punto GPS inicial');
  await focus.getByLabel('Precisión en metros (opcional)').fill('2.5');
  await addCoordinates(focus, [-74.13, 10.50]);
  expect((await saveRevision(page, focus, original.id)).status()).toBe(400);
  await expect(focus.getByRole('alert')).toContainText(/bloque/i);

  const point: FocusVertex = [-74.111, 10.50];
  await addCoordinates(focus, point);
  const pointResponse = await saveRevision(page, focus, original.id);
  expect(pointResponse.status(), await pointResponse.text()).toBe(201);
  const initial = await pointResponse.json() as FocusRevision;
  expect(initial).toMatchObject({ version: 1, inspectionId: original.id, blockId: block.id,
    geometry: { type: 'Point', coordinates: point }, accuracyMeters: 2.5, recordedByName: 'AgroVision QA' });
  await expect(focus).toContainText('Punto · Punto GPS inicial');
  await close.click();

  await openVisit(followUp.id);
  await expect(focus).toContainText('Punto · Punto GPS inicial');
  await focus.getByRole('button', { name: 'Nueva delimitación' }).click();
  await focus.getByRole('combobox', { name: 'Geometría', exact: true }).selectOption('Polygon');
  await focus.getByLabel('Método de captura').fill('Recorrido del perímetro');
  const vertices: FocusVertex[] = [[-74.115, 10.495], [-74.105, 10.495], [-74.11, 10.505]];
  for (const vertex of vertices) await addCoordinates(focus, vertex);
  const perimeterResponse = await saveRevision(page, focus, followUp.id);
  expect(perimeterResponse.status(), await perimeterResponse.text()).toBe(201);
  const perimeter = await perimeterResponse.json() as FocusRevision;
  expect(perimeter).toMatchObject({ focusId: initial.focusId, version: 2, inspectionId: followUp.id,
    geometry: { type: 'Polygon', coordinates: [[...vertices, vertices[0]]] } });
  await expect(focus).toContainText('Polígono · Recorrido del perímetro');

  await page.reload();
  const mappedFocus = page.getByLabel(new RegExp(`^Foco #${initial.focusId} · Picudos · `));
  await expect(mappedFocus.first()).toBeVisible();
  await page.getByText('Focos georreferenciados (1)', { exact: true }).click();
  await page.getByRole('button', { name: `Ver foco #${initial.focusId}`, exact: true }).click();
  await expect(focus).toContainText('Polígono · Recorrido del perímetro');
  await close.click();
  await openVisit(original.id);
  const revisions = focus.getByRole('combobox', { name: `Historial de delimitaciones del foco #${initial.focusId}` });
  await expect(revisions).toHaveValue('2');
  await expect(revisions.locator('option')).toHaveCount(2);
  await revisions.selectOption('1');
  await expect(focus).toContainText('Punto · Punto GPS inicial');
  await expect(focus.getByText(/Precisión 2.5 m/)).toBeVisible();
  await revisions.selectOption('2');
  await expect(focus).toContainText('Polígono · Recorrido del perímetro');
  await expect(focus.getByRole('region', { name: 'Mapa del foco fitosanitario' })).toBeVisible();
});


test('connected row focus snaps map clicks and keeps the draft across a competing revision', async ({ page }) => {
  test.skip(process.env.AGRO_LIVE_TEST !== '1', 'Requiere el backend de QA con PostGIS.');
  test.setTimeout(90_000);
  const { block, create, visit } = await prepareQaInspectionFarm(page);
  const row = await create('rows', { blockId: block.id, rowCode: 'Surco QA del foco',
    line: { type: 'LineString', coordinates: [[-74.116, 10.494], [-74.104, 10.506]] } });
  const inspection = await create('inspections', { ...visit, rowId: row.id, inspectedAt: `${qaVisitDay(-1)}T15:00:00Z` });

  await page.goto('/#disease');
  await page.reload();
  await page.getByRole('button', { name: `Ver inspección ${inspection.id}`, exact: true }).click();
  const focus = page.getByRole('region', { name: 'Foco georreferenciado', exact: true });
  await focus.getByRole('button', { name: 'Georreferenciar foco' }).click();
  await focus.getByLabel('Método de captura').fill('Punto sobre el surco');
  const map = focus.getByRole('region', { name: 'Mapa del foco fitosanitario' });

  // Click five screen pixels off the surveyed segment, within the row hit area.
  async function clickRow(fraction: number) {
    await map.scrollIntoViewIfNeeded();
    const stroke = map.locator('path.leaflet-interactive');
    await expect(stroke).toHaveCount(1);
    const position = await stroke.evaluate((node, fraction) => {
      const path = node as SVGPathElement;
      const point = path.getPointAtLength(path.getTotalLength() * fraction).matrixTransform(path.getScreenCTM()!);
      const bounds = path.closest('[role="region"]')!.getBoundingClientRect();
      return { x: point.x - bounds.left, y: point.y - bounds.top + 5 };
    }, fraction);
    await map.click({ position });
  }
  await clickRow(0.35);
  const initialResponse = await saveRevision(page, focus, inspection.id);
  expect(initialResponse.status(), await initialResponse.text()).toBe(201);
  const initial = await initialResponse.json() as FocusRevision;
  expect(initial).toMatchObject({ version: 1, rowId: row.id, geometry: { type: 'Point' } });
  await expect(focus).toContainText('Punto · Punto sobre el surco');

  await focus.getByRole('button', { name: 'Nueva delimitación' }).click();
  const method = focus.getByLabel('Método de captura');
  await method.fill('Segunda lectura de campo');
  await clickRow(0.7);
  const draft = focus.getByText(/^Latitud [-\d.]+, longitud [-\d.]+$/);
  await expect(draft).toBeVisible();
  const draftText = await draft.innerText();

  await create(`inspections/${inspection.id}/focus/revisions`, {
    version: 1, requestId: randomUUID(), geometry: { type: 'Point', coordinates: [-74.11, 10.50] },
    captureMethod: 'Revisión simultánea QA', accuracyMeters: 2,
  });
  const stale = await saveRevision(page, focus, inspection.id);
  expect(stale.status(), await stale.text()).toBe(409);
  await expect(focus.getByRole('status')).toContainText('Versión vigente 2');
  await expect(method).toHaveValue('Segunda lectura de campo');
  await expect(draft).toHaveText(draftText);
  await expect(focus.getByRole('button', { name: 'Guardar delimitación' })).toBeDisabled();

  await focus.getByRole('button', { name: 'Continuar con la versión 2', exact: true }).click();
  const saved = await saveRevision(page, focus, inspection.id);
  expect(saved.status(), await saved.text()).toBe(201);
  const result = await saved.json() as FocusRevision;
  expect(result).toMatchObject({ focusId: initial.focusId, rowId: row.id, version: 3, captureMethod: 'Segunda lectura de campo' });
  expect(result.geometry).toEqual(stale.request().postDataJSON().geometry);
  expect(result.geometry).not.toEqual(initial.geometry);
  if (result.geometry.type !== 'Point') throw new Error('Se esperaba un punto sobre el surco');
  const [longitude, latitude] = result.geometry.coordinates;
  expect(latitude - 10.494).toBeCloseTo(longitude + 74.116, 8);
  await page.reload();
  await page.getByRole('button', { name: `Ver inspección ${inspection.id}`, exact: true }).click();
  const history = focus.getByRole('combobox', { name: /Historial de delimitaciones/ });
  await expect(history).toHaveValue('3');
  await expect(history.locator('option')).toHaveCount(3);
  await history.selectOption('2');
  await expect(focus).toContainText('Revisión simultánea QA');
});
