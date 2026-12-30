import { expect, type Page } from '@playwright/test';
import { localDate } from '../../src/lib/domain';
import { createQaFarm, signInAsNewQaUser } from './qa-account';

export async function preparePlantingPlan(page: Page) {
  await signInAsNewQaUser(page);
  await createQaFarm(page, 'Finca QA de siembra');
  const farmId = Number(await page.getByLabel('Seleccionar finca').inputValue());
  const profile = await page.request.get('/api/v1/auth/me');
  await expect(profile).toBeOK();
  const { user } = await profile.json();
  const csrf = await page.request.get('/api/v1/auth/csrf');
  await expect(csrf).toBeOK();
  const { headerName, token } = await csrf.json();
  async function create(resource: string, data: object) {
    const response = await page.request.post('/api/v1/' + resource, { data, headers: { [headerName]: token } });
    await expect(response).toBeOK();
    return await response.json() as { id: number; version: number };
  }

  const polygon = { coordinates: [[[-74.12, 10.49], [-74.10, 10.49], [-74.10, 10.51], [-74.12, 10.51], [-74.12, 10.49]]] };
  const field = await create('fields', { farmId, name: 'Campo de prueba', polygon, areaHa: 10 });
  const block = await create('blocks', { fieldId: field.id, code: 'SIE-QA', polygon, areaHa: 5 });
  const today = localDate();
  const crop = { crop: 'Plátano', variety: 'Hartón' };
  const cycle = await create('planting/cycles', { ...crop, blockId: block.id, code: 'SIE-1000',
    plannedPlantingFrom: today, plannedPlantingTo: today });
  const sitePath = 'planting/cycles/' + cycle.id + '/site-assessment';
  const assessment = await create(sitePath, { previousUse: 'Descanso', drainage: 'Funcional', floodingRisk: 'Bajo' });
  await create(sitePath + '/approve', { version: assessment.version, reason: 'Terreno verificado' });
  const lot = await create('planting/material-lots', { ...crop, farmId, cycleId: cycle.id, materialType: 'IN_VITRO',
    supplier: 'Vivero QA', sourceReference: 'REM-1000', quantityReceived: 1000, healthInspection: 'Revisado' });
  await create('planting/material-lots/' + lot.id + '/decision', { version: lot.version, status: 'ACCEPTED',
    quantityAccepted: 1000, quantityRejected: 0, reason: 'Recepción conforme' });
  const plan = await create('planting/plans', { cycleId: cycle.id, materialLotId: lot.id, plannedAreaHa: 1,
    plantingSystem: 'Rectangular', rowSpacingM: 4, plantSpacingM: 2.5, targetDensityHa: 1000, targetPlants: 1000,
    windowFrom: today, windowTo: today, responsibleId: user.id, technicalBasis: 'Población del bloque de prueba' });
  return { farmId, fieldId: field.id, polygon, blockId: block.id, cycleId: cycle.id, planId: plan.id, create, headers: { [headerName]: token } };
}
