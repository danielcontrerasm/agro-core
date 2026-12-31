import test from 'node:test';
import assert from 'node:assert/strict';
import { change, demoFarmReport, demoFinanceReport, periodError, previousPeriod, type DemoRecords } from './farm-report.ts';
import type { Inspection } from './inspections.ts';
import type { ProductionRecord } from './production.ts';
import type { Block } from './types.ts';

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
  irrigation: { sectors: [], measurements: [], plans: [], executions: [] }, ...values,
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
  assert.deepEqual(report.months.map(month => month.month), ['2026-05', '2026-06', '2026-07', '2026-08', '2026-09', '2026-10']);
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
