import { expect, test } from '@playwright/test';
import type { Page, Route } from '@playwright/test';
import { mockEventHistory } from './support/event-history';

test('creates, completes and documents a preventive assignment in demo mode', async ({ page }) => {
  await page.goto('/#disease');
  await page.getByRole('button', { name: 'Prevención', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Medidas preventivas', exact: true })).toBeVisible();

  await page.getByRole('button', { name: 'Nueva medida', exact: true }).click();
  let dialog = page.getByRole('dialog');
  await dialog.getByLabel('Código interno').fill('monitoreo-raiz');
  await dialog.getByLabel('Nombre visible').fill('Monitoreo de raíz');
  await dialog.getByLabel('Instrucciones').fill('Revisar plantas seleccionadas y registrar cambios visibles.');
  await dialog.getByRole('button', { name: 'Guardar medida', exact: true }).click();
  await expect(dialog).not.toBeVisible();

  await page.getByRole('button', { name: 'Asignar medida', exact: true }).click();
  dialog = page.getByRole('dialog');
  await dialog.getByLabel('Medida').selectOption({ label: 'Monitoreo de raíz' });
  await dialog.getByLabel('Bloque').selectOption({ label: 'Bloque A' });
  await dialog.getByRole('button', { name: 'Asignar medida', exact: true }).click();
  await expect(dialog).not.toBeVisible();

  const row = page.locator('tbody tr').filter({ hasText: 'Monitoreo de raíz' });
  await expect(row).toContainText('Bloque A');
  await row.getByRole('button', { name: 'Ver medida 3', exact: true }).click();
  dialog = page.getByRole('dialog');
  await dialog.getByLabel('Estado').selectOption('COMPLETED');
  await dialog.getByLabel('Resultado o notas de cierre').fill('Sin hallazgos y recorrido completado.');
  await dialog.getByRole('button', { name: 'Actualizar estado', exact: true }).click();
  await expect(dialog).toContainText('Completada');

  await dialog.getByLabel('Referencia del archivo').fill('prevencion/bloque-a.jpg');
  await dialog.getByLabel('Tipo de contenido').fill('image/jpeg');
  await dialog.getByRole('button', { name: 'Adjuntar evidencia', exact: true }).click();
  await expect(dialog).toContainText('prevencion/bloque-a.jpg');
});

test('edits and deactivates a template without changing the work already assigned', async ({ page }) => {
  await page.goto('/#disease');
  await page.getByRole('button', { name: 'Prevención', exact: true }).click();
  const library = page.locator('.preventive-library');
  const dialog = page.getByRole('dialog');

  await library.getByRole('button', { name: 'Editar Monitoreo semanal de hojas' }).click();
  await expect(dialog.getByLabel('Código interno')).toBeDisabled();
  await dialog.getByLabel('Nombre visible').fill('Monitoreo quincenal');
  await dialog.getByLabel('Instrucciones').fill('Revisar veinte plantas por surco.');
  await dialog.getByRole('button', { name: 'Guardar cambios' }).click();
  await expect(dialog).not.toBeVisible();
  await expect(library).toContainText('Revisar veinte plantas por surco.');
  await page.getByRole('button', { name: 'Ver medida 1', exact: true }).click();
  await expect(dialog).toContainText('Revisa diez plantas por surco');
  await dialog.getByRole('button', { name: 'Cerrar' }).click();

  await library.getByRole('button', { name: 'Desactivar Monitoreo quincenal' }).click();
  await expect(dialog).toContainText('Asignaciones pendientes: 1');
  await dialog.getByRole('button', { name: 'Desactivar medida' }).click();
  await expect(dialog).not.toBeVisible();
  await expect(library).not.toContainText('Monitoreo quincenal');
  await page.reload();
  await page.getByRole('button', { name: 'Prevención', exact: true }).click();
  await expect(library).toContainText('Retiro de material afectado');
  await expect(library).not.toContainText('Monitoreo quincenal');
  await expect(page.getByRole('button', { name: 'Ver medida 1', exact: true })).toBeVisible();
});

async function openLivePrevention(page: Page, role: 'ADMIN' | 'WORKER', handle: (route: Route, path: string, method: string) => Promise<unknown>) {
  const farm = { id: 91, name: 'Finca de prueba' };
  const template = { id: 5, farmId: 91, code: 'monitoreo', name: 'Monitoreo', category: 'MONITORING', instructions: 'Revisar diez plantas.', active: true, createdByUserId: 42, creatorName: 'Owner', createdAt: '2026-10-01T12:00:00Z', version: 3 };
  const assignment = { id: 8, farmId: 91, templateId: 5, templateCode: 'monitoreo', templateName: 'Monitoreo', category: 'MONITORING', instructions: 'Revisar diez plantas.', blockId: 12, blockCode: 'A', scheduledFor: '2026-10-25', assignedToUserId: 42, assignedToName: 'Owner', status: 'PLANNED', createdByUserId: 42, creatorName: 'Owner', createdAt: '2026-10-01T12:00:00Z', updatedAt: '2026-10-01T12:00:00Z', version: 0, evidence: [] };
  await page.addInitScript(() => sessionStorage.setItem('agrovision.live', 'true'));
  await page.route('**/api/v1/**', async route => {
    const request = route.request(); const path = new URL(request.url()).pathname.replace('/api/v1', ''); const method = request.method();
    let response = await handle(route, path, method);
    if (response === 'handled') return;
    if (response === undefined) {
      response = [];
      if (path === '/auth/csrf') response = { token: 'preventive-csrf', headerName: 'X-CSRF-TOKEN' };
      else if (path === '/auth/me') response = { user: { id: 42, name: 'Owner', email: 'owner@example.com' }, memberships: [{ farmId: 91, farmName: farm.name, role }] };
      else if (path === '/farms') response = [farm];
      else if (path === '/fields') response = [{ id: 11, name: 'División 1', farm }];
      else if (path === '/blocks') response = [{ id: 12, code: 'A', field: { id: 11, name: 'División 1', farm } }];
      else if (path === '/preventive-measures') response = [template];
      else if (path === '/preventive-assignments' && method === 'GET') response = [assignment];
      else if (path === '/map/rows/disease') response = { type: 'FeatureCollection', features: [] };
    }
    await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(response) });
  });
  await mockEventHistory(page);
  await page.goto('/#disease');
  await page.getByRole('button', { name: 'Prevención', exact: true }).click();
  await expect(page.locator('.preventive-library')).toContainText('Monitoreo');
  return { template, assignment };
}

test('live template edit sends its version, reports a conflict and deactivates', async ({ page }) => {
  const writes: unknown[] = [];
  await openLivePrevention(page, 'ADMIN', async (route, path, method) => {
    if (path !== '/preventive-measures/5') return undefined;
    writes.push(method === 'PUT' ? route.request().postDataJSON() : method);
    if (method === 'PUT') await route.fulfill({ status: 409, contentType: 'application/json', body: JSON.stringify({ detail: 'La medida preventiva cambió; actualiza antes de guardarla' }) });
    else await route.fulfill({ status: 204 });
    return 'handled';
  });
  const dialog = page.getByRole('dialog');
  await page.getByRole('button', { name: 'Editar Monitoreo' }).click();
  await dialog.getByLabel('Instrucciones').fill('Revisar veinte plantas.');
  await dialog.getByRole('button', { name: 'Guardar cambios' }).click();
  await expect(dialog.getByRole('alert')).toContainText('La medida preventiva cambió');
  await expect(dialog.getByLabel('Instrucciones')).toHaveValue('Revisar veinte plantas.');
  await dialog.getByRole('button', { name: 'Cancelar' }).click();
  await page.getByRole('button', { name: 'Desactivar Monitoreo' }).click();
  await dialog.getByRole('button', { name: 'Desactivar medida' }).click();
  await expect(dialog).not.toBeVisible();
  expect(writes).toEqual([{ name: 'Monitoreo', category: 'MONITORING', instructions: 'Revisar veinte plantas.', version: 3 }, 'DELETE']);
});

test('live worker cannot edit or deactivate templates', async ({ page }) => {
  await openLivePrevention(page, 'WORKER', async () => undefined);
  await expect(page.getByRole('button', { name: 'Nueva medida' })).toHaveCount(0);
  await expect(page.getByRole('button', { name: /^Editar / })).toHaveCount(0);
  await expect(page.getByRole('button', { name: /^Desactivar / })).toHaveCount(0);
  await page.getByRole('button', { name: 'Ver medida 8' }).click();
  await expect(page.getByRole('dialog')).toContainText('Owner');
  await expect(page.getByRole('button', { name: 'Cambiar responsable' })).toHaveCount(0);
});

test('assigns a measure to another person and changes the assignee keeping who did it', async ({ page }) => {
  await page.goto('/#disease');
  await page.getByRole('button', { name: 'Prevención', exact: true }).click();
  await page.getByRole('button', { name: 'Asignar medida', exact: true }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByLabel('Bloque').selectOption({ label: 'Bloque A' });
  await dialog.getByRole('combobox', { name: 'Responsable', exact: true }).selectOption({ label: 'María Rodríguez' });
  await dialog.getByRole('button', { name: 'Asignar medida', exact: true }).click();
  await expect(dialog).not.toBeVisible();
  const row = page.locator('tbody tr').filter({ hasText: 'Bloque A' });
  await expect(row).toContainText('María Rodríguez');

  await row.getByRole('button', { name: /^Ver medida/ }).click();
  await dialog.getByLabel('Nuevo responsable').selectOption({ label: 'Carlos Mendoza' });
  await dialog.getByRole('button', { name: 'Cambiar responsable' }).click();
  await expect(dialog.getByRole('listitem')).toContainText('María Rodríguez → Carlos Mendoza · Daniel Contreras');
  await dialog.getByRole('button', { name: 'Cerrar' }).click();
  await expect(row).toContainText('Carlos Mendoza');
});

test('live reassignment sends the version and shows the saved history', async ({ page }) => {
  const writes: unknown[] = []; const changes: unknown[] = [];
  await openLivePrevention(page, 'ADMIN', async (route, path) => {
    if (path === '/tasks/assignees') return [{ userId: 42, name: 'Owner' }, { userId: 43, name: 'Worker' }];
    if (path === '/preventive-assignments/8/assignee-changes') return changes;
    if (path !== '/preventive-assignments/8/assignee') return undefined;
    writes.push(route.request().postDataJSON());
    changes.push({ id: 1, previousAssigneeId: 42, previousAssigneeName: 'Owner', assigneeId: 43, assigneeName: 'Worker', changedByUserId: 42, changedByName: 'Owner', changedAt: '2026-10-02T12:00:00Z' });
    return { id: 8, farmId: 91, templateId: 5, templateCode: 'monitoreo', templateName: 'Monitoreo', category: 'MONITORING', instructions: 'Revisar diez plantas.', blockId: 12, blockCode: 'A', scheduledFor: '2026-10-25', assignedToUserId: 43, assignedToName: 'Worker', status: 'PLANNED', createdByUserId: 42, creatorName: 'Owner', createdAt: '2026-10-01T12:00:00Z', updatedAt: '2026-10-02T12:00:00Z', version: 1, evidence: [] };
  });
  const dialog = page.getByRole('dialog');
  await page.getByRole('button', { name: 'Ver medida 8' }).click();
  await dialog.getByLabel('Nuevo responsable').selectOption('43');
  await dialog.getByRole('button', { name: 'Cambiar responsable' }).click();
  await expect(dialog.getByRole('listitem')).toContainText('Owner → Worker');
  expect(writes).toEqual([{ assignedToUserId: 43, version: 0 }]);
});

test('attaching evidence clears the form without an error and keeps the assignee history on screen', async ({ page }) => {
  let fails = true;
  await openLivePrevention(page, 'ADMIN', async (route, path, method) => {
    if (path === '/preventive-assignments/8/assignee-changes') return [{ id: 1, previousAssigneeId: 43, previousAssigneeName: 'Worker', assigneeId: 42, assigneeName: 'Owner', changedByUserId: 42, changedByName: 'Owner', changedAt: '2026-10-02T12:00:00Z' }];
    if (path !== '/preventive-assignments/8/evidence' || method !== 'POST') return undefined;
    if (fails) { fails = false; await route.fulfill({ status: 503, contentType: 'application/json', body: JSON.stringify({ detail: 'Servicio no disponible' }) }); return 'handled'; }
    return { id: 1, assignmentId: 8, ...route.request().postDataJSON(), createdByUserId: 42, authorName: 'Owner', createdAt: '2026-10-02T12:00:00Z' };
  });
  const dialog = page.getByRole('dialog');
  await page.getByRole('button', { name: 'Ver medida 8' }).click();
  await expect(dialog).toContainText('Worker → Owner');
  const reference = dialog.getByLabel('Referencia del archivo');
  await reference.fill('prevencion/bloque-a.jpg');
  await dialog.getByRole('button', { name: 'Adjuntar evidencia' }).click();
  await expect(dialog.getByRole('alert')).toBeVisible();
  await expect(reference).toHaveValue('prevencion/bloque-a.jpg');
  await dialog.getByRole('button', { name: 'Adjuntar evidencia' }).click();
  await expect(dialog.locator('.media-record')).toContainText('prevencion/bloque-a.jpg');
  await expect(reference).toHaveValue('');
  await expect(dialog.getByRole('alert')).toHaveCount(0);
  await expect(dialog).toContainText('Worker → Owner');
});

test('says when the team could not be loaded and still allows assigning to oneself', async ({ page }) => {
  await openLivePrevention(page, 'ADMIN', async (route, path) => {
    if (path !== '/tasks/assignees') return undefined;
    await route.fulfill({ status: 503, contentType: 'application/json', body: '{}' });
    return 'handled';
  });
  const dialog = page.getByRole('dialog');
  await page.getByRole('button', { name: 'Ver medida 8' }).click();
  await expect(dialog).toContainText('No se pudo cargar el equipo');
  await dialog.getByRole('button', { name: 'Cerrar' }).click();
  await page.getByRole('button', { name: 'Asignar medida', exact: true }).click();
  await expect(dialog).toContainText('No se pudo cargar el equipo');
  await expect(dialog.getByRole('combobox', { name: 'Responsable', exact: true })).toHaveValue('42');
});
