import { randomUUID } from 'node:crypto';
import { expect, type Page } from '@playwright/test';
import type { FertilizationData, FertilizationPlan } from '../../src/lib/fertilization';
import type { ShowFertilizationStep } from './fertilization-resilience-qa';
import { farmDay } from '../../src/lib/farm-business-date';

type Point = [longitude: number, latitude: number];
type Rectangle = { type: 'Polygon'; coordinates: Point[][] };
type Coverage = {
  coveredGeometry: { type: 'MultiPolygon'; coordinates: Point[][][] } | null;
  pendingGeometry: { type: 'MultiPolygon'; coordinates: Point[][][] } | null;
  blockHectares: number;
  coveredHectares: number;
  pendingHectares: number;
  unmappedApplicationCount: number;
};

function rectangle(west: number, south: number, east: number, north: number): Rectangle {
  return { type: 'Polygon', coordinates: [[[west, south], [east, south], [east, north], [west, north], [west, south]]] };
}

export async function verifyFertilizationSpatialCoverage(page: Page, farmId: number, assigneeId: number, show?: ShowFertilizationStep) {
  const api = '/api/v1';
  const csrfResponse = await page.request.get(`${api}/auth/csrf`);
  await expect(csrfResponse).toBeOK();
  const { headerName, token } = await csrfResponse.json() as { headerName: string; token: string };
  const headers = { [headerName]: token };
  const post = (resource: string, data: object) => page.request.post(`${api}/${resource}`, { data, headers });
  async function create<T = { id: number }>(resource: string, data: object): Promise<T> {
    const response = await post(resource, data);
    await expect(response, `Crear ${resource}`).toBeOK();
    return await response.json() as T;
  }

  const blockGeometry = rectangle(-74.104, 10.494, -74.102, 10.496);
  const firstPass = rectangle(-74.1038, 10.4942, -74.1026, 10.4958);
  const secondPass = rectangle(-74.1034, 10.4942, -74.1022, 10.4958);
  const field = await create('fields', { farmId, name: 'Campo QA de pasadas', polygon: blockGeometry, areaHa: 5 });
  const block = await create('blocks', { fieldId: field.id, code: 'Bloque QA de pasadas', polygon: blockGeometry, areaHa: 5 });
  const day = (offset: number) => farmDay(new Date(Date.now() + offset * 86_400_000));
  const scheduledOn = day(-1);
  const lastOccurrence = day(6);
  const analysis = await create('fertilization/analyses', {
    blockId: block.id, sampleType: 'SOIL', sampledOn: day(-2), laboratory: 'Laboratorio QA', reference: 'MUESTRA-QA-SOLAPE',
    depthCm: 15, results: [{ nutrient: 'B', unit: 'MG_KG', value: 0.4, method: 'Agua caliente' }],
  });
  const product = 'Fertilizante QA zonas superpuestas';
  const inventoryProduct = await create('inventory/products', {
    farmId, code: 'FERT-QA-SOLAPE', name: product, category: 'Fertilizantes', unit: 'kg', minimum: 0,
  });
  const lot = await create('inventory/lots', { farmId, productId: inventoryProduct.id, code: 'LOTE-QA-SOLAPE', unitCostCop: 250 });
  await create('inventory/movements', { farmId, lotId: lot.id, requestId: randomUUID(), direction: 'IN', quantity: 30 });
  const plan = await create<FertilizationPlan>('fertilization/plans', {
    blockId: block.id, analysisId: analysis.id, inventoryProductId: inventoryProduct.id, product,
    growthStage: 'Vegetativo', diagnosis: 'Comparar sectores declarados en pasadas superpuestas.', objective: 'Verificar la superficie única.',
    composition: 'Composición QA', dose: 10, doseUnit: 'KG_HA', coverage: 5, method: 'Aplicación QA', scheduledOn,
    scheduledTime: '08:00', assigneeId, followUpOn: lastOccurrence, recurrence: 'WEEKLY', recurrenceUntil: lastOccurrence,
  });
  const approved = await create<FertilizationPlan>(`fertilization/plans/${plan.id}/approve`, {
    version: plan.version, reason: 'Aprobación del escenario de cobertura georreferenciada.',
  });
  expect(approved.tasks).toHaveLength(2);
  const [mappedTask, pendingTask] = approved.tasks!;
  const applicationsResource = `fertilization/plans/${plan.id}/applications`;
  async function readCoverage(taskId?: number) {
    const query = taskId == null ? '' : `?taskId=${taskId}`;
    const response = await page.request.get(`${api}/fertilization/plans/${plan.id}/coverage${query}`);
    await expect(response).toBeOK();
    return await response.json() as Coverage;
  }

  await page.goto('/#fertilization');
  await page.reload();
  const plans = page.getByRole('button', { name: 'Planes', exact: true });
  const planRow = page.getByRole('row').filter({ hasText: product });
  const dialog = page.getByRole('dialog');
  const close = dialog.getByRole('button', { name: 'Cerrar', exact: true });
  for (const [index, geometry] of [firstPass, secondPass].entries()) {
    await plans.click();
    await planRow.getByRole('button', { name: 'Registrar aplicación', exact: true }).click();
    await dialog.getByLabel('Fecha y hora reales', { exact: true }).fill(`${scheduledOn}T08:00`);
    await dialog.getByRole('combobox', { name: 'Ocurrencia de aplicación', exact: true }).selectOption(String(mappedTask.taskId));
    await dialog.getByRole('combobox', { name: 'Lote de inventario', exact: true }).selectOption(String(lot.id));
    await dialog.getByLabel('Cantidad aplicada (kg)', { exact: true }).fill('10');
    await dialog.getByLabel('Cobertura real (ha)', { exact: true }).fill('2.3');
    await dialog.getByRole('button', { name: 'Dibujar zona aplicada', exact: true }).click();
    const drawingMap = dialog.getByLabel('Mapa para dibujar la zona aplicada', { exact: true });
    await expect(drawingMap).toBeVisible();
    for (const [longitude, latitude] of geometry.coordinates[0].slice(0, -1)) {
      await dialog.getByLabel('Latitud del vértice', { exact: true }).fill(String(latitude));
      await dialog.getByLabel('Longitud del vértice', { exact: true }).fill(String(longitude));
      await dialog.getByRole('button', { name: 'Añadir vértice', exact: true }).click();
    }
    await dialog.getByRole('button', { name: 'Cerrar perímetro', exact: true }).click();
    if (index === 0) {
      await show?.('Dibujar la zona aplicada', 'El perímetro de la primera pasada queda delimitado con cuatro vértices dentro del bloque.', drawingMap);
    }
    const saved = page.waitForResponse(response => new URL(response.url()).pathname === `${api}/${applicationsResource}`
      && response.request().method() === 'POST');
    await dialog.getByRole('button', { name: 'Guardar', exact: true }).click();
    const response = await saved;
    expect(response.status(), await response.text()).toBe(201);
    expect((await response.json()).coverageGeometry).toEqual(geometry);
    await expect(dialog).toHaveAccessibleName(/^Aplicación #/);
    await expect(dialog.getByLabel('Mapa de la zona aplicada', { exact: true })).toBeVisible();
    await page.reload();
    await expect(dialog).toBeHidden();
    if (index === 0) {
      const coverage = await readCoverage();
      expect(coverage.coveredHectares / coverage.blockHectares).toBeCloseTo(0.48, 3);
    }
  }

  const outside = await post(applicationsResource, {
    occurredAt: `${scheduledOn}T13:00:00Z`, quantity: 1, coverage: 1, method: 'Prueba de validación QA',
    inventoryLotId: lot.id, operationId: randomUUID(), taskId: mappedTask.taskId,
    coverageGeometry: rectangle(-74.105, 10.4942, -74.1036, 10.4958),
  });
  expect(outside.status(), await outside.text()).toBe(400);
  const savedData = await page.request.get(`${api}/fertilization?farmId=${farmId}`);
  await expect(savedData).toBeOK();
  expect((await savedData.json() as FertilizationData).applications.filter(application => application.planId === plan.id)).toHaveLength(2);

  const union = await readCoverage();
  expect(union.blockHectares).toBeGreaterThan(4);
  expect(union.coveredGeometry?.type).toBe('MultiPolygon');
  expect(union.pendingGeometry?.type).toBe('MultiPolygon');
  expect(union.unmappedApplicationCount).toBe(0);
  expect(union.coveredHectares / union.blockHectares).toBeCloseTo(0.64, 3);
  expect(union.pendingHectares / union.blockHectares).toBeCloseTo(0.36, 3);
  expect(union.coveredHectares + union.pendingHectares).toBeCloseTo(union.blockHectares, 3);
  expect((await readCoverage(mappedTask.taskId)).coveredHectares).toBeCloseTo(union.coveredHectares, 5);
  const pending = await readCoverage(pendingTask.taskId);
  expect(pending.coveredGeometry).toBeNull();
  expect(pending.coveredHectares).toBe(0);
  expect(pending.pendingHectares).toBeCloseTo(union.blockHectares, 5);

  await page.reload();
  await plans.click();
  await planRow.getByRole('button', { name: `Ver plan ${plan.id}`, exact: true }).click();
  const planMap = dialog.locator('.fertilization-plan-coverage');
  const metrics = planMap.getByLabel('Superficie georreferenciada del plan');
  const metricArea = (name: string) => metrics.getByText(name, { exact: true }).locator('..').locator('dd');
  const formatHectares = (ha: number) => `${new Intl.NumberFormat('es-CO', { maximumFractionDigits: 2 }).format(ha)} ha`;
  await expect(metricArea('Área cubierta (única)')).toHaveText(formatHectares(union.coveredHectares));
  await expect(metricArea('Área pendiente del bloque')).toHaveText(formatHectares(union.pendingHectares));
  const coveredZone = planMap.getByLabel('Zona cubierta', { exact: true });
  const pendingZone = planMap.getByLabel('Zona pendiente', { exact: true });
  await expect(coveredZone.first()).toBeVisible();
  await expect(pendingZone.first()).toBeVisible();
  const geographicMap = planMap.getByLabel('Mapa geográfico interactivo de la finca', { exact: true });
  await expect.poll(async () => {
    const [zone, map] = await Promise.all([coveredZone.first().boundingBox(), geographicMap.boundingBox()]);
    return zone && map ? Math.min(zone.width, zone.height) / Math.min(map.width, map.height) : 0;
  }).toBeGreaterThan(0.25);
  await show?.('Distinguir la zona cubierta de la pendiente', 'La unión de las dos pasadas cubre el 64 % del bloque. Queda 36 % pendiente y la parte superpuesta se cuenta una sola vez.', planMap);

  await planMap.getByRole('combobox', { name: 'Ocurrencia de cobertura', exact: true }).selectOption(String(pendingTask.taskId));
  await expect(metricArea('Área cubierta (única)')).toHaveText('0 ha');
  await expect(metricArea('Área pendiente del bloque')).toHaveText(formatHectares(union.blockHectares));
  await expect(coveredZone).toHaveCount(0);
  await expect(pendingZone.first()).toBeVisible();
  await show?.('Consultar una ocurrencia sin aplicar', 'El filtro de ocurrencias muestra el bloque pendiente hasta que se registre una pasada de esa tarea.', planMap);
  await close.click();
}
