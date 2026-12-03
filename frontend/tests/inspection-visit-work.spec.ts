import { randomUUID } from 'node:crypto';
import { readFile } from 'node:fs/promises';
import { expect, test, type Page } from '@playwright/test';
import { prepareQaInspectionFarm, qaVisitDay } from './support/inspection-qa';
import { farmDateTimeInput } from '../src/lib/farm-business-date';
import { demoInspections } from '../src/lib/inspections';

test.use({ timezoneId: 'America/Bogota' });

const today = () => farmDateTimeInput().slice(0, 10);
const openVisit = (page: Page, id: number) => page.getByRole('button', { name: `Ver inspección ${id}`, exact: true }).click();
const visitWork = (page: Page) => page.getByRole('region', { name: 'Visitas de vigilancia del foco' });
const rowFor = (page: Page, id: number) => page.getByRole('row').filter({ has: page.getByRole('button', { name: `Ver inspección ${id}`, exact: true }) });

async function assign(page: Page, person: string) {
  const work = visitWork(page);
  await work.getByRole('button', { name: 'Asignar visita', exact: true }).click();
  const form = work.getByRole('form', { name: 'Asignar visita', exact: true });
  await form.getByLabel('Responsable de la visita').selectOption({ label: person });
  await form.getByLabel('Fecha programada').fill(today());
  await form.getByLabel('Hora programada').fill('08:30');
  await form.getByRole('button', { name: 'Guardar asignación' }).click();
  await expect(form).toBeHidden();
  await expect(work).toContainText(person);
}

async function csrf(page: Page) {
  const response = await page.request.get('/api/v1/auth/csrf');
  await expect(response).toBeOK();
  const token = await response.json();
  return { [token.headerName]: token.token as string };
}

test('the named worker receives a private reminder and can open their reassigned visit from daily work', async ({ page, browser, baseURL, isMobile }) => {
  test.skip(process.env.AGRO_LIVE_TEST !== '1', 'Requiere PostGIS de QA.');
  test.setTimeout(100_000);
  const { create, visit } = await prepareQaInspectionFarm(page, 'Finca QA de visitas vencidas');
  const origin = await create('inspections', { ...visit, inspectedAt: `${qaVisitDay(-5)}T13:00:00Z`, nextVisit: qaVisitDay(-2) });
  const admin = await (await page.request.get('/api/v1/auth/me')).json();
  const workerContext = await browser.newContext({ baseURL, isMobile, viewport: page.viewportSize(), timezoneId: 'America/Bogota' });
  try {
    const worker = await workerContext.newPage();
    const person = 'Responsable de campo QA';
    const credentials = { email: `visita-${randomUUID()}@example.com`, password: randomUUID() };
    await expect(await worker.request.post('/api/v1/auth/register', { headers: await csrf(worker), data: { ...credentials, name: person } })).toBeOK();
    await expect(await page.request.put(`/api/v1/farms/${admin.memberships[0].farmId}/members`,
      { headers: await csrf(page), data: { email: credentials.email, role: 'WORKER' } })).toBeOK();
    await expect(await worker.request.post('/api/v1/auth/login', { headers: await csrf(worker), data: credentials })).toBeOK();
    await worker.addInitScript(() => sessionStorage.setItem('agrovision.live', 'true'));

    await page.goto('/#disease');
    await page.reload();
    await expect(rowFor(page, origin.id)).toContainText('Visita vencida');
    await openVisit(page, origin.id);
    const work = visitWork(page);
    await work.getByRole('button', { name: 'Enviar recordatorio', exact: true }).click();
    const reminder = work.getByRole('form', { name: 'Enviar recordatorio', exact: true });
    await reminder.getByLabel('Destinatario del recordatorio').selectOption({ label: person });
    const message = 'Revisar el foco del bloque norte.';
    await reminder.getByLabel('Mensaje del recordatorio').fill(message);
    await reminder.getByRole('button', { name: 'Confirmar recordatorio' }).click();
    await expect(reminder).toBeHidden();
    await worker.goto('/#tasks');
    await expect(worker.locator('.environment-bar')).toContainText('Conectado a tu finca');
    await worker.getByRole('button', { name: 'Ver notificaciones' }).click();
    const inbox = worker.getByRole('region', { name: 'Recordatorios de visitas' });
    await expect(inbox).toContainText(message);
    await inbox.getByRole('button', { name: `Abrir visita #${origin.id}`, exact: true }).click();
    await expect(visitWork(worker)).toBeVisible();
    await expect(visitWork(worker).getByRole('button', { name: 'Asignar visita' })).toHaveCount(0);
    const inboxPath = `/api/v1/farms/${admin.memberships[0].farmId}/inspection-visit-reminders`;
    expect(await (await worker.request.get(inboxPath)).json()).toEqual([expect.objectContaining({
      inspectionId: origin.id, active: false, readAt: expect.any(String),
    })]);
    expect(await (await page.request.get(inboxPath)).json()).toEqual([]);

    await assign(page, admin.user.name);
    await work.getByRole('button', { name: 'Reprogramar visita', exact: true }).click();
    const change = work.getByRole('form', { name: 'Reprogramar visita', exact: true });
    await change.getByLabel('Responsable de la visita').selectOption({ label: person });
    const scheduledDay = qaVisitDay(2);
    await change.getByLabel('Fecha programada').fill(scheduledDay);
    await change.getByLabel('Hora programada').fill('10:00');
    await change.getByLabel('Motivo de reprogramación').fill('Cambio de turno de campo.');
    await change.getByRole('button', { name: 'Guardar reprogramación' }).click();
    await expect(change).toBeHidden();
    await expect(work.getByRole('list', { name: 'Historial de la visita' })).toContainText('Cambio de turno');
    await page.reload();
    await expect(rowFor(page, origin.id)).not.toContainText('Visita vencida');
    await expect(rowFor(page, origin.id).locator('time')).toHaveAttribute('datetime', scheduledDay);
    const downloading = page.waitForEvent('download');
    await page.getByRole('button', { name: 'Exportar inspecciones CSV' }).click();
    const download = await downloading;
    const downloadedCsv = await readFile((await download.path())!, 'utf8');
    expect(downloadedCsv).toContain(`"${scheduledDay}"`);
    await worker.goto('/#tasks');
    await worker.reload();
    const assignedTask = worker.locator('.task-card').filter({ hasText: person });
    const workDay = worker.getByLabel(isMobile ? 'Fecha de trabajo en móvil' : 'Fecha de trabajo', { exact: true });
    await expect(workDay).toBeVisible();
    await expect(assignedTask).toHaveCount(0);
    await workDay.fill(scheduledDay);
    await assignedTask.click();
    await worker.getByRole('dialog').getByRole('button', { name: `Abrir visita #${origin.id}` }).click();
    await expect(visitWork(worker)).toContainText(person);
    const next = await create('inspections', { ...visit, parentInspectionId: origin.id, inspectedAt: `${qaVisitDay(-1)}T13:00:00Z` });
    await page.reload();
    await openVisit(page, origin.id);
    await expect(work.getByRole('button', { name: `Ver seguimiento #${next.id}`, exact: true })).toBeVisible();
    const tasks = await (await worker.request.get('/api/v1/tasks')).json();
    expect(tasks).toEqual([expect.objectContaining({ inspectionId: origin.id, followupInspectionId: next.id, status: 'review' })]);
  } finally { await workerContext.close(); }
});

test('demo persists the effective visit date and the assignment when reopened from daily work', async ({ page }) => {
  const visits = demoInspections().map(visit => visit.id === 1 ? { ...visit, nextVisit: qaVisitDay(-2),
    inspectedAt: `${qaVisitDay(-4)}T13:00:00Z` } : visit);
  await page.addInitScript(records => {
    if (!localStorage.getItem('agrovision.inspections.v1')) localStorage.setItem('agrovision.inspections.v1', JSON.stringify(records));
  }, visits);
  await page.goto('/#disease');
  await expect(rowFor(page, 1)).toContainText('Visita vencida');
  await openVisit(page, 1);
  await assign(page, 'Daniel Contreras');
  await page.reload();
  await expect(rowFor(page, 1).locator('time')).toHaveAttribute('datetime', today());
  await expect(rowFor(page, 1)).not.toContainText('Visita vencida');
  await page.goto('/#tasks');
  const task = page.locator('.task-card').filter({ hasText: 'Visita sanitaria #1' }).filter({ hasText: 'Daniel Contreras' });
  await task.click();
  await page.getByRole('dialog').getByRole('button', { name: 'Abrir visita #1', exact: true }).click();
  await expect(visitWork(page)).toContainText('Daniel Contreras');
});
