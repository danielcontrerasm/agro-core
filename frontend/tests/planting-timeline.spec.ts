import { expect, test } from '@playwright/test';

test('the cycle history lists decisions with their author and recovers from a failed load', async ({ page }) => {
  const farm = { id: 21, name: 'Finca de prueba' };
  const block = { id: 5, code: 'B5', areaHa: 2, field: { id: 2, name: 'Norte', farm } };
  const cycle = { id: 8, blockId: block.id, code: 'CICLO-H', crop: 'Plátano', variety: 'Hartón', status: 'CLOSED', closedOn: '2026-12-20',
    currentStage: 'CLOSED', plannedPlantingFrom: '2026-11-01', plannedPlantingTo: '2026-11-10', version: 3, stageHistory: [], establishmentChecks: [] };
  const base = { occurredOn: null, recordedAt: null, actorId: 1, actorName: 'Agrónoma QA', stage: null, detail: null, notes: null };
  let isFailing = true;
  await page.addInitScript(() => sessionStorage.setItem('agrovision.live', 'true'));
  await page.route('**/api/v1/**', async route => {
    const path = new URL(route.request().url()).pathname.slice('/api/v1'.length);
    if (path === '/planting/cycles/8/timeline' && isFailing) {
      await route.fulfill({ status: 503, json: { detail: 'Servicio no disponible' } });
      return;
    }
    const responses: Record<string, unknown> = {
      '/auth/me': { user: { id: 1, name: 'QA', email: 'qa@example.com' },
        memberships: [{ farmId: farm.id, farmName: farm.name, role: 'WORKER' }] },
      '/farms': [farm], '/fields': [block.field], '/blocks': [block],
      '/planting': { cycles: [cycle], materialLots: [], plans: [], executions: [], resowings: [] },
      '/planting/cycles/8/timeline': [
        { ...base, type: 'STAGE_OBSERVED', recordId: 4, stage: 'CLOSED', occurredOn: '2026-12-20', recordedAt: '2026-12-21T02:00:00Z', notes: 'Renovación terminada' },
        { ...base, type: 'RESOWING_CANCELED', recordId: 2, actorId: null, actorName: null, detail: 'Resiembra #2' },
        { ...base, type: 'PLAN_APPROVED', recordId: 9, recordedAt: '2026-11-02T14:00:00Z', detail: 'Plan #9', notes: 'Densidad revisada' },
      ],
    };
    await route.fulfill({ json: responses[path] ?? [] });
  });

  await page.goto('/#planting');
  await page.getByRole('tab', { name: 'Historial' }).click();
  await expect(page.getByRole('alert')).toBeVisible();
  isFailing = false;
  await page.getByRole('button', { name: 'Reintentar' }).click();

  const entries = page.getByRole('list', { name: 'Historial del ciclo' }).getByRole('listitem');
  await expect(entries).toHaveCount(3);
  await expect(entries.nth(0)).toContainText('Etapa registrada: Cerrado');
  await expect(entries.nth(0)).toContainText('Renovación terminada');
  await expect(entries.nth(0)).toContainText('20 de dic');
  await expect(entries.nth(1)).not.toContainText('Registrado:');
  await expect(entries.nth(2)).toContainText('Plan de siembra aprobado');
  await expect(entries.nth(2)).toContainText('Agrónoma QA');
  await expect(entries.nth(2)).toContainText('Densidad revisada');
  await page.screenshot({ path: test.info().outputPath('timeline.png') });
});

test('the demo history shows field work by date', async ({ page }) => {
  await page.goto('/#planting');
  await page.locator('.planting-reference-cycle-card').filter({ hasText: 'CICLO-2026-01' }).click();
  await page.getByRole('tab', { name: 'Historial' }).click();
  const history = page.getByRole('list', { name: 'Historial del ciclo' });
  await expect(history.getByText('Jornada de siembra')).toBeVisible();
  await expect(history.getByText('Control de establecimiento')).toBeVisible();
});
