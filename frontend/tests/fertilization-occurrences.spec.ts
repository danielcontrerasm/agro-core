import { randomUUID } from 'node:crypto';
import { expect, test } from '@playwright/test';
import type { FertilizationData, FertilizationPlan } from '../src/lib/fertilization';
import { createQaFarm, signInAsNewQaUser } from './support/qa-account';
import { farmDay } from '../src/lib/farm-business-date';

test('connected occurrence rescheduling and balance cancellation preserve the plan history', async ({ page }) => {
  test.skip(process.env.AGRO_LIVE_TEST !== '1', 'Requires the isolated PostGIS backend.');
  test.setTimeout(90_000);
  await signInAsNewQaUser(page);
  await createQaFarm(page, 'Finca QA de cambios por ocurrencia');

  const api = '/api/v1';
  const [farm] = await (await page.request.get(`${api}/farms`)).json() as { id: number }[];
  const { user } = await (await page.request.get(`${api}/auth/me`)).json() as { user: { id: number } };
  const { headerName, token } = await (await page.request.get(`${api}/auth/csrf`)).json();
  async function create<T = { id: number }>(resource: string, data: object): Promise<T> {
    const response = await page.request.post(`${api}/${resource}`, { data, headers: { [headerName]: token } });
    await expect(response, resource).toBeOK();
    return await response.json() as T;
  }

  const day = (offset: number) => farmDay(new Date(Date.now() + offset * 86_400_000));
  const polygon = { coordinates: [[[-74.10, 10.50], [-74.11, 10.50], [-74.11, 10.51], [-74.10, 10.50]]] };
  const field = await create('fields', { farmId: farm.id, name: 'Campo QA', polygon, areaHa: 4 });
  const block = await create('blocks', { fieldId: field.id, code: 'Bloque QA', polygon, areaHa: 2 });
  const analysis = await create('fertilization/analyses', {
    blockId: block.id, sampleType: 'SOIL', sampledOn: day(-8), laboratory: 'Laboratorio QA', reference: 'MUESTRA-QA-22',
    depthCm: 15, results: [{ nutrient: 'B', unit: 'MG_KG', value: 0.4, method: 'Agua caliente' }],
  });
  const productName = 'Producto QA de reprogramación';
  const product = await create('inventory/products', {
    farmId: farm.id, code: 'FERT-QA-22', name: productName, category: 'Fertilizantes', unit: 'kg', minimum: 0,
  });
  const lot = await create('inventory/lots', { farmId: farm.id, productId: product.id, code: 'LOTE-QA-22', unitCostCop: 250 });
  await create('inventory/movements', { farmId: farm.id, lotId: lot.id, requestId: randomUUID(), direction: 'IN', quantity: 16 });
  const draft = await create<FertilizationPlan>('fertilization/plans', {
    blockId: block.id, analysisId: analysis.id, inventoryProductId: product.id, product: productName,
    growthStage: 'Vegetativo', diagnosis: 'Diagnóstico de QA', objective: 'Verificar la agenda y sus saldos.',
    composition: 'Composición QA', dose: 10, doseUnit: 'KG_HA', coverage: 1, method: 'Aplicación QA',
    scheduledOn: day(-6), scheduledTime: '08:00', assigneeId: user.id, followUpOn: day(5),
    recurrence: 'WEEKLY', recurrenceUntil: day(1),
  });
  const plan = await create<FertilizationPlan>(`fertilization/plans/${draft.id}/approve`, { version: draft.version, reason: 'Aprobación QA' });
  expect(plan.tasks).toHaveLength(2);
  const [first, second] = plan.tasks!;
  await create(`fertilization/plans/${plan.id}/applications`, {
    operationId: randomUUID(), taskId: first.taskId, occurredAt: `${day(-1)}T13:00:00Z`, inventoryLotId: lot.id,
    quantity: 4, coverage: 0.4, method: 'Aplicación QA',
  });

  await page.goto('/#fertilization');
  await page.reload();
  async function openPlan() {
    await page.getByRole('button', { name: 'Planes', exact: true }).click();
    await page.getByRole('button', { name: `Ver plan ${plan.id}`, exact: true }).click();
  }
  await openPlan();
  const detail = page.getByRole('dialog', { name: `Plan #${plan.id}`, exact: true });
  const tasks = detail.getByRole('table', { name: 'Tareas de fertilización del plan' });
  const taskRow = (taskId: number) => tasks.getByRole('row').filter({ has: page.getByText(`#${taskId}`, { exact: true }) });
  const rescheduleReason = 'El operario cambia de turno.';
  const cancellationReason = 'Se cancela la pasada adicional por condición de campo.';
  await taskRow(second.taskId).getByRole('button', { name: 'Reprogramar', exact: true }).click();
  await detail.getByLabel('Nueva fecha', { exact: true }).fill(day(3));
  await detail.getByLabel('Motivo', { exact: true }).fill(rescheduleReason);
  await detail.getByRole('button', { name: 'Guardar nueva fecha', exact: true }).click();
  await expect(detail).toContainText(rescheduleReason);

  await taskRow(first.taskId).getByRole('button', { name: 'Cancelar saldo pendiente', exact: true }).click();
  await detail.getByLabel('Motivo', { exact: true }).fill(cancellationReason);
  await detail.getByRole('button', { name: 'Confirmar cancelación', exact: true }).click();
  await expect(detail).toContainText(cancellationReason);

  await page.reload();
  await openPlan();
  await expect(detail).toContainText(rescheduleReason);
  await expect(detail).toContainText(cancellationReason);
  await expect(taskRow(first.taskId)).toContainText('4 / 0 kg');
  await expect(taskRow(first.taskId)).toContainText('6 kg');
  await expect(taskRow(second.taskId)).toContainText('0 / 10 kg');
  const planResponse = await page.request.get(`${api}/fertilization?farmId=${farm.id}`);
  await expect(planResponse).toBeOK();
  const { plans } = await planResponse.json() as FertilizationData;
  expect(plans.find(entry => entry.id === plan.id)).toMatchObject({
    totalQuantity: 20, appliedQuantity: 4, canceledQuantity: 6, pendingQuantity: 10,
    tasks: expect.arrayContaining([
      expect.objectContaining({ taskId: first.taskId, appliedQuantity: 4, canceledQuantity: 6, pendingQuantity: 0 }),
      expect.objectContaining({ taskId: second.taskId, occurrenceOn: day(3), pendingQuantity: 10 }),
    ]),
  });
  const response = await page.request.get(`${api}/tasks?farmId=${farm.id}`);
  await expect(response).toBeOK();
  expect(await response.json()).toEqual(expect.arrayContaining([expect.objectContaining({ id: String(second.taskId), date: day(3) })]));
});
