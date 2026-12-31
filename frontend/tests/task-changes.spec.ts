import { expect, test } from '@playwright/test';
import type { Route } from '@playwright/test';
import { localDate } from '../src/lib/domain';
import { mockEventHistory } from './support/event-history';

const tomorrow = () => { const date = new Date(); date.setDate(date.getDate() + 1); return localDate(date); };

test('replans and cancels a demo task keeping the reasons', async ({ page }) => {
  await page.goto('/#tasks');
  const dialog = page.getByRole('dialog');
  await page.locator('.task-card').filter({ hasText: 'Revisión del sistema de riego' }).click();
  await dialog.getByRole('button', { name: 'Cambiar programación' }).click();
  await dialog.getByLabel('Motivo').fill('Turno ocupado');
  await dialog.getByRole('button', { name: 'Guardar programación' }).click();
  await expect(dialog.getByRole('alert')).toContainText('Cambia la fecha');
  await dialog.getByLabel('Nuevo responsable').selectOption({ label: 'Carlos Mendoza' });
  await dialog.getByLabel('Nueva hora').fill('11:30');
  await dialog.getByRole('button', { name: 'Guardar programación' }).click();
  await expect(dialog.getByRole('listitem')).toContainText('Daniel Contreras → Carlos Mendoza');
  await expect(dialog.getByRole('listitem')).toContainText('Motivo: Turno ocupado');

  await dialog.getByRole('button', { name: 'Cancelar tarea' }).click();
  await dialog.getByLabel('Motivo').fill('Labor duplicada');
  await dialog.getByRole('button', { name: 'Confirmar cancelación' }).click();
  await expect(dialog).toContainText('Cancelada');
  await expect(dialog.getByRole('button', { name: 'Iniciar tarea' })).toHaveCount(0);
  await expect(dialog.getByRole('button', { name: 'Cambiar programación' })).toHaveCount(0);
  await dialog.getByRole('button', { name: 'Cerrar' }).click();
  await expect(page.locator('.task-card').filter({ hasText: 'Revisión del sistema de riego' })).toHaveCount(0);

  await page.reload();
  await page.getByRole('button', { name: /^Canceladas/ }).click();
  await expect(page.locator('.task-card')).toHaveCount(1);
  await page.locator('.task-card').click();
  await expect(dialog).toContainText('Motivo: Labor duplicada');
});

for (const scenario of [{ role: 'ADMIN', belongsToPlan: false }, { role: 'ADMIN', belongsToPlan: true }, { role: 'WORKER', belongsToPlan: false }]) {
  test(`live task changes as ${scenario.role}${scenario.belongsToPlan ? ' on a planned task' : ''}`, async ({ page }) => {
    const farm = { id: 91, name: 'Finca de prueba' }; const field = { id: 11, name: 'División 1', farm };
    const block = { id: 12, code: 'A', field };
    let task = { id: '1', farmId: 91, fieldId: 11 as number | null, blockId: null as number | null, assigneeId: 42, assignee: 'Owner', title: 'Inspección', activity: 'scouting', date: localDate(), time: '07:00:00', priority: 'Media', status: 'pending', instructions: 'Inspeccionar.', version: 2 };
    const writes: unknown[] = []; const changes: unknown[] = []; let conflict = true;
    await page.addInitScript(() => sessionStorage.setItem('agrovision.live', 'true'));
    await page.route('**/api/v1/**', async (route: Route) => {
      const request = route.request(); const path = new URL(request.url()).pathname.replace('/api/v1', '');
      let response: unknown = [];
      if (path === '/auth/csrf') response = { token: 'task-csrf', headerName: 'X-CSRF-TOKEN' };
      else if (path === '/auth/me') response = { user: { id: 42, name: 'Owner', email: 'owner@example.com' }, memberships: [{ farmId: 91, farmName: farm.name, role: scenario.role }] };
      else if (path === '/farms') response = [farm];
      else if (path === '/fields') response = [field];
      else if (path === '/blocks') response = [block];
      else if (path === '/map/rows/disease') response = { type: 'FeatureCollection', features: [] };
      else if (path === '/tasks/assignees') response = [{ userId: 42, name: 'Owner' }, { userId: 43, name: 'Worker' }];
      else if (path === '/tasks') response = [task];
      else if (path === '/tasks/1/changes' && request.method() === 'GET') response = { belongsToPlan: scenario.belongsToPlan, changes };
      else if (path === '/tasks/1/changes') {
        if (conflict) { conflict = false; await route.fulfill({ status: 409, contentType: 'application/json', body: JSON.stringify({ detail: 'La tarea cambió. Actualiza la página antes de continuar.' }) }); return; }
        const body = request.postDataJSON(); writes.push(body);
        changes.unshift({ id: 1, action: 'REPLAN', previousDate: task.date, date: body.date, previousTime: '07:00:00', time: '07:00:00', previousAssignee: 'Owner', assignee: 'Worker', previousLocation: 'División 1', location: 'División 1 · A', reason: body.reason, changedBy: 'Owner', changedAt: '2026-10-02T12:00:00Z' });
        task = { ...task, date: body.date, assigneeId: 43, assignee: 'Worker', fieldId: null, blockId: 12, version: 3 }; response = task;
      }
      await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(response) });
    });
    await mockEventHistory(page);
    await page.goto('/#tasks');
    const dialog = page.getByRole('dialog');
    const loaded = page.waitForResponse('**/api/v1/tasks/1/changes');
    await page.locator('.task-card').click();
    await loaded;
    await expect(dialog.getByRole('button', { name: 'Iniciar tarea' })).toBeVisible();
    if (scenario.belongsToPlan) await expect(dialog).toContainText('pertenece a un plan o una visita');
    if (scenario.belongsToPlan || scenario.role === 'WORKER') {
      await expect(dialog.getByRole('button', { name: 'Cambiar programación' })).toHaveCount(0);
      await expect(dialog.getByRole('button', { name: 'Cancelar tarea' })).toHaveCount(0);
      return;
    }
    await dialog.getByRole('button', { name: 'Cambiar programación' }).click();
    await dialog.getByLabel('Nueva fecha').fill(tomorrow());
    await dialog.getByLabel('Nuevo responsable').selectOption('43');
    await dialog.getByLabel('Nueva ubicación').selectOption('block:12');
    await dialog.getByLabel('Motivo').fill('Suelo inundado');
    await dialog.getByRole('button', { name: 'Guardar programación' }).click();
    await expect(dialog.getByRole('alert')).toContainText('La tarea cambió');
    await expect(dialog.getByLabel('Motivo')).toHaveValue('Suelo inundado');
    await dialog.getByRole('button', { name: 'Guardar programación' }).click();
    await expect(dialog.getByRole('listitem')).toContainText('División 1 → División 1 · A');
    expect(writes).toEqual([{ date: tomorrow(), time: '07:00', assigneeId: 43, blockId: 12, reason: 'Suelo inundado', version: 2 }]);
    await dialog.getByRole('button', { name: 'Cerrar' }).click();
    await expect(page.locator('.task-card')).toHaveCount(0);
  });
}

test('a form opened before someone else changed the task does not overwrite that change', async ({ page }) => {
  const farm = { id: 91, name: 'Finca de prueba' }; const field = { id: 11, name: 'División 1', farm };
  let task = { id: '1', farmId: 91, fieldId: 11, blockId: null, assigneeId: 42, assignee: 'Owner', title: 'Inspección', activity: 'scouting', date: localDate(), time: '07:00:00', priority: 'Media', status: 'pending', instructions: 'Inspeccionar.', version: 2 };
  const versions: unknown[] = [];
  await page.addInitScript(() => sessionStorage.setItem('agrovision.live', 'true'));
  await page.route('**/api/v1/**', async (route: Route) => {
    const request = route.request(); const path = new URL(request.url()).pathname.replace('/api/v1', '');
    let response: unknown = [];
    if (path === '/auth/csrf') response = { token: 'task-csrf', headerName: 'X-CSRF-TOKEN' };
    else if (path === '/auth/me') response = { user: { id: 42, name: 'Owner', email: 'owner@example.com' }, memberships: [{ farmId: 91, farmName: farm.name, role: 'ADMIN' }] };
    else if (path === '/farms') response = [farm];
    else if (path === '/fields') response = [field];
    else if (path === '/map/rows/disease') response = { type: 'FeatureCollection', features: [] };
    else if (path === '/tasks/assignees') response = [{ userId: 42, name: 'Owner' }, { userId: 43, name: 'Worker' }];
    else if (path === '/tasks') response = [task];
    else if (request.method() === 'POST') {
      const { version } = request.postDataJSON(); versions.push(version);
      if (version !== task.version) { await route.fulfill({ status: 409, contentType: 'application/json', body: JSON.stringify({ detail: 'La tarea cambió. Actualiza la página antes de continuar.' }) }); return; }
      response = { ...task, version: version + 1 };
    } else if (path === '/tasks/1/changes') response = { belongsToPlan: false, changes: [] };
    await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(response) });
  });
  await mockEventHistory(page);
  await page.goto('/#tasks');
  const dialog = page.getByRole('dialog');
  await page.locator('.task-card').click();
  await dialog.getByRole('button', { name: 'Cambiar programación' }).click();
  await dialog.getByLabel('Nuevo responsable').selectOption('43');
  await dialog.getByLabel('Motivo').fill('Cambio de turno');

  task = { ...task, time: '15:00:00', version: 3 };
  await page.evaluate(() => window.dispatchEvent(new Event('focus')));
  await expect(dialog.locator('.detail-meta')).toContainText('15:00');
  await dialog.getByRole('button', { name: 'Guardar programación' }).click();
  await expect(dialog.getByRole('alert')).toContainText('La tarea cambió');

  await dialog.getByRole('button', { name: 'Volver' }).click();
  await dialog.getByRole('button', { name: 'Cambiar programación' }).click();
  await expect(dialog.getByLabel('Nueva hora')).toHaveValue('15:00');
  await dialog.getByLabel('Nuevo responsable').selectOption('43');
  await dialog.getByLabel('Motivo').fill('Cambio de turno');
  await dialog.getByRole('button', { name: 'Guardar programación' }).click();
  await expect(dialog.getByRole('button', { name: 'Cambiar programación' })).toBeVisible();
  expect(versions).toEqual([2, 3]);
});
