import { expect, test } from '@playwright/test';
import { mockEventHistory } from './support/event-history';

test('a signed-in person changes the password and the next write uses a new CSRF token', async ({ page }) => {
  const sent: unknown[] = [];
  let token = 'before';
  const tokens: string[] = [];
  await page.addInitScript(() => sessionStorage.setItem('agrovision.live', 'true'));
  await page.route('**/api/v1/**', async route => {
    const path = new URL(route.request().url()).pathname;
    if (path.endsWith('/auth/me')) {
      return route.fulfill({ json: { user: { id: 42, name: 'Andrea', email: 'persona@example.com' }, memberships: [{ farmId: 7, farmName: 'Finca de prueba', role: 'WORKER' }] } });
    }
    if (path.endsWith('/auth/csrf')) return route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', token } });
    if (path.endsWith('/auth/password')) {
      const payload = route.request().postDataJSON();
      sent.push(payload); tokens.push(route.request().headers()['x-csrf-token']);
      if (payload.currentPassword !== 'old-password-123') return route.fulfill({ status: 400, json: { detail: 'La contraseña actual no es correcta' } });
      token = 'after';
      return route.fulfill({ status: 204 });
    }
    if (path.endsWith('/farms')) return route.fulfill({ json: [{ id: 7, name: 'Finca de prueba' }] });
    return route.fulfill({ json: [] });
  });
  await mockEventHistory(page);
  await page.goto('/#settings');

  const current = page.getByLabel('Contraseña actual');
  const replacement = page.getByLabel('Contraseña nueva', { exact: true });
  const confirmation = page.getByLabel('Repite la contraseña nueva');
  const save = page.getByRole('button', { name: 'Cambiar contraseña' });
  await current.fill('wrong-password-1');
  await replacement.fill('new-password-456');
  await confirmation.fill('new-password-457');
  await save.click();
  await expect(page.getByRole('alert')).toContainText('La confirmación no coincide');
  expect(sent).toEqual([]);

  await confirmation.fill('new-password-456');
  await save.click();
  await expect(page.getByRole('alert')).toContainText('La contraseña actual no es correcta');
  await current.fill('old-password-123');
  await save.click();
  await expect(page.getByRole('status')).toContainText('Contraseña actualizada');
  await expect(current).toHaveValue('');
  expect(sent.at(-1)).toEqual({ currentPassword: 'old-password-123', newPassword: 'new-password-456' });

  await current.fill('wrong-password-1');
  await replacement.fill('new-password-789');
  await confirmation.fill('new-password-789');
  await save.click();
  await expect(page.getByRole('alert')).toContainText('La contraseña actual no es correcta');
  expect(tokens).toEqual(['before', 'before', 'after']);
});
