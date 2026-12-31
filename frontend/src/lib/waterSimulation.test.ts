import assert from 'node:assert/strict';
import test from 'node:test';
import type { IrrigationSector } from './irrigation';
import { nextReadingChange, predictMoisture, readingIssue, simulateTrial, trainingRanges, trialSummary, trialWeeks, waterFeatures, waterNodes } from './waterSimulation.ts';
import dataset from './waterVarela.json' with { type: 'json' };
import native from './waterParity.test.json' with { type: 'json' };

const missing = { et0: null, vpd: null, rain: null, previousChange: null };
const zeros = { et0: 0, vpd: 0, rain: 0, previousChange: 0 };
const sample = { moisture: 18, soilTemp: 29.9562, ...missing };

test('the browser model reproduces all LightGBM predictions with and without the four optional features', () => {
  assert.equal(dataset.trees.length, 200);
  assert.equal(dataset.rows.length, 130);
  assert.equal(native.predictions.length, 130);
  assert.equal(native.missingPredictions.length, 130);
  dataset.rows.forEach(({ node, week }, index) => {
    const { inputs, predicted } = simulateTrial(node, week);
    assert.ok(Math.abs(predicted - native.predictions[index]) < 1e-10, node + ' ' + week);
    assert.ok(Math.abs(predictMoisture({ ...inputs, ...missing }) - native.missingPredictions[index]) < 1e-10);
  });
});

test('each trial history ends at the origin with only past outcomes from that node', () => {
  assert.equal(waterNodes.length, 26);
  for (const node of waterNodes) {
    const weeks = trialWeeks(node);
    assert.deepEqual(weeks, ['2024-08-19', '2024-08-26', '2024-09-02', '2024-09-09', '2024-09-16']);
    weeks.forEach((week, index) => {
      const trial = simulateTrial(node, week);
      assert.equal(Date.parse(trial.targetWeek) - Date.parse(week), 7 * 86400000);
      assert.equal(trial.history.length, index);
      trial.history.forEach((past, i) => {
        const reference = simulateTrial(node, weeks[i]);
        assert.ok(past.week <= week);
        assert.deepEqual(past, { week: reference.targetWeek, predicted: reference.predicted,
          baseline: reference.inputs.moisture, observed: reference.observed });
      });
      if (index) assert.equal(trial.history.at(-1)?.observed, trial.inputs.moisture);
    });
  }
  assert.throws(() => simulateTrial('missing', '2024-08-19'), RangeError);
  assert.throws(() => simulateTrial('1', '2024-08-12'), RangeError);
  assert.throws(() => simulateTrial('1', '2024-09-23'), RangeError);
});

test('aggregate errors match the original holdout in percentage points', () => {
  assert.equal(trialSummary.nodes, 26);
  assert.equal(trialSummary.count, 130);
  assert.equal(trialSummary.mae.toFixed(4), '0.0866');
  assert.equal(trialSummary.baselineMae.toFixed(4), '0.1025');
  assert.equal(trialSummary.rmse.toFixed(4), '0.1145');
  assert.equal(trialSummary.baselineRmse.toFixed(4), '0.1381');
});

test('zero, missing and signed weekly changes are distinct, and invalid values are never clamped', () => {
  assert.notEqual(predictMoisture(sample), predictMoisture({ ...sample, ...zeros }));
  assert.ok(Number.isFinite(predictMoisture({ ...sample, previousChange: -0.2 })));
  for (const values of [{ moisture: -1 }, { moisture: 101 }, { moisture: NaN }, { soilTemp: Infinity },
    { soilTemp: -274 }, { et0: -1 }, { rain: -1 }, { vpd: -1 }, { previousChange: NaN },
    { previousChange: 19 }, { previousChange: -83 }]) {
    assert.throws(() => predictMoisture({ ...sample, ...values }), RangeError);
  }
  assert.throws(() => predictMoisture({ ...sample, moisture: 100 }), /estimación queda fuera/);
  assert.throws(() => predictMoisture({ ...sample, ...zeros, moisture: 0 }), /estimación queda fuera/);
});

test('the weekly change warning uses VWC source precision without rounding weather ranges', () => {
  const change = waterFeatures.indexOf('previousChange');
  assert.deepEqual(trainingRanges[change], [-0.4042, 0.4097]);
  assert.deepEqual(trainingRanges.slice(0, change), dataset.ranges.slice(0, change));
});

function sectorWithReading(): IrrigationSector {
  const recordedAt = '2024-04-03T15:00:00Z';
  const latest = { id: 1, recordedAt, sectorId: 1, unit: 'VWC_PERCENT', depthCm: 20, value: 18,
    instrument: 'VWC', source: 'SENSOR' } as const;
  return {
    id: 1, name: 'Lote 1', blockId: 1, createdBy: 1, createdAt: recordedAt, version: 0,
    system: 'Goteo', areaHa: 1, waterSource: 'Pozo', technicalBasis: 'Prueba', maxAgeHours: 24,
    unit: 'VWC_PERCENT', depthCm: 20, latest, condition: 'UNCONFIGURED',
  };
}

test('the next update accounts for all eligible sectors, the last valid millisecond and long validity periods', () => {
  const sector = sectorWithReading();
  const start = Date.parse(sector.latest!.recordedAt);
  const hour = 3600000;
  const longLived = { ...sector, id: 2, latest: { ...sector.latest!, sectorId: 2 }, maxAgeHours: 720 };
  const invalid = { ...sector, id: 3, latest: { ...sector.latest!, sectorId: 3, calibrationFailed: true }, maxAgeHours: 1 };
  const sectors = [longLived, invalid, sector];
  assert.equal(nextReadingChange(sectors, start - 1), start);
  assert.equal(nextReadingChange(sectors, start), start + 24 * hour + 1);
  assert.equal(nextReadingChange(sectors, start + 24 * hour), start + 24 * hour + 1);
  assert.equal(nextReadingChange(sectors, start + 24 * hour + 1), start + 720 * hour + 1);
  assert.equal(nextReadingChange(sectors, start + 720 * hour + 1), null);
  assert.equal(nextReadingChange([], start), null);
});

test('only a compatible, current, calibrated volumetric sample from this sector can be imported', () => {
  const sector = sectorWithReading();
  const latest = sector.latest!;
  const start = Date.parse(latest.recordedAt);
  assert.equal(readingIssue(sector, start), null);
  assert.equal(readingIssue(sector, start + 86400000), null);
  assert.ok(readingIssue(sector, start + 86400001));
  assert.ok(readingIssue(sector, start - 1));
  assert.ok(readingIssue(sector, NaN));
  for (const condition of ['STALE', 'NO_DATA'] as const) assert.ok(readingIssue({ ...sector, condition }, start));
  assert.ok(readingIssue({ ...sector, latest: null }, start));
  for (const unit of ['GRAV_PERCENT', 'KPA'] as const) {
    assert.ok(readingIssue({ ...sector, unit, latest: { ...latest, unit } }, start));
    assert.ok(readingIssue({ ...sector, latest: { ...latest, unit } }, start));
  }
  for (const fields of [{ calibrationFailed: true }, { sectorId: 2 }, { depthCm: 50 },
    { recordedAt: 'invalid' }, { value: NaN }, { value: -0.3 }, { value: 101 }]) {
    assert.ok(readingIssue({ ...sector, latest: { ...latest, ...fields } }, start));
  }
});
