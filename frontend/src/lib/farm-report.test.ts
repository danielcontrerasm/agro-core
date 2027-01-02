import test from 'node:test';
import assert from 'node:assert/strict';
import { change, demoFarmReport, demoFinanceReport, periodError, previousPeriod, type DemoRecords } from './farm-report.ts';
import { demoWaterUsageReport } from './analytics.ts';
import { farmDayRange } from './farm-business-date.ts';
import { formatQuantities, harvestDay, harvestQuantities } from './harvest-totals.ts';
import type { Inspection } from './inspections.ts';
import type { ProductionRecord } from './production.ts';
import type { Block, Task } from './types.ts';
import type { PreventiveAssignment } from './preventive.ts';
import { demoNutritionReport } from './input-reports.ts';
import type { FertilizationData } from './fertilization.ts';

const farm = { id: 1, name: 'Finca QA' };
const field = { id: 1, name: 'Campo QA', farm };
const blocks: Block[] = [{ id: 1, code: 'N', field, crop: 'banana', areaHa: 2 }, { id: 2, code: 'S', field, crop: 'banana', areaHa: 3 }];
const filters = { from: '2026-10-01', until: '2026-10-31', fieldId: 0, blockId: 0 };
const cut = (values: Partial<ProductionRecord>) => ({ id: 1, recordType: 'HARVEST', recordedAt: '2026-10-05T12:00:00Z',
  blockId: 1, harvestedQuantity: 0, yieldUnit: 'kg', qualityGrade: 'A', ...values }) as ProductionRecord;
const visit = (values: Partial<Inspection>) => ({ id: 1, farmId: 1, blockId: 1, problemCode: 'SIGATOKA', problemName: 'Sigatoka negra',
  inspectedAt: '2026-10-05T12:00:00Z', inspectedPlants: 10, affectedPlants: 1, severityPercent: 10, assessmentStatus: 'SUSPECTED',
  resolved: false, nextVisit: '2026-10-31', version: 0, ...values }) as Inspection;
const records = (values: Partial<DemoRecords>): DemoRecords => ({
  data: { farms: [farm], fields: [field], blocks, rows: [], events: [] }, harvests: [], inspections: [],
  problems: [{ code: 'SIGATOKA', name: 'Sigatoka negra', category: 'DISEASE', active: true }],
  irrigation: { sectors: [], measurements: [], plans: [], executions: [] }, tasks: [], prevention: [], ...values,
});

test('the previous period has the same days and invalid periods are explained', () => {
  assert.deepEqual(previousPeriod('2026-10-01', '2026-10-31'), { from: '2026-08-31', until: '2026-09-30' });
  assert.equal(periodError('2026-10-01', '2026-10-01'), '');
  assert.equal(periodError('2026-01-01', '2027-01-02'), '');
  assert.match(periodError('2026-01-01', '2027-01-03'), /366/);
  assert.match(periodError('2026-10-02', '2026-10-01'), /final/);
  assert.equal(change(50, 40), 25);
  assert.equal(change(50, -100), 150);
  assert.equal(change(50, 0), null);
});

test('the demo production converts weights like the server and counts structured harvests', () => {
  const report = demoFarmReport(records({ harvests: [
    cut({ actualHarvestDate: '2026-10-01', harvestedQuantity: 1, estimatedYield: 1.25, rejectedQuantity: 0.25, yieldUnit: 't' }),
    cut({ actualHarvestDate: '2026-10-31', blockId: 2, harvestedQuantity: 500, estimatedYield: 1000 }),
    cut({ actualHarvestDate: '2026-10-12', blockId: undefined, fieldId: 1, harvestedQuantity: 100 }),
    cut({ actualHarvestDate: '2026-10-10', harvestedQuantity: 20, yieldUnit: 'cajas' }),
    cut({ actualHarvestDate: '2026-11-01', harvestedQuantity: 9000 }),
  ] }), filters);
  const [weight, boxes] = report.production.units;
  assert.deepEqual([weight.unit, boxes.unit], ['kg', 'cajas']);
  assert.equal(weight.current.harvested, 1600);
  assert.equal(weight.current.yieldPerHa, 300);
  assert.equal(weight.current.achievementPercent!.toFixed(2), '77.78');
  assert.equal(report.activity.harvests, 4);
  assert.deepEqual(report.months.map(month => month.month), ['2025-11', '2025-12', '2026-01', '2026-02', '2026-03', '2026-04', '2026-05', '2026-06', '2026-07', '2026-08', '2026-09', '2026-10']);
});

test('the demo health report weighs plants, skips discarded findings and lists unattended visits', () => {
  const report = demoFarmReport(records({ inspections: [
    visit({ id: 1, affectedPlants: 5 }), visit({ id: 2, inspectedPlants: 90, affectedPlants: 5, parentInspectionId: 1 }),
    visit({ id: 3, affectedPlants: 10, assessmentStatus: 'DISCARDED' }), visit({ id: 4, affectedPlants: 10, canceledAt: '2026-10-06T12:00:00Z' }),
  ] }), filters, '2026-11-02');
  assert.equal(report.health.current.incidencePercent, 10);
  assert.equal(report.health.current.inspections, 3);
  assert.deepEqual(report.health.overdueVisits.map(item => [item.inspectionId, item.daysOverdue]), [[2, 2]]);
  assert.equal(report.activity.inspections, 3);
});

test('a block filter leaves out farm expenses and the budget', () => {
  const farmReport = demoFinanceReport(1, blocks, filters, '2026-10-31');
  const blockReport = demoFinanceReport(1, blocks, { ...filters, blockId: 1 }, '2026-10-31');
  assert.ok(farmReport.unassignedTotals.expenses > 0 && farmReport.months[0].budget);
  assert.equal(blockReport.unassignedTotals.expenses, 0);
  assert.equal(blockReport.months[0].budget, null);
  assert.deepEqual(blockReport.blockMargins.map(row => row.blockCode), ['N']);
});

test('the demo water report adds the same executions as the summary', () => {
  const irrigation = {
    sectors: [{ id: 1, blockId: 1, name: 'Sector' }], measurements: [],
    plans: [{ id: 1, sectorId: 1, status: 'SCHEDULED', scheduledOn: '2026-10-31', volumeM3: 10 },
      { id: 2, sectorId: 1, status: 'SCHEDULED', scheduledOn: '2026-09-30', volumeM3: 5 }],
    executions: [
      // 20:00 on October 31 in Colombia.
      { id: 1, planId: 1, startedAt: '2026-11-01T01:00:00Z', volumeM3: 9, volumeMode: 'METER' },
      // 20:00 on September 30 in Colombia.
      { id: 2, planId: 2, startedAt: '2026-10-01T01:00:00Z', volumeM3: 100, volumeMode: 'METER' },
      // A September plan applied late, in October.
      { id: 3, planId: 2, startedAt: '2026-10-02T12:00:00Z', volumeM3: 4, volumeMode: 'FLOW' },
    ],
  } as unknown as DemoRecords['irrigation'];
  const water = demoWaterUsageReport(irrigation, blocks, filters.from, filters.until);
  assert.equal(demoFarmReport(records({ irrigation }), filters).water.appliedVolumeM3, 13);
  assert.equal(water.summary.actualVolumeM3, 13);
  assert.equal(water.summary.plannedVolumeM3, 10);
  assert.equal(water.summary.executedPlanCount, 2);
});

test('harvest totals use the Colombian day and convert weights like the server', () => {
  assert.equal(harvestDay({ recordedAt: '2026-10-01T04:59:59Z' }), '2026-09-30');
  assert.equal(harvestDay({ actualHarvestDate: '2026-10-02', recordedAt: '2026-10-01T04:59:59Z' }), '2026-10-02');
  const day = { recordedAt: '2026-10-01T12:00:00Z' };
  const quantities = harvestQuantities([{ ...day, yieldUnit: 't', harvestedQuantity: 1 }, { ...day, yieldUnit: ' KG ', harvestedQuantity: 500 },
    { ...day, yieldUnit: 'cajas', harvestedQuantity: 20 }, { ...day, yieldUnit: null, harvestedQuantity: 3 }, { ...day, yieldUnit: 'kg' }]);
  assert.equal(formatQuantities(quantities), '1.500 kg · 20 cajas · 3 sin unidad');
});

test('a day range covers the whole Colombian day and an empty day leaves its side open', () => {
  assert.deepEqual(farmDayRange('2026-10-01', '2026-10-01'), { from: '2026-10-01T05:00:00.000Z', to: '2026-10-02T04:59:59.999Z' });
  assert.deepEqual(farmDayRange('', '2026-10-01'), { from: '', to: '2026-10-02T04:59:59.999Z' });
});

test('the demo nutrition report adds applications by product and unit on Colombian days', () => {
  const field = { id: 1, name: 'Campo QA', farm: { id: 1, name: 'Finca QA' } };
  const blocks = [{ id: 1, code: 'N', crop: 'Banano', field }, { id: 2, code: 'S', crop: 'Banano', field }];
  const fertilization = {
    analyses: [],
    plans: [{ id: 1, blockId: 1, product: 'Urea', doseUnit: 'KG_HA' }, { id: 2, blockId: 2, product: ' UREA ', doseUnit: 'G_PLANT' }, { id: 3, blockId: 2, product: 'Urea', doseUnit: 'L_HA' }],
    applications: [
      { planId: 1, occurredAt: '2026-03-01T05:00:00Z', quantity: 10.5 }, { planId: 2, occurredAt: '2026-04-01T04:59:59Z', quantity: 4 },
      { planId: 3, occurredAt: '2026-03-10T15:00:00Z', quantity: 7 }, { planId: 1, occurredAt: '2026-03-01T04:59:59Z', quantity: 30 },
      { planId: 1, occurredAt: '2026-04-01T05:00:00Z', quantity: 100 },
    ],
  } as unknown as FertilizationData;
  const period = { from: '2026-03-01', until: '2026-03-31', fieldId: 0, blockId: 0 };

  const report = demoNutritionReport(1, blocks, fertilization, period);
  assert.equal(report.previousFrom, '2026-01-29');
  assert.deepEqual(report.products.map(row => [row.unit, row.current.quantity, row.previous.quantity]), [['kg', 14.5, 30], ['L', 7, 0]]);
  assert.deepEqual(report.blocks.map(row => [row.blockCode, row.unit, row.use.quantity]), [['N', 'kg', 10.5], ['S', 'kg', 4], ['S', 'L', 7]]);
  assert.equal(demoNutritionReport(1, blocks, fertilization, { ...period, blockId: 1 }).products[0].current.quantity, 10.5);
});

test('the demo work leaves out canceled and withdrawn tasks and follows the field and block filters', () => {
  const task = (values: Partial<Task>) => ({ id: '1', blockId: 1, date: '2026-10-05', status: 'completed', ...values }) as Task;
  const demo = records({
    tasks: [task({}), task({ status: 'review' }), task({ status: 'blocked', blockId: 2 }), task({ blockId: undefined, fieldId: 1, status: 'pending' }),
      task({ status: 'blocked', canceled: true }), task({ status: 'blocked', fertilizationCanceled: true }), task({ status: 'blocked', inspectionWorkActive: false }),
      task({ date: '2026-09-05' }), task({ blockId: 99 })],
    prevention: [{ blockId: 2, scheduledFor: '2026-10-31', status: 'PLANNED' }, { blockId: 2, scheduledFor: '2026-10-01', status: 'COMPLETED' }] as PreventiveAssignment[],
  });
  const report = demoFarmReport(demo, filters);
  assert.deepEqual(report.tasks.current, { scheduled: 4, completed: 1, started: 1, pending: 1, blocked: 1, completedPercent: 25 });
  assert.equal(report.tasks.previous.completed, 1);
  assert.deepEqual(report.tasks.blocks.map(row => row.totals.scheduled), [2, 1]);
  assert.equal(report.prevention.current.completedPercent, 50);
  assert.equal(demoFarmReport(demo, { ...filters, fieldId: 1 }).tasks.current.scheduled, 4);
  assert.equal(demoFarmReport(demo, { ...filters, blockId: 2 }).tasks.current.scheduled, 1);
});

test('the demo follows problems and blocks of the previous period and of the last months', () => {
  const report = demoFarmReport(records({
    harvests: [cut({ actualHarvestDate: '2026-09-10', harvestedQuantity: 90 })],
    inspections: [visit({ id: 1, affectedPlants: 2, assessmentStatus: 'CONFIRMED' }), visit({ id: 2, inspectedAt: '2026-09-05T12:00:00Z' }),
      visit({ id: 3, problemCode: 'WEEVILS', problemName: 'Picudos', inspectedAt: '2026-03-05T12:00:00Z' })],
    problems: [{ code: 'SIGATOKA', name: 'Sigatoka negra', category: 'DISEASE', active: true }, { code: 'WEEVILS', name: 'Picudos', category: 'PEST', active: true }],
  }), filters);
  assert.deepEqual(report.production.blocks.map(row => [row.blockCode, row.totals.harvested, row.previous.harvested]), [['N', 0, 90]]);
  assert.equal(report.health.current.confirmed, 1);
  assert.deepEqual(report.health.problems.map(row => [row.problemCode, row.category, row.totals.incidencePercent, row.previous.incidencePercent]),
    [['SIGATOKA', 'DISEASE', 20, 10], ['WEEVILS', 'PEST', null, null]]);
  assert.equal(report.health.problems[1].months[4].incidencePercent, 10);
  assert.equal(report.health.blocks[0].months[11].incidencePercent, 20);
});
