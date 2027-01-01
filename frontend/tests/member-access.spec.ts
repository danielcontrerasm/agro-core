import { expect, test } from '@playwright/test';
import { mockEventHistory } from './support/event-history';

test('an administrator suspends, restores and revokes a member after confirming', async ({ page }) => {
  const admin = { userId: 42, name: 'Andrea', email: 'admin@example.com', role: 'ADMIN', status: 'ACTIVE' };
  let worker: { userId: number; name: string; email: string; role: string; status: string } | null =
    { userId: 43, name: 'Elena', email: 'elena@example.com', role: 'WORKER', status: 'ACTIVE' };
  const actions: string[] = [];
  let answer: 'ok' | 'rejected' | 'lost' = 'ok';
  await page.addInitScript(() => sessionStorage.setItem('agrovision.live', 'true'));
  await page.route('**/api/v1/**', async route => {
    const url = new URL(route.request().url());
    if (url.pathname.endsWith('/auth/me')) {
      return route.fulfill({ json: { user: { id: 42, name: admin.name, email: admin.email }, memberships: [{ farmId: 7, farmName: 'Finca de prueba', role: 'ADMIN' }] } });
    }
    if (url.pathname.endsWith('/auth/csrf')) return route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', token: 'test' } });
    if (url.pathname.endsWith('/farms')) return route.fulfill({ json: [{ id: 7, name: 'Finca de prueba' }] });
    if (url.pathname.endsWith('/farms/7/members')) return route.fulfill({ json: [admin, ...(worker ? [worker] : [])] });
    const action = url.pathname.match(/\/farms\/7\/members\/43\/(\w+)$/)?.[1];
    if (action && worker) {
      if (answer === 'rejected') return route.fulfill({ status: 409, json: { detail: 'El acceso ya cambió' } });
      actions.push(action);
      const changed = { ...worker, status: { suspend: 'SUSPENDED', restore: 'ACTIVE', revoke: 'REVOKED' }[action]! };
      worker = action === 'revoke' ? null : changed;
      return answer === 'lost' ? route.abort('connectionreset') : route.fulfill({ json: changed });
    }
    return route.fulfill({ json: [] });
  });
  await mockEventHistory(page);
  await page.goto('/#settings');
  await page.getByRole('button', { name: 'Equipo y permisos' }).click();

  const elena = page.getByRole('row').filter({ hasText: 'Elena' });
  const dialog = page.getByRole('dialog');
  await expect(elena).toBeVisible();
  await expect(page.getByRole('button', { name: /acceso de Andrea/ })).toHaveCount(0);

  await elena.getByRole('button', { name: 'Suspender acceso de Elena' }).click();
  await expect(dialog).toContainText('sus tareas pendientes siguen a su nombre');
  await expect(dialog).toContainText('Las tareas de riego y siembra ya generadas no admiten otro responsable');
  await dialog.getByRole('button', { name: 'Cancelar' }).click();
  expect(actions).toEqual([]);

  answer = 'rejected';
  await elena.getByRole('button', { name: 'Suspender acceso de Elena' }).click();
  await dialog.getByRole('button', { name: 'Suspender acceso' }).click();
  await expect(dialog.getByRole('alert')).toContainText('El acceso ya cambió');
  answer = 'ok';
  await dialog.getByRole('button', { name: 'Suspender acceso' }).click();
  await expect(elena).toContainText('Suspendido');

  await elena.getByRole('button', { name: 'Restaurar acceso de Elena' }).click();
  await dialog.getByRole('button', { name: 'Restaurar acceso' }).click();
  await expect(elena).not.toContainText('Suspendido');

  // The server applied the change, but its answer never arrived.
  answer = 'lost';
  await elena.getByRole('button', { name: 'Revocar acceso de Elena' }).click();
  await dialog.getByRole('button', { name: 'Revocar acceso' }).click();
  await expect(page.getByRole('status')).toContainText('No se pudo confirmar el cambio');
  await expect(elena).toHaveCount(0);
  expect(actions).toEqual(['suspend', 'restore', 'revoke']);
});
