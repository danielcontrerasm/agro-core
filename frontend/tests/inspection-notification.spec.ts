import { expect, test, type Locator, type Page } from '@playwright/test';
import { prepareQaInspectionFarm, qaVisitDay } from './support/inspection-qa';

const authority = 'Oficina de sanidad QA';
const reason = 'Evaluar los hallazgos observados en la visita de campo.';
const filingNumber = 'QA-2026-000037';

async function openNotices(page: Page, visitId: number) {
  await page.getByRole('button', { name: `Ver inspección ${visitId}`, exact: true }).click();
  return page.getByRole('region', { name: 'Notificación formal del foco', exact: true });
}

async function prepareDraft(notices: Locator, evidenceKey?: string) {
  await notices.getByRole('button', { name: 'Preparar aviso', exact: true }).click();
  const draft = notices.getByRole('form', { name: 'Preparar aviso', exact: true });
  await draft.getByLabel('Motivo del aviso').fill(reason);
  await draft.getByLabel('Autoridad destinataria').fill(authority);
  await draft.getByLabel('Protocolo', { exact: true }).fill('Sanidad QA');
  await draft.getByLabel('Versión del protocolo').fill('2.1');
  if (evidenceKey) await draft.getByRole('checkbox', { name: new RegExp(evidenceKey) }).check();
  await draft.getByRole('button', { name: 'Guardar borrador' }).click();
  await expect(draft).toBeHidden();
  await expect(notices).toContainText(authority);
  await expect(notices).toContainText('Borrador');
}

async function openAction(notices: Locator, name: string) {
  await notices.getByRole('button', { name, exact: true }).click();
  return notices.getByRole('form', { name, exact: true });
}

async function saveAction(form: Locator) {
  await form.getByRole('button', { name: 'Guardar actuación', exact: true }).click();
  await expect(form).toBeHidden();
}

test('a focus notice keeps its evidence and audit history from evaluation to a later filing number', async ({ page }) => {
  test.skip(process.env.AGRO_LIVE_TEST !== '1', 'Requiere PostGIS de QA.');
  test.setTimeout(90_000);
  const { visit, create } = await prepareQaInspectionFarm(page, 'Finca QA de notificaciones');
  const origin = await create('inspections', { ...visit, inspectedAt: `${qaVisitDay(-2)}T13:00:00Z` });
  const next = await create('inspections', { ...visit, parentInspectionId: origin.id, inspectedAt: `${qaVisitDay(-1)}T13:00:00Z` });
  const evidenceKey = 'observaciones-campo-qa.pdf';
  await create(`inspections/${origin.id}/evidence`, { kind: 'DOCUMENT', s3Key: evidenceKey, contentType: 'application/pdf' });
  await page.goto('/#disease');
  await page.reload();
  let notices = await openNotices(page, origin.id);
  await prepareDraft(notices, evidenceKey);
  await expect(notices.getByRole('button', { name: 'Registrar envío', exact: true })).toHaveCount(0);
  const review = await openAction(notices, 'Recomendar notificación');
  await review.getByLabel('Motivo de la evaluación').fill('La evidencia de campo justifica informar a la autoridad.');
  await saveAction(review);
  await expect(notices).toContainText('Recomendado');
  await page.getByRole('dialog').getByRole('button', { name: 'Cerrar', exact: true }).click();
  notices = await openNotices(page, next.id);
  await expect(notices).toContainText(evidenceKey);
  await saveAction(await openAction(notices, 'Autorizar aviso'));
  const dispatch = await openAction(notices, 'Registrar envío');
  await dispatch.getByLabel('Canal de envío').fill('Ventanilla electrónica de QA');
  await saveAction(dispatch);
  await expect(notices).toContainText('pendiente de radicado');
  await page.reload();
  notices = await openNotices(page, origin.id);
  const receipt = await openAction(notices, 'Registrar radicado');
  await receipt.getByLabel('Número de radicado').fill(filingNumber);
  await saveAction(receipt);
  await page.reload();
  notices = await openNotices(page, next.id);
  await expect(notices).toContainText(filingNumber);
  await expect(notices).toContainText('Ventanilla electrónica de QA');
  await expect(notices).toContainText('Con radicado');
  await expect(notices.getByRole('list', { name: 'Historial del aviso' }).getByRole('listitem')).toHaveCount(5);
  const diagnosis = await page.request.get(`/api/v1/inspections/${origin.id}`);
  await expect(diagnosis).toBeOK();
  expect(await diagnosis.json()).toMatchObject({ assessmentStatus: 'SUSPECTED', resolved: false });
});

test('a worker can prepare and consult a notice and a supervisor can dismiss it with a recorded reason', async ({ page }) => {
  await page.goto('/#settings');
  await page.getByRole('button', { name: 'Trabajador', exact: true }).click();
  await page.goto('/#disease');
  let notices = await openNotices(page, 1);
  await prepareDraft(notices);
  await expect(notices.getByRole('button', { name: 'Recomendar notificación' })).toHaveCount(0);
  await page.goto('/#settings');
  await page.getByRole('button', { name: 'Supervisor', exact: true }).click();
  await page.goto('/#disease');
  notices = await openNotices(page, 1);
  const dismissal = await openAction(notices, 'Descartar aviso');
  const rationale = 'La evaluación técnica concluyó que el aviso no procede.';
  await dismissal.getByLabel('Motivo de la evaluación').fill(rationale);
  await saveAction(dismissal);
  await page.reload();
  notices = await openNotices(page, 1);
  await expect(notices).toContainText('Descartado');
  await expect(notices).toContainText(rationale);
  await expect(notices.getByRole('button', { name: 'Registrar envío' })).toHaveCount(0);
});
