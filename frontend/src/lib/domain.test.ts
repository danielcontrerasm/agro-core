import test from 'node:test';
import assert from 'node:assert/strict';
import { csvCell, farmMetrics, localDate, scopeFarm, todayTasks, transitionTask } from './domain.ts';
import type { FarmData, Task } from './types.ts';
import { demoInspections, incidence, inspectionCsv, inspectionHealth, pendingInspectionVisits, sanitaryProblems } from './inspections.ts';
import { interpretAnalysis, interpretNutrient, type Analysis } from './fertilization.ts';
import { farmDateTimeInput, farmInputInstant } from './farm-business-date.ts';
import { validateReport } from './laboratory-report-files.ts';
import { demoPlanting, matchesCycleMaterial } from './planting.ts';

test('material requires a real variety and matches catalog IDs before legacy names', () => {
  const fixtures = demoPlanting();
  const cycle = { ...fixtures.cycles[0], cropId: 9, varietyId: 12 };
  const lot = { ...fixtures.materialLots[0], cropId: 9, varietyId: 12 };
  const unspecified = { ...cycle, varietyId: undefined, variety: undefined };
  assert.ok(matchesCycleMaterial(lot, unspecified));
  assert.ok(matchesCycleMaterial({ ...lot, varietyId: undefined, variety: '  cavendish ' }, cycle));
  assert.equal(matchesCycleMaterial({ ...lot, cropId: 10 }, unspecified), false);
  assert.equal(matchesCycleMaterial({ ...lot, varietyId: 13 }, cycle), false);
  for (const variety of [' ', 'Variedad por definir']) {
    assert.equal(matchesCycleMaterial({ ...lot, varietyId: undefined, variety }, unspecified), false);
  }
});

test('laboratory report checks the final byte offset for cross-reference tables and streams', async () => {
  const prefix = '%PDF-1.7\n%áéíó\n';
  const offset = Buffer.byteLength(prefix);
  const pdf = (xref: string, start = offset) => new File(
    [prefix, xref, `\nstartxref\n${start}\n%%EOF\n`], 'informe.pdf', { type: 'application/pdf' });
  const table = 'xref\n0 1\n0000000000 65535 f \ntrailer\n<< /Size 1 >>';
  const stream = '1 0 obj\n<< /Type /XRef /Length 0 >>\nstream\nendstream\nendobj';
  assert.equal((await validateReport(pdf(table))).name, 'informe.pdf');
  assert.equal((await validateReport(pdf(stream))).name, 'informe.pdf');
  await assert.rejects(validateReport(pdf(table, offset + 1)), /PDF válido/);
  await assert.rejects(validateReport(pdf(stream.replace('/XRef ', '/XRefExtra '))), /PDF válido/);
  await assert.rejects(validateReport(pdf('xref\n0 1\n0000000000 65535 f ')), /PDF válido/);
  const truncated = new File(['%PDF-1.4\n%%EOF\n'], 'truncado.pdf', { type: 'application/pdf' });
  await assert.rejects(validateReport(truncated), /PDF válido/);
});

test('laboratory report validates the file type, normalized name and size', async () => {
  const file = (name: string, type = 'application/pdf') => new File(['%PDF-2.0\nxref\n0 1\ntrailer\nstartxref\n9\n%%EOF'], name, { type });
  assert.equal((await validateReport(file('ruta\\ Informe.PDF '))).name, 'Informe.PDF');
  await assert.rejects(validateReport(file('informe.pdf', 'text/plain')), /PDF válido/);
  await assert.rejects(validateReport(file('informe.txt')), /nombre del informe/);
  await assert.rejects(validateReport(file('in\u0001forme.pdf')), /nombre del informe/);
  await assert.rejects(validateReport(file('x'.repeat(247) + '.pdf')), /250 caracteres/);
  await assert.rejects(validateReport(new File([], 'vacío.pdf')), /con contenido/);
  await assert.rejects(validateReport(new File([new ArrayBuffer(10 * 1024 * 1024 + 1)], 'grande.pdf')), /10 MiB/);
});

test('application input keeps a Colombian month-end date across UTC midnight', () => {
  const occurredAt = '2025-11-01T01:00:00.000Z';
  assert.equal(farmDateTimeInput(new Date(occurredAt)), '2025-10-31T20:00');
  assert.equal(farmInputInstant('2025-10-31T20:00'), occurredAt);
});

test('inspection incidence rejects invalid samples and health respects resolution, freshness and target', () => {
  assert.equal(incidence(20, 5), 25);
  assert.throws(() => incidence(0, 0));
  assert.throws(() => incidence(20, 21));
  const records = demoInspections();
  assert.equal(inspectionHealth(records, 1), 'ACTIVE_FINDINGS');
  assert.equal(inspectionHealth(records, 2), 'NO_ACTIVE_FINDINGS');
  assert.equal(inspectionHealth(records, 3), 'NO_RECENT_INSPECTION');
  assert.equal(inspectionHealth(records, 5), 'NO_RECENT_INSPECTION');
  const resolved = records.map(record => ({ ...record, resolved: true }));
  assert.equal(inspectionHealth(resolved, 1), 'NO_ACTIVE_FINDINGS');
  assert.equal(inspectionHealth(records.map(record => ({ ...record, canceledAt: new Date().toISOString() })), 1), 'NO_RECENT_INSPECTION');
  const otherProblem = { ...records[2], id: 99, problemCode: 'OTHER', inspectedAt: new Date().toISOString(), affectedPlants: 0 };
  assert.equal(inspectionHealth([...records, otherProblem], 3), 'NO_RECENT_INSPECTION');
});

test('independent foci sharing a row keep their own latest valid visit on the health map', () => {
  const today = '2026-01-15';
  const first = { ...demoInspections()[0], id: 10, rowId: 12, inspectedAt: '2026-01-10T12:00:00Z', nextVisit: today };
  const second = { ...first, id: 20, assessmentStatus: 'DISCARDED' as const };
  assert.equal(inspectionHealth([second, first], first.blockId, today), 'ACTIVE_FINDINGS');

  const canceledMiddle = { ...first, id: 30, parentInspectionId: first.id,
    inspectedAt: '2026-01-11T12:00:00Z', canceledAt: '2026-01-14T12:00:00Z' };
  const last = { ...second, id: 40, parentInspectionId: canceledMiddle.id, inspectedAt: '2026-01-12T12:00:00Z' };
  const chain = [last, first, second, canceledMiddle];
  assert.equal(inspectionHealth(chain, first.blockId, today), 'NO_ACTIVE_FINDINGS');
  const earlierBranch = { ...first, id: 41, parentInspectionId: first.id, inspectedAt: '2026-01-11T18:00:00Z' };
  assert.equal(inspectionHealth([...chain, earlierBranch], first.blockId, today), 'NO_ACTIVE_FINDINGS');
  assert.equal(inspectionHealth([{ ...last, canceledAt: canceledMiddle.canceledAt }, first, second, canceledMiddle],
    first.blockId, today), 'ACTIVE_FINDINGS');
  assert.equal(inspectionHealth([{ ...first, nextVisit: '2026-01-12', effectiveNextVisit: '2026-01-18' }, second],
    first.blockId, today), 'NO_RECENT_INSPECTION');
});

test('inspection CSV exports history and cancellation reasons with spreadsheet protection', () => {
  const record = { ...demoInspections()[0], symptoms: '=SUM(1,2)', cancellationReason: 'Duplicado "verificado"', canceledAt: '2026-01-01T00:00:00Z' };
  const content = inspectionCsv([record], () => 'Bloque A', () => 'Surco 1');
  assert.ok(content.startsWith('\uFEFF'));
  assert.ok(content.includes("'" + '=SUM(1,2)'));
  assert.ok(content.includes('Duplicado ""verificado""'));
  assert.ok(content.includes('Anulada UTC'));
});

test('inspection CSV exports the current next visit date and preserves unscheduled records', () => {
  const original = { ...demoInspections()[0], nextVisit: '2026-11-30' };
  const rescheduled = { ...original, id: 8, effectiveNextVisit: '2026-12-04' };
  const csv = inspectionCsv([original, rescheduled], () => 'Bloque A', () => '');
  const [header, ...records] = csv.split('\r\n');
  const nextVisitColumn = header.split(',').indexOf('"Próxima visita"');
  assert.deepEqual(records.map(row => row.split(',')[nextVisitColumn]), ['"2026-11-30"', '"2026-12-04"']);
});

test('pending inspection visits count valid follow-ups and reopen after annulment', () => {
  const origin = demoInspections()[0];
  const visit = { ...origin, id: 10, parentInspectionId: origin.id };
  const annulled = { ...visit, canceledAt: '2026-08-01T12:00:00Z' };
  assert.deepEqual([...pendingInspectionVisits([origin, visit], sanitaryProblems)], [visit.id]);
  assert.deepEqual([...pendingInspectionVisits([origin, annulled], sanitaryProblems)], [origin.id]);
  const laterVisit = { ...visit, id: 11, parentInspectionId: visit.id };
  assert.deepEqual([...pendingInspectionVisits([origin, annulled, laterVisit], sanitaryProblems)], [laterVisit.id]);
  assert.equal(pendingInspectionVisits([origin], sanitaryProblems.map(problem => ({ ...problem, active: false }))).size, 0);
});

const farm = { id: 1, name: 'North' };
const foreignFarm = { id: 2, name: 'South' };
const field = { id: 10, name: 'Field', farm, areaHa: 15 };
const foreignField = { id: 20, name: 'Foreign field', farm: foreignFarm, areaHa: 99 };
const block = { id: 100, code: 'A', field, crop: 'banana', areaHa: 15 };
const foreignBlock = { id: 200, code: 'B', field: foreignField, crop: 'banana', areaHa: 99 };
const row = { id: 1000, rowCode: 'R-1', block, plantsEstimated: 150 };
const data: FarmData = {
  farms: [farm, foreignFarm], fields: [field, foreignField], blocks: [block, foreignBlock],
  rows: [row, { ...row, id: 2000, block: foreignBlock }],
  events: [
    { id: 1, eventType: 'SCOUTING_OBSERVATION', row, occurredAt: '2026-10-16T12:00:00Z', createdByUserId: 1 },
    { id: 2, eventType: 'IRRIGATION_EVENT', block: foreignBlock, occurredAt: '2026-10-16T12:00:00Z', createdByUserId: 2 },
  ],
};
const task: Task = { id: 'one', title: 'Inspect', activity: 'scouting', blockId: 100, date: '2026-10-16', time: '07:00', assignee: 'Daniel', priority: 'Alta', status: 'pending', instructions: 'Inspect the block' };

test('planting tasks need an execution for review and cannot resume after closure', () => {
  const generic = { ...task, activity: 'planting' as const, status: 'progress' as const };
  assert.equal(transitionTask(generic, 'review').status, 'review');
  const plan = { ...generic, plantingHasExecution: false, plantingClosed: false };
  assert.throws(() => transitionTask(plan, 'review'));
  assert.throws(() => transitionTask({ ...plan, status: 'review' }, 'completed'));
  const review = transitionTask({ ...plan, plantingHasExecution: true }, 'review');
  const closed = { ...review, plantingClosed: true };
  assert.throws(() => transitionTask(closed, 'progress'));
  assert.throws(() => transitionTask({ ...closed, status: 'blocked' }, 'progress'));
  assert.equal(transitionTask(closed, 'completed').status, 'completed');
});

test('farm scoping includes row-linked events and excludes foreign farm records', () => {
  const result = scopeFarm(data, 1);
  assert.deepEqual(result.farms, [farm]); assert.deepEqual(result.fields, [field]);
  assert.deepEqual(result.blocks, [block]); assert.deepEqual(result.rows, [row]);
  assert.deepEqual(result.events.map(event => event.id), [1]);
  assert.deepEqual(scopeFarm(data, 999), { farms: [], fields: [], blocks: [], rows: [], events: [] });
});

test('area is counted once and plant estimates come only from the scoped rows', () => {
  assert.deepEqual(farmMetrics(scopeFarm(data, 1)), { area: 15, plants: 150 });
});

test('daily work retains closed planting history on its date and carries over only actionable work', () => {
  const planting = { ...task, activity: 'planting' as const, status: 'blocked' as const };
  const tasks: Task[] = [
    { ...planting, id: 'unfinished', plantingClosed: true, plantingHasExecution: true },
    { ...planting, id: 'canceled', resowingStatus: 'CANCELED' },
    { ...planting, id: 'review', status: 'review', plantingClosed: true, plantingHasExecution: true },
    { ...planting, id: 'verification', status: 'review', resowingStatus: 'EXECUTED' },
    { ...planting, id: 'preparation', status: 'review', plantingClosed: false },
    { ...planting, id: 'closed-preparation', status: 'review', plantingClosed: true },
    { ...planting, id: 'finished', status: 'completed', plantingClosed: true, plantingHasExecution: true },
    { ...planting, id: 'active', plantingClosed: false, plantingHasExecution: false },
    { ...planting, id: 'generic' },
  ];
  assert.deepEqual(todayTasks(tasks, task.date), tasks);
  assert.deepEqual(todayTasks(tasks, '2026-10-17').map(item => item.id), ['review', 'verification', 'preparation', 'closed-preparation', 'active', 'generic']);
});

test('daily work contains overdue unfinished tasks but excludes old completed, review and future tasks', () => {
  const tasks = [task, { ...task, id: 'overdue', date: '2026-10-15' }, { ...task, id: 'done', date: '2026-10-15', status: 'completed' as const }, { ...task, id: 'review', date: '2026-10-15', status: 'review' as const }, { ...task, id: 'future', date: '2026-10-17' }, { ...task, id: 'other', assignee: 'María' }];
  assert.deepEqual(todayTasks(tasks, '2026-10-16', 'Daniel').map(item => item.id), ['overdue', 'one']);
});

test('visit tasks awaiting review stay visible and an inactive inspection drops out of daily work', () => {
  const assigned = { ...task, inspectionId: 15, date: '2026-10-15' };
  const closed = { ...assigned, id: 'closed', inspectionWorkActive: false };
  const review = { ...assigned, id: 'review', followupInspectionId: 19, status: 'review' as const };
  assert.deepEqual(todayTasks([closed, review], '2026-10-16').map(item => item.id), ['review']);
});

test('task transitions require execution and supervisor review before completion', () => {
  assert.throws(() => transitionTask(task, 'completed'));
  const started = transitionTask(task, 'progress');
  const submitted = transitionTask(started, 'review', 'Finished inspection');
  const approved = transitionTask(submitted, 'completed');
  assert.equal(approved.status, 'completed'); assert.equal(approved.notes, 'Finished inspection');
  assert.throws(() => transitionTask(approved, 'progress'));
});

test('a blocker requires a reason and a blocked task can be resumed', () => {
  assert.throws(() => transitionTask(task, 'blocked', '  '));
  const blocked = transitionTask(task, 'blocked', ' Waiting for equipment ');
  assert.equal(blocked.notes, 'Waiting for equipment');
  assert.equal(transitionTask(blocked, 'progress').status, 'progress');
});

test('CSV cells escape quotes and neutralize spreadsheet formula prefixes', () => {
  assert.equal(csvCell('A "quoted" field'), '"A ""quoted"" field"');
  assert.equal(csvCell('=SUM(A1)'), '"\'=SUM(A1)"');
  assert.equal(csvCell('@command'), '"\'@command"'); assert.equal(csvCell(null), '""');
  assert.equal(csvCell('  =SUM(A1)'), '"\'  =SUM(A1)"');
  assert.equal(csvCell('-1+1'), '"\'-1+1"'); assert.equal(csvCell('-50000'), '"\'-50000"');
});

test('CSV cells keep negative numbers as numbers', () => {
  assert.equal(csvCell(-50000), '"-50000"'); assert.equal(csvCell(-12.5), '"-12.5"');
});

test('local dates use the device calendar rather than a UTC day conversion', () => {
  assert.equal(localDate(new Date(2026, 9, 16, 23, 59)), '2026-10-16');
});

test('nutrient interpretation classifies only compatible results and keeps review required', () => {
  const low = interpretNutrient({ nutrient: 'K', value: 0.2, unit: 'CMOL_KG', method: 'Acetato' }, 'banana');
  assert.equal(low.status, 'LOW');
  assert.equal(low.label, 'Bajo');
  assert.equal(low.requiresTechnicalReview, true);

  const adequate = interpretNutrient({ nutrient: 'K', value: 0.4, unit: 'CMOL_KG', method: 'Acetato' }, 'banano');
  assert.equal(adequate.status, 'ADEQUATE');
  assert.equal(adequate.label, 'En rango');

  const unknownUnit = interpretNutrient({ nutrient: 'K', value: 40, unit: 'MG_KG', method: 'Acetato' }, 'banana');
  assert.equal(unknownUnit.status, 'UNKNOWN');
  assert.match(unknownUnit.reason, /rango compatible/);

  const foliar = interpretNutrient({ nutrient: 'K', value: 0.2, unit: 'CMOL_KG', method: 'Acetato' }, 'banana', 'FOLIAR');
  assert.equal(foliar.status, 'UNKNOWN');
});

test('analysis interpretation reports attention and unknown results without prescribing a dose', () => {
  const analysis: Analysis = {
    id: 1, blockId: 1, sampleType: 'SOIL', sampledOn: '2026-10-16', laboratory: 'Lab', reference: 'S-1', depthCm: 20,
    results: [
      { nutrient: 'N', value: 0.1, unit: 'PERCENT', method: 'Total' },
      { nutrient: 'P', value: 20, unit: 'MG_KG', method: 'Bray' },
      { nutrient: 'ZN', value: 2, unit: 'MG_KG', method: 'DTPA' },
    ], createdBy: 1,
  };
  const summary = interpretAnalysis(analysis, 'banana', true);
  assert.equal(summary.low, 1);
  assert.equal(summary.adequate, 2);
  assert.equal(summary.high, 0);
  assert.equal(summary.unknown, 0);
  assert.equal(summary.attention, 1);
  const live = interpretAnalysis({ ...analysis, interpretations: [summary.interpretations[1]] }, 'banana');
  assert.equal(live.low, 0);
  assert.equal(live.adequate, 1);
  assert.equal(live.unknown, 2);
});
