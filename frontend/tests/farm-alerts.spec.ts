import { expect, test } from '@playwright/test';

test('farm alerts show low moisture and deficits without downloading the irrigation history', async ({ page }) => {
  const farm = { id: 21, name: 'Finca de prueba' };
  const block = { id: 5, code: 'B5', crop: 'Banano', field: { id: 2, name: 'Norte', farm } };
  const sector = { id: 1, blockId: block.id, name: 'Goteo norte', condition: 'BELOW_RANGE', lowerBound: 22,
    latest: { id: 4, sectorId: 1, value: 18, recordedAt: '2026-12-30T14:00:00Z' } };
  const irrigationRequests: string[] = [];
  await page.clock.setFixedTime(new Date('2026-12-30T15:00:00Z'));
  await page.addInitScript(() => sessionStorage.setItem('agrovision.live', 'true'));
  await page.route('**/api/v1/**', async route => {
    const url = new URL(route.request().url());
    const path = url.pathname.slice('/api/v1'.length);
    if (path === '/irrigation') irrigationRequests.push(url.searchParams.get('include') ?? 'full');
    const responses: Record<string, unknown> = {
      '/auth/me': { user: { id: 1, name: 'QA', email: 'qa@example.com' },
        memberships: [{ farmId: farm.id, farmName: farm.name, role: 'SUPERVISOR' }] },
      '/farms': [farm], '/fields': [block.field], '/blocks': [block],
      '/fertilization': { analyses: [], plans: [] },
      '/analytics/map': { type: 'FeatureCollection', features: [] },
      '/irrigation': { sectors: [sector], waterBalances: [{ id: 8, sectorId: 1, balanceDate: '2026-12-29', rainfallMm: 0, deficitMm: 5 }] },
    };
    await route.fulfill({ json: responses[path] ?? [] });
  });

  await page.goto('/#insights');

  await expect(page.getByText('Humedad bajo el rango en Goteo norte')).toBeVisible();
  await expect(page.getByText('Déficit hídrico en Goteo norte')).toBeVisible();
  expect(new Set(irrigationRequests)).toEqual(new Set(['SECTORS,WATER_BALANCES']));
});
