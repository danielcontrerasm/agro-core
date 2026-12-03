import { readFile } from 'node:fs/promises';
import { expect, test, type Locator, type Page } from '@playwright/test';
import { prepareQaInspectionFarm, qaVisitDay } from './support/inspection-qa';
import { laboratoryPdf } from './support/fertilization-evidence-qa';

const soil = 'SUELO-QA-01';
const root = 'RAIZ-QA-02';

async function collect(samples: Locator, reference: string, matrix: string) {
  await samples.getByRole('button', { name: 'Registrar muestra', exact: true }).click();
  const form = samples.getByRole('form', { name: 'Toma de muestra' });
  await form.getByLabel('Referencia de la muestra').fill(reference);
  await form.getByLabel('Matriz de la muestra').fill(matrix);
  await form.getByLabel('Origen de la muestra').fill('Extremo norte del bloque QA');
  await form.getByLabel('Responsable de toma').fill('Inspector QA de campo');
  await form.getByLabel('Fecha y hora de toma (Colombia)').fill(`${qaVisitDay(-1)}T08:00`);
  await form.getByRole('button', { name: 'Guardar muestra' }).click();
  await expect(form).toBeHidden();
}

async function transfer(samples: Locator, type: string, time: string, recipient: string, notes: string) {
  await samples.getByRole('button', { name: 'Registrar movimiento de custodia' }).click();
  const form = samples.getByRole('form', { name: 'Movimiento de custodia' });
  await form.getByRole('combobox', { name: 'Tipo de movimiento' }).selectOption(type);
  await form.getByLabel('Quién recibe la muestra').fill(recipient);
  const occurredAt = form.getByLabel('Fecha y hora del movimiento (Colombia)');
  const save = form.getByRole('button', { name: 'Guardar movimiento' });
  await form.getByLabel('Incidencias u observaciones (opcional)').fill(notes);
  if (type === 'RECEIVED') {
    await occurredAt.fill(`${qaVisitDay(-1)}T08:30`);
    await save.click();
    await expect(form.getByRole('alert')).toContainText('entre el último registro de custodia y la hora actual');
  }
  await occurredAt.fill(`${qaVisitDay(-1)}T${time}`);
  await save.click();
  await expect(form).toBeHidden();
}

async function verifyChainAndReport(page: Page, originalId: number, followUpId: number) {
  const dialog = page.getByRole('dialog', { name: 'Detalle de inspección' });
  const samples = dialog.getByRole('region', { name: 'Muestras del foco', exact: true });
  const choose = samples.getByRole('combobox', { name: 'Muestra del foco', exact: true });
  const chain = samples.getByRole('list', { name: 'Cadena de custodia' });
  const results = samples.getByRole('region', { name: 'Resultados de la muestra' });
  const original = page.getByRole('button', { name: `Ver inspección ${originalId}`, exact: true });
  const followUp = page.getByRole('button', { name: `Ver inspección ${followUpId}`, exact: true });
  const close = dialog.getByRole('button', { name: 'Cerrar', exact: true });
  const startResult = results.getByRole('button', { name: 'Registrar resultado de la muestra' });

  await original.click();
  await collect(samples, soil, 'Suelo');
  await collect(samples, root, 'Raíz');
  await expect(choose.locator('option')).toHaveCount(2);
  await expect(startResult).toHaveCount(0);
  await transfer(samples, 'TRANSFERRED', '09:00', 'Responsable QA', 'Muestra sellada');
  await transfer(samples, 'DISPATCHED', '10:00', 'Transportista QA', 'Envío documentado');
  await close.click();

  await followUp.click();
  await choose.selectOption({ label: `${root} · Raíz` });
  await expect(chain.getByRole('listitem')).toHaveCount(3);
  await transfer(samples, 'RECEIVED', '11:00', 'Laboratorio QA', 'Sello íntegro al recibir');
  await expect(chain.getByRole('listitem').last()).toContainText('Transportista QA');
  await expect(chain.getByRole('listitem').last()).toContainText(`Inspección #${followUpId}`);
  await expect(samples.getByRole('button', { name: 'Registrar movimiento de custodia' })).toHaveCount(0);
  await startResult.click();
  await results.getByLabel('Laboratorio', { exact: true }).fill('Laboratorio QA');
  await results.getByRole('combobox', { name: 'Resultado informado' }).selectOption('NOT_DETECTED');
  await results.getByRole('button', { name: 'Guardar resultado' }).click();

  const file = laboratoryPdf();
  const fileName = 'informe-raiz-qa.pdf';
  await results.getByLabel('Informe de laboratorio (PDF, máximo 10 MiB)').setInputFiles({
    name: fileName, mimeType: 'application/pdf', buffer: file,
  });
  await results.getByRole('button', { name: 'Adjuntar informe' }).click();
  await expect(results.getByRole('button', { name: 'Descargar informe' })).toBeVisible();
  await choose.selectOption({ label: `${soil} · Suelo` });
  await expect(chain.getByRole('listitem')).toHaveCount(1);
  await expect(results.getByRole('button', { name: 'Descargar informe' })).toHaveCount(0);
  await page.reload();
  await original.click();
  await choose.selectOption({ label: `${root} · Raíz` });
  await expect(chain.getByRole('listitem')).toHaveCount(4);
  await expect(chain).toContainText('Sello íntegro al recibir');
  await expect(results).toContainText(fileName);
  await dialog.getByRole('button', { name: 'Anular inspección', exact: true }).click();
  await dialog.getByLabel('Motivo de anulación').fill('Verificación QA de consulta histórica');
  await dialog.getByRole('button', { name: 'Confirmar anulación' }).click();
  await expect(dialog).toContainText('Anulada: Verificación QA');
  await expect(samples.getByRole('button', { name: 'Registrar muestra', exact: true })).toHaveCount(0);
  const downloading = page.waitForEvent('download');
  await results.getByRole('button', { name: 'Descargar informe' }).click();
  const download = await downloading;
  expect(download.suggestedFilename()).toBe(fileName);
  expect(await readFile((await download.path())!)).toEqual(file);
}

test('demo custody tracks two samples and retains the report across visits and annulment', async ({ page }) => {
  test.setTimeout(90_000);
  await page.goto('/#disease');
  await page.getByRole('button', { name: 'Ver inspección 1', exact: true }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByRole('button', { name: 'Registrar seguimiento', exact: true }).click();
  await dialog.getByLabel('Síntomas observados').fill('Seguimiento QA de custodia');
  await dialog.getByLabel('Método de evaluación').fill('Observación QA');
  await dialog.getByRole('button', { name: 'Guardar inspección', exact: true }).click();
  await expect(dialog).toBeHidden();
  await verifyChainAndReport(page, 1, 5);
});

test('connected custody shares samples, events and the original report across focus visits', async ({ page }) => {
  test.skip(process.env.AGRO_LIVE_TEST !== '1', 'Requiere el backend de QA con PostGIS.');
  test.setTimeout(90_000);
  const { create, visit } = await prepareQaInspectionFarm(page, 'Finca QA de custodia');
  const origin = await create('inspections', { ...visit, inspectedAt: `${qaVisitDay(-2)}T13:00:00Z` });
  const next = await create('inspections', { ...visit, parentInspectionId: origin.id, inspectedAt: `${qaVisitDay(-1)}T14:00:00Z` });
  await page.goto('/#disease');
  await page.reload();
  await verifyChainAndReport(page, origin.id, next.id);
});
