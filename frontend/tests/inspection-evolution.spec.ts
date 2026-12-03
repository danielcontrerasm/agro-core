import { randomUUID } from 'node:crypto';
import { expect, test, type Page } from '@playwright/test';
import { demoInspections } from '../src/lib/inspections';
import { prepareQaInspectionFarm, qaVisitDay } from './support/inspection-qa';

const visitAt = (offset: number) => `${qaVisitDay(offset)}T15:00:00Z`;

async function openEvolution(page: Page, visitId: number) {
  await page.getByRole('button', { name: `Ver inspección ${visitId}`, exact: true }).click();
  await page.getByRole('button', { name: 'Comparar evolución del foco', exact: true }).click();
  const evolution = page.getByRole('region', { name: 'Evolución del foco', exact: true });
  const table = evolution.getByRole('table', { name: 'Visitas del foco' });
  await expect(table).toBeVisible();
  return {
    evolution, table,
    measurement: evolution.getByRole('combobox', { name: 'Medición de la gráfica' }),
    series: evolution.getByRole('list', { name: 'Observaciones de la gráfica' }),
  };
}

test('demo compares the complete focus from a later visit and separates severity methods', async ({ page }) => {
  const root = { ...demoInspections()[0], id: 11, inspectedAt: visitAt(-7), affectedAreaHa: null, severityMethod: 'Escala A' };
  const child = { ...root, id: 12, inspectedAt: visitAt(-5), parentInspectionId: 11, severityMethod: 'Escala B' };
  const canceled = { ...root, id: 13, inspectedAt: visitAt(-4), parentInspectionId: 11, canceledAt: visitAt(-1) };
  const last = { ...child, id: 14, inspectedAt: visitAt(-2), parentInspectionId: 12, severityMethod: 'Escala A', affectedAreaHa: 0 };
  const other = { ...root, id: 15, inspectedAt: visitAt(-6) };
  await page.addInitScript(visits => {
    localStorage.setItem('agrovision.inspections.v1', JSON.stringify(visits));
  }, [last, other, canceled, root, child]);
  await page.goto('/#disease');
  const { table, measurement, series } = await openEvolution(page, last.id);

  const visits = table.getByRole('row').filter({ hasText: /Visita #/ });
  await expect(visits).toHaveText([/Visita #11/, /Visita #12/, /Visita #13/, /Visita #14/]);
  await expect(visits.nth(2)).toContainText(/anulad/i);
  await measurement.selectOption({ label: 'Incidencia por plantas (%)' });
  await expect(series.getByRole('listitem')).toHaveText([/Visita #11/, /Visita #12/, /Visita #14/]);
  await measurement.selectOption({ label: 'Severidad (%) · Escala A' });
  await expect(series.getByRole('listitem')).toHaveText([/Visita #11/, /Visita #14/]);
  await measurement.selectOption({ label: 'Severidad (%) · Escala B' });
  await expect(series.getByRole('listitem')).toHaveText([/Visita #12/]);
  await measurement.selectOption({ label: 'Área afectada (ha)' });
  await expect(series.getByRole('listitem').filter({ hasText: 'Visita #11' })).toContainText('Sin dato');
  await expect(series.getByRole('listitem').filter({ hasText: 'Visita #14' })).toContainText(/\b0\s*ha\b/);
});

test('connected focus comparison links the sample and intervention to the visit that recorded them', async ({ page }) => {
  test.skip(process.env.AGRO_LIVE_TEST !== '1', 'Requiere el backend con PostGIS de QA.');
  test.setTimeout(90_000);
  const { create, visit } = await prepareQaInspectionFarm(page, 'Finca QA de evolución de focos');
  const root = await create('inspections', { ...visit, inspectedAt: visitAt(-5), affectedPlants: 6 });
  const other = await create('inspections', { ...visit, inspectedAt: visitAt(-4) });
  const followup = await create('inspections', {
    ...visit, inspectedAt: visitAt(-2), parentInspectionId: root.id, affectedPlants: 1, severityMethod: 'Escala foliar QA',
  });
  const description = 'Intervención de seguimiento QA';
  const reference = 'Muestra del foco QA';
  await create(`inspections/${root.id}/focus/samples`, {
    reference, matrix: 'Hoja', origin: 'Bloque QA', collectedAt: visitAt(-4), collectedBy: 'Equipo QA', requestId: randomUUID(),
  });
  await create(`inspections/${followup.id}/treatments`, { occurredAt: visitAt(-1), description });
  await page.goto('/#disease');
  await page.reload();
  const { table } = await openEvolution(page, followup.id);
  const visits = table.getByRole('row').filter({ hasText: /Visita #/ });
  await expect(visits).toHaveCount(2);
  await expect(visits.nth(0)).toContainText(`Visita #${root.id}`);
  await expect(visits.nth(0)).toContainText(reference);
  await expect(visits.nth(0)).toContainText(/30\s*%/);
  await expect(visits.nth(1)).toContainText(`Visita #${followup.id}`);
  await expect(visits.nth(1)).toContainText(description);
  await expect(visits.nth(1)).toContainText(/5\s*%/);
  await expect(table).not.toContainText(new RegExp(`Visita #${other.id}\\b`));
});

test('the health map retains the confirmed focus when a second focus at the same location is dismissed', async ({ page }) => {
  const active = { ...demoInspections()[0], id: 31, inspectedAt: visitAt(-3), assessmentStatus: 'CONFIRMED' };
  const discarded = { ...active, id: 32, inspectedAt: visitAt(-1), assessmentStatus: 'DISCARDED' };
  await page.addInitScript(records => localStorage.setItem('agrovision.inspections.v1', JSON.stringify(records)), [active, discarded]);
  await page.goto('/#disease');
  const findings = page.locator('.inspection-kpi').filter({ hasText: 'Hallazgos abiertos' });
  await expect(findings.locator('strong')).toHaveText('1');
  await page.goto('/#maps');
  await page.getByRole('button', { name: 'Salud del cultivo', exact: true }).click();
  await page.getByRole('button', { name: 'Cerrar capas', exact: true }).click();
  await page.getByRole('button', { name: 'Seleccionar Bloque A', exact: true }).click();
  await expect(page.locator('.map-popup')).toContainText('Hallazgos activos');
});
