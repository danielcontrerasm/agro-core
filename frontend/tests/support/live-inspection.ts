import type { Page } from '@playwright/test';

/** Serves one connected inspection. `handleWrite` answers the requests that change it. */
export async function mockLiveInspection(page: Page, handleWrite: (path: string, payload: unknown) => { status: number; body: unknown } | undefined) {
  const farm = { id: 1, name: 'Finca QA' };
  const field = { id: 1, name: 'Norte', farm };
  const state = {
    inspection: {
      id: 7, farmId: 1, blockId: 1, rowId: null, problemCode: 'MOKO', problemName: 'Moko', inspectedAt: '2026-03-09T15:00:00Z',
      inspectedPlants: 20, affectedPlants: 5, affectedAreaHa: .5, incidencePercent: 25, symptoms: 'Marchitez en revisión.',
      severityPercent: 10, severityMethod: 'Evaluación visual', assessmentStatus: 'SUSPECTED', resolved: false,
      nextVisit: '2026-03-20', effectiveNextVisit: '2026-03-20', createdByUserId: 1, inspectorName: 'Inspectora QA', version: 0,
    } as Record<string, unknown>,
  };
  await page.addInitScript(() => sessionStorage.setItem('agrovision.live', 'true'));
  await page.route('**/api/v1/**', async route => {
    const request = route.request();
    const path = new URL(request.url()).pathname.replace('/api/v1', '');
    let status = 200;
    let body: unknown = [];
    if (path === '/auth/me') body = { user: { id: 1, name: 'Inspectora QA', email: 'qa@example.com' }, memberships: [{ farmId: 1, farmName: farm.name, role: 'ADMIN' }] };
    if (path === '/auth/csrf') body = { token: 'qa', headerName: 'X-CSRF-TOKEN' };
    if (path === '/farms') body = [farm];
    if (path === '/fields') body = [field];
    if (path === '/blocks') body = [{ id: 1, code: 'A', field, crop: 'banana' }];
    if (path === '/phytosanitary-problems') body = [{ code: 'MOKO', name: 'Moko', category: 'DISEASE', active: true }];
    if (path === '/inspections') body = [state.inspection];
    if (path === '/inspections/7') body = state.inspection;
    if (path === '/inspections/7/focus') body = { focusId: 7, revisions: [] };
    if (path === '/inspections/7/visit-work') {
      body = { inspectionId: 7, focusId: 7, dueDate: '2026-03-20', effectiveDueDate: '2026-03-20', pending: false, overdue: false, version: 0, events: [] };
    }
    if (request.method() !== 'GET') {
      const written = handleWrite(path, request.postDataJSON());
      if (written) ({ status, body } = written);
    }
    await route.fulfill({ status, contentType: 'application/json', body: JSON.stringify(body) });
  });
  return state;
}
