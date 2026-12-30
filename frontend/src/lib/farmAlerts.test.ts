import test from 'node:test';
import assert from 'node:assert/strict';
import { buildFarmAlerts, type FarmAlertSources } from './farmAlerts.ts';
import type { Analysis, InterpretationSummary } from './fertilization.ts';
import type { MonitoringAlert } from './inspection-monitoring.ts';
import type { Inspection } from './inspections.ts';
import type { IrrigationSector } from './irrigation.ts';

const noInterpretation = (): InterpretationSummary => ({ interpretations: [], low: 0, adequate: 0, high: 0, unknown: 0, attention: 0 });
const sources = (overrides: Partial<FarmAlertSources> = {}): FarmAlertSources => ({
  blocks: [{ id: 1, code: 'A01' }, { id: 2, code: 'B02' }],
  problems: [{ code: 'SIGATOKA', name: 'Sigatoka negra', category: 'DISEASE', active: true }, { code: 'WEEVILS', name: 'Picudos', category: 'PEST', active: true }],
  monitoringAlerts: [], inspections: [], analyses: [], interpret: noInterpretation, sectors: [], waterBalances: [],
  today: '2026-12-30', ...overrides,
});
const inspection = (overrides: Partial<Inspection>): Inspection => ({
  id: 10, farmId: 1, blockId: 2, problemCode: 'WEEVILS', problemName: 'Picudos', inspectedAt: '2026-12-20T08:00:00Z',
  inspectedPlants: 50, affectedPlants: 6, incidencePercent: 12, symptoms: '', severityPercent: 0, severityMethod: '',
  assessmentStatus: 'CONFIRMED', resolved: false, nextVisit: '2027-01-03', createdByUserId: 1, inspectorName: 'Ana', version: 0,
  ...overrides,
} as Inspection);

test('buildFarmAlerts puts a threshold alert first and skips the inspection it already covers', () => {
  const thresholdAlert = { id: 5, planId: 1, inspectionId: 9, farmId: 1, blockId: 1, problemCode: 'SIGATOKA', incidencePercent: 22,
    thresholdPercent: 15, createdAt: '2026-12-28T10:00:00Z', status: 'OPEN', reviewNotes: null, reviewedByUserId: null, reviewedAt: null, version: 0 } as MonitoringAlert;
  const alerts = buildFarmAlerts(sources({
    monitoringAlerts: [thresholdAlert],
    inspections: [inspection({ id: 9, blockId: 1, problemCode: 'SIGATOKA' }), inspection({})],
  }));

  assert.deepEqual(alerts.map(alert => [alert.id, alert.kind, alert.level]), [['monitoring-5', 'DISEASE', 'HIGH'], ['inspection-10', 'PEST', 'MEDIUM']]);
  assert.equal(alerts[0].blockCode, 'A01');
});

test('buildFarmAlerts ignores canceled, discarded, resolved and old inspections', () => {
  const alerts = buildFarmAlerts(sources({ inspections: [
    inspection({ id: 1, canceledAt: '2026-12-21T00:00:00Z' }), inspection({ id: 2, assessmentStatus: 'DISCARDED' }),
    inspection({ id: 3, resolved: true }), inspection({ id: 4, inspectedAt: '2026-10-01T08:00:00Z' }),
  ] }));

  assert.equal(alerts.length, 0);
});

test('buildFarmAlerts reports low nutrients only from the latest non-rejected analysis of each block', () => {
  const analysis = (id: number, sampledOn: string, review?: Analysis['review']) => ({ id, blockId: 1, sampledOn, review } as Analysis);
  const interpret = (item: Analysis): InterpretationSummary => ({ ...noInterpretation(),
    interpretations: item.id === 2 ? [{ nutrient: 'K', value: 0.2, unit: 'CMOL_KG', status: 'LOW', label: '', reason: '', requiresTechnicalReview: true }] : [] } as InterpretationSummary);

  const alerts = buildFarmAlerts(sources({ analyses: [analysis(1, '2026-06-01'), analysis(2, '2026-11-01')], interpret }));
  const rejected = buildFarmAlerts(sources({ analyses: [analysis(2, '2026-11-01', { decision: 'REJECTED' } as Analysis['review'])], interpret }));

  assert.deepEqual(alerts.map(alert => [alert.id, alert.kind, alert.target]), [['nutrient-2', 'NUTRIENT', 'fertilization']]);
  assert.equal(rejected.length, 0);
});

test('buildFarmAlerts flags dry sectors and the latest water deficit', () => {
  const sector = { id: 7, blockId: 2, name: 'Sector 3', condition: 'BELOW_RANGE', lowerBound: 25 } as IrrigationSector;
  const alerts = buildFarmAlerts(sources({ sectors: [sector], waterBalances: [
    { id: 1, sectorId: 7, balanceDate: '2026-12-20', rainfallMm: 0, deficitMm: 0 },
    { id: 2, sectorId: 7, balanceDate: '2026-12-27', rainfallMm: 0, deficitMm: 14 },
  ] }));

  assert.deepEqual(alerts.map(alert => [alert.id, alert.level]), [['moisture-7', 'HIGH'], ['balance-2', 'MEDIUM']]);
});
