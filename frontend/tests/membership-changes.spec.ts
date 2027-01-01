import { expect, test, type Page } from '@playwright/test';
import { mockEventHistory } from './support/event-history';

const change = (id: number, userName: string, previousRole: string | null, role: string, action = 'ASSIGN') =>
  ({ id, userId: id, userName, action, previousRole, role, changedByName: 'Andrea', changedAt: '2026-11-26T02:30:00Z' });

async function openTeam(page: Page, role: string, changes: (beforeId: string | null) => { status?: number; json: unknown }) {
  await page.addInitScript(() => sessionStorage.setItem('agrovision.live', 'true'));
  await page.route('**/api/v1/**', async route => {
    const url = new URL(route.request().url());
    if (url.pathname.endsWith('/auth/me')) {
      return route.fulfill({ json: { user: { id: 42, name: 'Andrea', email: 'admin@example.com' }, memberships: [{ farmId: 7, farmName: 'Finca de prueba', role }] } });
    }
    if (url.pathname.endsWith('/farms')) return route.fulfill({ json: [{ id: 7, name: 'Finca de prueba' }] });
    if (url.pathname.endsWith('/farms/7/members/changes')) return route.fulfill(changes(url.searchParams.get('beforeId')));
    return route.fulfill({ json: [] });
  });
  await mockEventHistory(page);
  await page.goto('/#settings');
  await page.getByRole('button', { name: 'Equipo y permisos' }).click();
}

test('an administrator sees who changed each permission and when', async ({ page }) => {
  await openTeam(page, 'ADMIN', beforeId => ({
    json: beforeId === '8'
      ? { entries: [change(7, 'Rosa', null, 'WORKER'), change(6, 'Mario', 'WORKER', 'WORKER', 'REVOKE')], nextBeforeId: null }
      : { entries: [change(9, 'Elena', 'WORKER', 'SUPERVISOR'), change(8, 'Luis', 'ADMIN', 'AGRONOMIST')], nextBeforeId: 8 },
  }));
  await page.getByRole('button', { name: 'Ver historial' }).click();
  const elena = page.getByRole('row').filter({ hasText: 'Elena' });
  await expect(elena).toContainText('Trabajador → Supervisor');
  await expect(elena).toContainText('Andrea');
  // 02:30 UTC is still the previous evening in Colombia.
  await expect(elena).toContainText('25/11/2026, 9:30');
  await page.getByRole('button', { name: 'Cargar cambios anteriores' }).click();
  await expect(page.getByRole('row').filter({ hasText: 'Rosa' })).toContainText('Recibió acceso como Trabajador');
  await expect(page.getByRole('row').filter({ hasText: 'Mario' })).toContainText('Acceso revocado');
  await expect(elena).toBeVisible();
  await expect(page.getByRole('button', { name: 'Cargar cambios anteriores' })).toHaveCount(0);
});

test('the permission history can be requested again after a failure', async ({ page }) => {
  let available = false;
  await openTeam(page, 'ADMIN', () => available ? { json: { entries: [], nextBeforeId: null } } : { status: 503, json: {} });
  await page.getByRole('button', { name: 'Ver historial' }).click();
  await expect(page.getByRole('alert')).toContainText('No se pudo consultar el historial de permisos.');
  available = true;
  await page.getByRole('button', { name: 'Reintentar historial' }).click();
  await expect(page.getByText('Aún no hay cambios registrados.')).toBeVisible();
});

test('a supervisor sees the team without the permission history', async ({ page }) => {
  await openTeam(page, 'SUPERVISOR', () => ({ status: 403, json: {} }));
  await expect(page.getByRole('heading', { name: 'Las personas de tu finca' })).toBeVisible();
  await expect(page.getByRole('button', { name: 'Ver historial' })).toHaveCount(0);
});
