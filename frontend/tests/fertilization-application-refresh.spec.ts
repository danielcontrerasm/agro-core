import { expect, test, type Page, type Route } from '@playwright/test';
import type { FertilizationData } from '../src/lib/fertilization';
import type { InventoryOverview } from '../src/lib/inventory';
import type { Profile, Task } from '../src/lib/types';
import { mockEventHistory } from './support/event-history';

type SaveApplication = (route: Route, save: () => Record<string, unknown>) => Promise<void>;

async function openPlan(page: Page, saveApplication: SaveApplication, canLoadTasks: (records: FertilizationData) => boolean = () => true) {
  const farm = { id: 1, name: 'Finca QA' };
  const field = { id: 1, farm, name: 'Campo QA' };
  const block = { id: 1, field, code: 'A', crop: 'Banano', areaHa: 3 };
  const profile: Profile = { user: { id: 1, name: 'Admin QA', email: 'admin@example.test' },
    memberships: [{ farmId: farm.id, farmName: farm.name, role: 'ADMIN' }] };
  const sampleDate = '2024-06-11';
  const applicationDate = '2024-06-12';
  const productName = 'Fertilizante QA';
  const task: Task = { id: '3', farmId: farm.id, blockId: block.id, assigneeId: profile.user.id, assignee: profile.user.name,
    activity: 'fertilization', title: 'Aplicar fertilizante', date: applicationDate, time: '08:00', priority: 'Media', status: 'pending', instructions: 'Aplicación manual' };
  const records: FertilizationData = {
    analyses: [{ id: 1, blockId: block.id, sampleType: 'SOIL', sampledOn: sampleDate, laboratory: 'Lab QA', reference: 'QA-01',
      depthCm: 20, results: [], createdBy: profile.user.id }],
    plans: [{ id: 2, blockId: block.id, analysisId: 1, product: productName, growthStage: 'Vegetativo', diagnosis: 'Diagnóstico QA',
      objective: 'Objetivo QA', composition: 'Composición QA', dose: 5, doseUnit: 'KG_HA', coverage: 1, method: 'Manual',
      scheduledOn: applicationDate, scheduledTime: task.time, followUpOn: applicationDate, assigneeId: profile.user.id,
      taskId: 3, totalQuantity: 5, appliedQuantity: 0, status: 'APPROVED', version: 2, createdBy: profile.user.id, followups: [] }],
    applications: [],
  };
  const inventory: InventoryOverview = {
    products: [{ id: 4, code: 'QA', name: productName, category: 'Fertilizantes', unit: 'kg', minimum: 0, balance: 6, available: 6, lowStock: false }],
    lots: [{ id: 5, productId: 4, code: 'LOTE-QA', expiresOn: null, status: 'AVAILABLE', balance: 6, hasUnitCost: true }],
    movements: { entries: [], nextBeforeId: null },
  };
  const responses: Record<string, unknown> = {
    '/auth/me': profile, '/auth/csrf': { token: 'qa-token', headerName: 'X-CSRF-TOKEN' },
    '/farms': [farm], '/fields': [field], '/blocks': [block], '/tasks': [task],
    '/fertilization': records, '/inventory': inventory,
  };

  const operationIds: string[] = [];

  await page.addInitScript(() => sessionStorage.setItem('agrovision.live', 'true'));
  await page.route('**/api/v1/**', async route => {
    const request = route.request();
    const resource = new URL(request.url()).pathname.slice('/api/v1'.length);
    if (resource === '/fertilization/plans/2/applications' && request.method() === 'POST') {
      const payload = request.postDataJSON();
      operationIds.push(payload.operationId);
      return saveApplication(route, () => {
        const saved = records.applications.find(application => application.operationId === payload.operationId);
        if (saved) return { ...saved };
        const application = { ...payload, id: 7 + records.applications.length, planId: 2, eventId: 8, taskId: 3, lot: 'LOTE-QA', createdBy: profile.user.id };
        records.applications.push(application);
        records.plans[0].appliedQuantity += application.quantity;
        return application;
      });
    }
    if (resource === '/fertilization/applications/7/corrections') {
      const { operationId, version, quantity, reason } = request.postDataJSON();
      const application = records.applications[0];
      if (version !== (application.version ?? 0)) return route.fulfill({ status: 409, json: { detail: 'La aplicación cambió.' } });
      const correction = { id: 1, previousQuantity: application.quantity, quantity, reason, correctedBy: 1, correctedAt: '2024-06-13T12:00:00Z', inventoryMovementId: 12, previousCostCop: 250, costCop: 125 };
      Object.assign(application, { quantity, version: version + 1, corrections: [correction], costCop: 125 });
      operationIds.push(operationId);
      return route.fulfill({ status: 201, json: application });
    }
    if (resource === '/tasks' && !canLoadTasks(records)) {
      return route.fulfill({ status: 503, json: { detail: 'Tareas temporalmente no disponibles' } });
    }
    return route.fulfill({ json: responses[resource] ?? [] });
  });
  await mockEventHistory(page);

  await page.goto('/#fertilization');
  await page.getByRole('button', { name: 'Planes', exact: true }).click();
  const editor = page.getByRole('dialog', { name: 'Registrar aplicación', exact: true });
  async function fillApplication() {
    await page.getByRole('row').filter({ hasText: productName }).getByRole('button', { name: 'Registrar aplicación', exact: true }).click();
    await editor.getByLabel('Fecha y hora reales').fill(`${applicationDate}T08:00`);
    await editor.getByLabel('Lote de inventario').selectOption('5');
    await editor.getByLabel('Cantidad aplicada (kg)').fill('1');
    await editor.getByLabel('Cobertura real (ha)').fill('1');
  }
  return { records, operationIds, editor, fillApplication, save: editor.getByRole('button', { name: 'Guardar', exact: true }) };
}

test('a saved fertilizer application remains open for photos when the farm refresh fails', async ({ page }) => {
  const { records, fillApplication, save } = await openPlan(page,
    (route, saveRecord) => route.fulfill({ status: 201, json: saveRecord() }), saved => !saved.applications.length);
  await fillApplication();
  await save.click();

  const application = page.getByRole('dialog', { name: 'Aplicación #7', exact: true });
  await expect(application.getByRole('alert')).toContainText('La aplicación se guardó. Actualiza la finca');
  await expect(application.getByRole('region', { name: 'Fotos adjuntas' }).getByRole('button', { name: 'Elegir fotos' })).toBeEnabled();
  expect(records.applications).toHaveLength(1);
});

test('an application whose response was lost is recovered instead of being registered again', async ({ page }) => {
  const { records, fillApplication, save } = await openPlan(page, async (route, saveRecord) => {
    saveRecord();
    await route.abort('connectionreset');
  });
  await fillApplication();
  await save.click();

  await expect(page.getByRole('dialog', { name: 'Aplicación #7', exact: true })).toBeVisible();
  expect(records.applications).toHaveLength(1);
});

test('reopening an application without confirmation repeats the same operation', async ({ page }) => {
  let attempts = 0;
  const { operationIds, editor, fillApplication, save } = await openPlan(page, async (route, saveRecord) => {
    attempts++;
    if (attempts === 1) return route.abort('connectionreset');
    await route.fulfill({ status: 201, json: saveRecord() });
  });
  await fillApplication();
  await save.click();
  await expect(editor.getByRole('alert')).toContainText('No se pudo confirmar si la aplicación quedó guardada');
  await editor.getByRole('button', { name: 'Cancelar', exact: true }).click();
  await fillApplication();
  await save.click();

  await expect(page.getByRole('dialog', { name: 'Aplicación #7', exact: true })).toBeVisible();
  expect(operationIds).toHaveLength(2);
  expect(operationIds[1]).toBe(operationIds[0]);
});

test('a retry rejected by an expired session keeps the operation that was never confirmed', async ({ page }) => {
  let attempts = 0;
  const { operationIds, editor, fillApplication, save } = await openPlan(page, async (route, saveRecord) => {
    attempts++;
    if (attempts === 1) return route.abort('connectionreset');
    if (attempts === 2) return route.fulfill({ status: 401, json: { detail: 'La sesión expiró.' } });
    await route.fulfill({ status: 201, json: saveRecord() });
  });
  await fillApplication();
  await save.click();
  await expect(editor.getByRole('alert')).toContainText('No se pudo confirmar si la aplicación quedó guardada');
  await save.click();
  await expect(editor.getByRole('alert')).toContainText('La sesión expiró');
  await editor.getByRole('button', { name: 'Cancelar', exact: true }).click();
  await fillApplication();
  await save.click();

  await expect(page.getByRole('dialog', { name: 'Aplicación #7', exact: true })).toBeVisible();
  expect(operationIds).toHaveLength(3);
  expect(new Set(operationIds).size).toBe(1);
});

test('an administrator corrects the applied quantity with a reason and sees the linked adjustment', async ({ page }) => {
  const { records, fillApplication, save } = await openPlan(page, (route, saveRecord) =>
    route.fulfill({ status: 201, json: Object.assign(saveRecord(), { inventoryMovementId: 11 }) }));
  await fillApplication();
  await save.click();

  const application = page.getByRole('dialog', { name: 'Aplicación #7', exact: true });
  await application.getByRole('button', { name: 'Corregir cantidad', exact: true }).click();
  const form = application.getByRole('form', { name: 'Corregir cantidad aplicada' });
  await form.getByLabel('Motivo').fill('La bitácora registra medio kilo');
  await form.getByRole('button', { name: 'Guardar corrección' }).click();
  await expect(form.getByRole('alert')).toContainText('Indica una cantidad distinta');
  await form.getByLabel('Cantidad correcta (kg)').fill('0.5');
  await form.getByRole('button', { name: 'Guardar corrección' }).click();

  const history = application.getByRole('list', { name: 'Historial de correcciones' });
  await expect(history).toContainText('1 → 0,5 kg');
  await expect(history).toContainText('La bitácora registra medio kilo');
  await expect(history).toContainText('Ajuste de inventario #12');
  await expect(form).toBeHidden();
  expect(records.applications[0].quantity).toBe(0.5);
});

test('a correction whose response was lost is not reported as unsaved and repeats the same operation', async ({ page }) => {
  const { operationIds, fillApplication, save } = await openPlan(page, (route, saveRecord) =>
    route.fulfill({ status: 201, json: Object.assign(saveRecord(), { inventoryMovementId: 11 }) }));
  await fillApplication();
  await save.click();
  let isFirstAttempt = true;
  await page.route('**/fertilization/applications/7/corrections', async route => {
    if (!isFirstAttempt) return route.fallback();
    isFirstAttempt = false;
    operationIds.push(route.request().postDataJSON().operationId);
    await route.abort('connectionreset');
  });

  const application = page.getByRole('dialog', { name: 'Aplicación #7', exact: true });
  await application.getByRole('button', { name: 'Corregir cantidad', exact: true }).click();
  const form = application.getByRole('form', { name: 'Corregir cantidad aplicada' });
  await form.getByLabel('Cantidad correcta (kg)').fill('0.5');
  await form.getByLabel('Motivo').fill('La bitácora registra medio kilo');
  await form.getByRole('button', { name: 'Guardar corrección' }).click();
  await expect(form.getByRole('alert')).toContainText('No se pudo confirmar si la corrección quedó guardada');
  await form.getByRole('button', { name: 'Guardar corrección' }).click();

  await expect(application.getByRole('list', { name: 'Historial de correcciones' })).toContainText('1 → 0,5 kg');
  expect(operationIds[2]).toBe(operationIds[1]);
});

test('an occurrence whose balance was canceled is not offered again after a correction reduces it', async ({ page }) => {
  const { records } = await openPlan(page, route => route.abort());
  const planRow = page.getByRole('row').filter({ hasText: records.plans[0].product });
  const occurrence = { taskId: 3, scheduledOn: records.plans[0].scheduledOn, version: 1, status: 'progress' as const,
    plannedQuantity: 10, appliedQuantity: 3, pendingQuantity: 7 };
  async function showOccurrence(canceledQuantity: number, pendingQuantity: number) {
    Object.assign(records.plans[0], { recurrence: 'WEEKLY', totalQuantity: 10, appliedQuantity: 3, canceledQuantity, pendingQuantity,
      tasks: [{ ...occurrence, canceledQuantity, pendingQuantity }] });
    await page.reload();
    await page.getByRole('button', { name: 'Planes', exact: true }).click();
    await expect(planRow).toBeVisible();
  }
  const apply = planRow.getByRole('button', { name: 'Registrar aplicación', exact: true });

  await showOccurrence(0, 7);
  await expect(apply).toBeVisible();
  await showOccurrence(6, 1);
  await expect(apply).toHaveCount(0);
});

test('the plan says that its areas use the outline the block had at the last application', async ({ page }) => {
  await openPlan(page, route => route.abort());
  let usesPreviousOutline = true;
  await page.route('**/api/v1/fertilization/plans/2/coverage', route => route.fulfill({ json: { planId: 2, taskId: null, coveredGeometry: null,
    pendingGeometry: null, coveredHectares: 3, pendingHectares: 0, blockHectares: 3, unmappedApplicationCount: 0, usesPreviousOutline } }));
  const openDetail = () => page.getByRole('row').filter({ hasText: 'Fertilizante QA' }).getByRole('button', { name: /^Ver plan/ }).click();
  const coverage = page.getByRole('dialog').locator('.fertilization-plan-coverage');
  const notice = coverage.getByText('El contorno del bloque cambió después de la última aplicación.', { exact: false });
  await openDetail();
  await expect(notice).toBeVisible();

  usesPreviousOutline = false;
  await page.reload();
  await page.getByRole('button', { name: 'Planes', exact: true }).click();
  await openDetail();
  await expect(coverage.getByText('Área del bloque', { exact: true })).toBeVisible();
  await expect(notice).toHaveCount(0);
});
