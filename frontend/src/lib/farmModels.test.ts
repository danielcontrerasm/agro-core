import test from 'node:test';
import assert from 'node:assert/strict';
import { buildHarvestAlerts, buildMoistureAlerts, prioritizeSigatoka } from './farmModels.ts';
import { findHarvestSeries, type HarvestForecast } from './production.ts';
import type { Inspection } from './inspections.ts';
import type { MonitoringPlanSettings } from './inspection-monitoring.ts';
import type { IrrigationSector } from './irrigation.ts';

const forecast = (quantity: number, overrides: Partial<HarvestForecast['weeks'][number]> = {}): HarvestForecast => ({
  farmId: 1, crop: 'Banano', yieldUnit: 'kg', historyThrough: '2026-12-27', consecutiveWeeks: 20, requiredWeeks: 4, recentWeeklyAverage: 1000,
  weeks: [0, 1].map(() => ({ weekStart: '2027-01-04', weekEnd: '2027-01-10', quantity, method: 'KNN', mae: 50, validationWeeks: 8, ...overrides })),
});

test('buildHarvestAlerts announces a drop or a rise beyond the usual error', () => {
  const [drop] = buildHarvestAlerts([forecast(750)]);
  assert.match(drop.title, /^Menos cosecha de banano/);
  assert.match(drop.detail, /25 % menos/);
  assert.equal(drop.prediction, true);
  assert.match(buildHarvestAlerts([forecast(1200)])[0].title, /^Más cosecha/);
});

test('buildHarvestAlerts stays silent without enough evidence', () => {
  const noAverage = { ...forecast(500), recentWeeklyAverage: null };
  const silent = [forecast(920), forecast(700, { mae: 300 }), forecast(500, { mae: null, validationWeeks: 0 }),
    forecast(500, { validationWeeks: 7 }), noAverage, { ...forecast(500), weeks: [] }];
  assert.deepEqual(buildHarvestAlerts(silent), []);
});

test('buildMoistureAlerts only announces a crossing that was not measured yet', () => {
  const sector = { id: 3, blockId: 2, name: 'Goteo', lowerBound: 22, latest: { recordedAt: '2026-12-30T10:00:00Z' } } as IrrigationSector;
  const estimate = (moisture: number, predicted: number, target = sector) => ({ sector: target, moisture, soilTemp: 30, predicted });
  const alerts = buildMoistureAlerts([estimate(22.1, 21.9), estimate(21, 20.9), estimate(23, 22.9), estimate(22.1, 21.95), estimate(22.1, 21.9, { ...sector, lowerBound: undefined })], id => `B${id}`);
  assert.deepEqual(alerts.map(alert => [alert.id, alert.blockCode]), [['moisture-forecast-3', 'B2']]);
});

test('prioritizeSigatoka orders by margin with the latest valid visit of each active plan', () => {
  const plan = (blockId: number, overrides: Partial<MonitoringPlanSettings> = {}) => ({ id: blockId, farmId: 1, blockId, problemCode: 'SIGATOKA',
    active: true, incidenceThresholdPercent: 15, ...overrides } as MonitoringPlanSettings);
  const visit = (id: number, blockId: number, incidencePercent: number, overrides: Partial<Inspection> = {}) => ({ id, blockId, incidencePercent,
    problemCode: 'SIGATOKA', inspectedAt: `2026-12-${10 + id}T10:00:00Z`, assessmentStatus: 'CONFIRMED', ...overrides } as Inspection);
  const result = prioritizeSigatoka([plan(1), plan(2), plan(3, { active: false }), plan(4, { incidenceThresholdPercent: null }), plan(5)], [
    visit(1, 1, 40), visit(2, 1, 10), visit(3, 2, 22), visit(4, 2, 90, { canceledAt: '2026-12-20T00:00:00Z' }), visit(5, 3, 50), visit(6, 4, 50)]);
  assert.deepEqual(result.map(block => [block.blockId, block.margin]), [[2, 7], [1, -5]]);
});

test('findHarvestSeries joins the names of a crop and ignores the ones without a model', () => {
  assert.deepEqual(findHarvestSeries([{ crop: ' Banana ', yieldUnit: 'kg' }, { crop: 'banano', yieldUnit: 'kg' }, { crop: 'Plátano', yieldUnit: 'cajas' }, { crop: 'Cacao', yieldUnit: 'kg' }]),
    [{ crop: 'Banano', yieldUnit: 'kg' }, { crop: 'Plátano', yieldUnit: 'cajas' }]);
});
