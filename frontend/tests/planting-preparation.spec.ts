import { expect, test } from '@playwright/test';
import { localDate } from '../src/lib/domain';

test('a manager creates the preparation task of a cycle from its calendar rule', async ({ page }) => {
  const farm = { id: 21, name: 'Finca de prueba' };
  const block = { id: 5, code: 'B5', areaHa: 2, field: { id: 2, name: 'Norte', farm } };
  const cycle = { id: 8, blockId: block.id, code: 'CICLO-P', crop: 'Plátano', status: 'DRAFT', currentStage: 'PLANNED',
    plannedPlantingFrom: '2099-03-31', plannedPlantingTo: '2099-04-05', version: 0, stageHistory: [], establishmentChecks: [] };
  const options = [
    { calendarId: 3, seasonName: 'Lluvias', preparationLeadDays: 30, scheduledOn: '2099-03-01' },
    { calendarId: 4, seasonName: 'Renovación', preparationLeadDays: 20, scheduledOn: '2099-03-11' },
  ];
  let task: object | null = null;
  const writes: unknown[] = [];
  await page.addInitScript(() => sessionStorage.setItem('agrovision.live', 'true'));
  await page.route('**/api/v1/**', async route => {
    const path = new URL(route.request().url()).pathname.slice('/api/v1'.length);
    if (path === '/planting/cycles/8/preparation-task' && route.request().method() === 'POST') {
      writes.push(route.request().postDataJSON());
      task = { ...options[1], taskId: 77, responsibleId: 2, responsibleName: 'Operario QA', status: 'pending' };
      await route.fulfill({ status: 201, json: task });
      return;
    }
    const responses: Record<string, unknown> = {
      '/auth/csrf': { token: 'csrf', headerName: 'X-CSRF-TOKEN' },
      '/auth/me': { user: { id: 1, name: 'QA', email: 'qa@example.com' },
        memberships: [{ farmId: farm.id, farmName: farm.name, role: 'AGRONOMIST' }] },
      '/farms': [farm], '/fields': [block.field], '/blocks': [block],
      '/tasks/assignees': [{ userId: 1, name: 'QA' }, { userId: 2, name: 'Operario QA' }],
      '/planting': { cycles: [cycle], materialLots: [], plans: [], executions: [], resowings: [] },
      '/planting/cycles/8/preparation-task': { task, options },
    };
    await route.fulfill({ json: responses[path] ?? [] });
  });

  await page.goto('/#planting');
  await page.getByRole('tab', { name: 'Plan de siembra' }).click();
  const section = page.getByRole('region', { name: 'Preparación del lote' });
  await expect(section).toContainText('Fecha de la tarea: 01 de mar de 2099');
  await section.getByLabel('Regla del calendario').selectOption('4');
  await expect(section).toContainText('11 de mar de 2099');
  await section.getByLabel('Responsable de la preparación').selectOption('2');
  await page.screenshot({ path: test.info().outputPath('preparation.png'), fullPage: true });
  await section.getByRole('button', { name: 'Crear tarea de preparación' }).click();
  await expect(section).toContainText('Tarea #77');
  expect(writes).toEqual([{ calendarId: 4, responsibleId: 2 }]);
  await page.reload();
  await page.getByRole('tab', { name: 'Plan de siembra' }).click();
  await expect(section).toContainText('Tarea #77 para el 11 de mar de 2099 · Responsable: Operario QA');
});

test('the demo keeps the preparation task and blocks it when the cycle closes', async ({ page }) => {
  await page.goto('/#planting');
  const dialog = page.getByRole('dialog');
  await page.locator('.planting-reference-heading').getByRole('button', { name: 'Nuevo ciclo' }).click();
  await dialog.getByLabel('Código del ciclo').fill('CICLO-PREP');
  await dialog.getByLabel('Inicio de siembra').fill(localDate());
  await dialog.getByLabel('Fin de siembra').fill(localDate());
  await dialog.getByRole('button', { name: 'Crear ciclo' }).click();
  await page.getByRole('tab', { name: 'Plan de siembra' }).click();
  const section = page.getByRole('region', { name: 'Preparación del lote' });
  await expect(section).toContainText('la tarea aparecerá atrasada');
  await section.getByLabel('Responsable de la preparación').selectOption({ index: 1 });
  await section.getByRole('button', { name: 'Crear tarea de preparación' }).click();
  await expect(section).toContainText('Pendiente');
  await page.getByRole('button', { name: 'Más opciones del ciclo' }).click();
  await page.getByRole('button', { name: 'Actualizar etapa' }).click();
  await dialog.getByLabel('Nueva etapa').selectOption('CLOSED');
  await dialog.getByRole('button', { name: 'Actualizar etapa' }).click();
  await expect(section).toContainText('Bloqueada');
});
