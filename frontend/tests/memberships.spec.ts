import { expect, test } from '@playwright/test';
import { mockEventHistory } from './support/event-history';

for (const outcome of ['confirmed', 'lost'] as const) {
  test(`team retries only the list after a ${outcome} membership response`, async ({ page }) => {
    const farm = { id: 7, name: 'Finca de prueba' };
    const user = { id: 42, name: 'Andrea', email: 'admin@example.com' };
    const member = { userId: 43, name: 'Elena', email: 'elena@example.com', role: 'WORKER' };
    const requests: string[] = [];
    let listUnavailable = false;
    await page.addInitScript(() => sessionStorage.setItem('agrovision.live', 'true'));
    await page.route('**/api/v1/**', async route => {
      const path = new URL(route.request().url()).pathname;
      if (path.endsWith('/auth/me')) {
        return route.fulfill({ json: { user, memberships: [{ farmId: farm.id, farmName: farm.name, role: 'ADMIN' }] } });
      }
      if (path.endsWith('/auth/csrf')) return route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', token: 'test' } });
      if (path.endsWith('/farms')) return route.fulfill({ json: [farm] });
      if (path.endsWith('/farms/7/members')) {
        requests.push(route.request().method());
        if (route.request().method() === 'PUT') {
          expect(route.request().postDataJSON()).toEqual({ email: member.email, role: member.role });
          listUnavailable = true;
          return outcome === 'lost' ? route.abort('connectionreset') : route.fulfill({ json: member });
        }
        if (listUnavailable) return route.fulfill({ status: 503, json: {} });
        return route.fulfill({ json: requests.includes('PUT') ? [member] : [] });
      }
      return route.fulfill({ json: [] });
    });
    await mockEventHistory(page);

    await page.goto('/#settings');
    await page.getByRole('button', { name: 'Equipo y permisos' }).click();
    const assign = page.getByRole('button', { name: 'Asignar miembro' });
    await assign.click();
    const dialog = page.getByRole('dialog');
    await dialog.getByLabel('Correo electrónico').fill(member.email);
    await dialog.getByRole('button', { name: 'Guardar acceso' }).click();

    await expect(dialog).toHaveCount(0);
    await expect(page.getByRole('status')).toContainText(outcome === 'confirmed'
      ? 'Permisos de la finca actualizados.' : 'No se pudo confirmar el cambio');
    const retry = page.getByRole('button', { name: 'Reintentar consulta del equipo' });
    await expect(retry).toBeVisible();
    await expect(assign).toBeDisabled();
    listUnavailable = false;
    await retry.click();
    await expect(page.getByRole('row').filter({ hasText: member.email })).toContainText('Trabajador');
    await expect(assign).toBeEnabled();
    expect(requests).toEqual(['GET', 'PUT', 'GET', 'GET']);
  });
}
