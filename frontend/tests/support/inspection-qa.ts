import { expect, type Page } from '@playwright/test';
import { createQaFarm, signInAsNewQaUser } from './qa-account';
import { farmDay } from '../../src/lib/farm-business-date';

const api = '/api/v1';
export const qaVisitDay = (offset: number) => farmDay(new Date(Date.now() + offset * 86_400_000));

export async function prepareQaInspectionFarm(page: Page, name = 'Finca QA de focos') {
  await signInAsNewQaUser(page);
  await createQaFarm(page, name);
  const farms = await page.request.get(`${api}/farms`);
  await expect(farms).toBeOK();
  const [farm] = await farms.json() as { id: number }[];
  const csrf = await page.request.get(`${api}/auth/csrf`);
  await expect(csrf).toBeOK();
  const { headerName, token } = await csrf.json();
  async function create(resource: string, data: object) {
    const response = await page.request.post(`${api}/${resource}`, { data, headers: { [headerName]: token } });
    await expect(response).toBeOK();
    return await response.json() as { id: number };
  }
  const ring = [[-74.12, 10.49], [-74.10, 10.49], [-74.10, 10.51], [-74.12, 10.51], [-74.12, 10.49]];
  const polygon = { type: 'Polygon', coordinates: [ring] };
  const field = await create('fields', { farmId: farm.id, name: 'Campo QA focos', polygon, areaHa: 12 });
  const block = await create('blocks', { fieldId: field.id, code: 'Bloque QA focos', polygon, areaHa: 10 });
  const visit = {
    blockId: block.id, problemCode: 'WEEVILS', inspectedPlants: 20, affectedPlants: 2,
    affectedAreaHa: 0.1, symptoms: 'Daño observado en la visita QA', severityPercent: 5,
    severityMethod: 'Evaluación visual QA', nextVisit: qaVisitDay(5),
  };
  return { block, create, visit };
}
