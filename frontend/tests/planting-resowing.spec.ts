import { randomUUID } from 'node:crypto';
import { expect, test } from '@playwright/test';
import { localDate } from '../src/lib/domain';
import { preparePlantingPlan } from './support/planting-qa';
import { signInAsNewQaUser } from './support/qa-account';

test('a worker resows the selected row and the farm administrator verifies establishment', async ({ page, browser, baseURL }, testInfo) => {
  test.skip(process.env.AGRO_LIVE_TEST !== '1', 'Requiere la API y PostGIS de QA.');
  test.setTimeout(90_000);
  const { farmId, blockId, cycleId, planId, create, headers } = await preparePlantingPlan(page);
  const { viewport, isMobile, hasTouch } = testInfo.project.use;
  const workerContext = await browser.newContext({ baseURL, viewport, isMobile, hasTouch });
  try {
    const worker = await workerContext.newPage();
    await signInAsNewQaUser(worker);
    const identity = await worker.request.get('/api/v1/auth/me');
    await expect(identity).toBeOK();
    const { user } = await identity.json();
    const membership = await page.request.put('/api/v1/farms/' + farmId + '/members', {
      data: { email: user.email, role: 'WORKER' }, headers,
    });
    await expect(membership).toBeOK();
    const today = localDate();
    const row = await create('rows', { blockId, rowCode: 'SURCO-08',
      line: { coordinates: [[-74.116, 10.494], [-74.104, 10.506]] } });
    const lot = await create('planting/material-lots', { farmId, cycleId, materialType: 'IN_VITRO', crop: 'Plátano',
      variety: 'Hartón', supplier: 'Vivero QA', sourceReference: 'REPOSICIÓN-30', quantityReceived: 30, healthInspection: 'Conforme' });
    await create('planting/material-lots/' + lot.id + '/decision', { version: lot.version, status: 'ACCEPTED',
      quantityAccepted: 30, quantityRejected: 0, reason: 'Lote para reposición' });
    const planPath = 'planting/plans/' + planId;
    await create(planPath + '/approve', { version: 0, reason: 'Población inicial aprobada' });
    await create(planPath + '/task', {});
    await create(planPath + '/executions', { executedOn: today, plantsPlanted: 100, plantsRejected: 0, areaHa: 0.1, requestId: randomUUID() });

    await page.bringToFront();
    await page.goto('/#planting');
    await page.reload();
    await page.getByRole('button', { name: 'Más opciones del ciclo' }).click();
    await page.getByRole('button', { name: 'Seguimiento', exact: true }).click();
    const dialog = page.getByRole('dialog');
    await dialog.getByLabel('Surco del control').selectOption(String(row.id));
    await dialog.getByLabel('Plantas revisadas').fill('100');
    await dialog.getByLabel('Plantas sobrevivientes').fill('88');
    await dialog.getByLabel('Plantas muertas').fill('12');
    await dialog.getByRole('button', { name: 'Guardar seguimiento' }).click();
    await expect(dialog).not.toBeVisible();
    await page.getByRole('tab', { name: 'Seguimiento' }).click();
    await page.getByRole('button', { name: 'Programar resiembra' }).click();
    await dialog.getByRole('combobox', { name: 'Responsable', exact: true }).selectOption(String(user.id));
    await dialog.getByLabel('Fecha programada').fill(today);
    await dialog.getByRole('combobox', { name: 'Lote de material', exact: true }).selectOption(String(lot.id));
    await dialog.getByLabel('Plantas a resembrar').fill('10');
    await dialog.getByRole('button', { name: 'Crear tarea de resiembra' }).click();
    await expect(dialog).not.toBeVisible();

    await worker.bringToFront();
    await worker.goto('/#tasks');
    await worker.reload();
    await worker.getByRole('button', { name: /Resiembra.*SURCO-08/i }).click();
    await worker.getByRole('link', { name: 'Abrir resiembra del surco' }).click();
    await worker.getByRole('button', { name: 'Más opciones del ciclo' }).click();
    await worker.getByRole('button', { name: 'Actualizar etapa' }).click();
    await expect(worker.getByLabel('Nueva etapa').locator('option[value="CLOSED"]')).toHaveCount(0);
    await worker.getByRole('dialog').getByRole('button', { name: 'Cancelar' }).click();
    await worker.getByRole('button', { name: 'Registrar resiembra' }).click();
    const work = worker.getByRole('dialog');
    await work.getByLabel('Fecha de resiembra').fill(today);
    await work.getByLabel('Plantas resembradas').fill('8');
    await work.getByRole('button', { name: 'Guardar ejecución' }).click();
    await expect(work).not.toBeVisible();

    await page.bringToFront();
    await create('planting/cycles/' + cycleId + '/stages', { stage: 'CLOSED', observedOn: today });
    await page.reload();
    await expect(page.locator('.planting-detail-title')).toContainText('Cerrado');
    await page.getByRole('tab', { name: 'Seguimiento' }).click();
    await page.getByRole('button', { name: 'Verificar prendimiento' }).click();
    await dialog.getByLabel('Fecha de verificación').fill(today);
    await dialog.getByLabel('Plantas prendidas').fill('6');
    await dialog.getByRole('button', { name: 'Guardar verificación' }).click();
    await expect(dialog).not.toBeVisible();
    await page.reload();
    await page.getByRole('tab', { name: 'Seguimiento' }).click();
    await expect(page.getByText('6 plantas prendidas de 8 resembradas')).toBeVisible();
    await expect(page.getByText('Verificada', { exact: true })).toBeVisible();

    const overview = await page.request.get('/api/v1/planting?farmId=' + farmId);
    await expect(overview).toBeOK();
    const { resowings, materialLots, cycles } = await overview.json();
    expect(resowings).toHaveLength(1);
    const [resowing] = resowings;
    expect(resowing).toMatchObject({ status: 'VERIFIED', rowId: row.id, cycleId, materialLotId: lot.id, responsibleId: user.id,
      scheduledOn: today, plannedPlants: 10, replantedPlants: 8, establishedPlants: 6, executedOn: today, verifiedOn: today });
    expect(materialLots).toContainEqual(expect.objectContaining({ id: lot.id, quantityConsumed: 8, quantityReserved: 0, quantityAvailable: 22 }));
    expect(cycles[0].status).toBe('CLOSED');
    expect(cycles[0].establishmentChecks[0]).toMatchObject({ id: resowing.checkId, deadPlants: 12 });
    const assigned = await worker.request.get('/api/v1/tasks?farmId=' + farmId);
    await expect(assigned).toBeOK();
    expect(await assigned.json()).toContainEqual(expect.objectContaining({
      id: String(resowing.taskId), assigneeId: user.id, status: 'completed', resowingCheckId: resowing.checkId,
    }));
  } finally {
    await workerContext.close();
  }
});
