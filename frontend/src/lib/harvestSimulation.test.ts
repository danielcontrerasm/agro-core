import assert from 'node:assert/strict';
import test from 'node:test';
import { readFileSync } from 'node:fs';
import { compareHarvest, simulateHarvest, simulationFarms, simulationOrigins } from './harvestSimulation.ts';
import pairedFixtures from './harvestComparisonParity.test.json' with { type: 'json' };
import fixtures from './harvestParity.test.json' with { type: 'json' };

test('simulation matches native CatBoost for every supplied seven-week window', () => {
  const cases: typeof fixtures = process.env.HARVEST_PARITY_FILE
    ? JSON.parse(readFileSync(process.env.HARVEST_PARITY_FILE, 'utf8')) : fixtures;
  assert.equal(cases.length, process.env.HARVEST_PARITY_FILE ? 368 : 16);
  const origins = new Set<string>();
  for (const { crop, farm_id, origin, quantities } of cases) {
    const historyThrough = new Date(Date.parse(origin) + 6 * 86400000).toISOString().slice(0, 10);
    const results = simulateHarvest(crop === 'banano' ? 'Banano' : 'Plátano', farm_id, historyThrough);
    origins.add(farm_id + origin);
    assert.equal(results.weeks.length, 7);
    results.weeks.forEach(({ quantity }, index) => {
      assert.ok(Math.abs(quantities[index] - quantity) < 1e-8, `${farm_id} ${origin} horizon ${index + 1}`);
    });
  }
  assert.equal(origins.size, cases.length);
});

test('simulation only offers held-out farms and complete seven-week periods', () => {
  for (const crop of ['Banano', 'Plátano'] as const) {
    const farms = simulationFarms(crop);
    assert.equal(farms.length, 4);
    for (const farm of farms) {
      assert.match(farm, /^SIM-[BP](17|18|19|20)$/);
      const dates = simulationOrigins(crop, farm);
      assert.equal(dates.length, 46);
      assert.equal(dates[0], '2024-12-29');
      for (const date of dates) {
        const { weeks } = simulateHarvest(crop, farm, date);
        weeks.forEach(({ weekStart, weekEnd, quantity, observed }, index) => {
          assert.equal(Date.parse(weekStart), Date.parse(date) + (index * 7 + 1) * 86400000);
          assert.equal(Date.parse(weekEnd), Date.parse(weekStart) + 6 * 86400000);
          assert.ok(Number.isFinite(quantity) && quantity >= 0 && Number.isFinite(observed) && observed >= 0);
        });
      }
    }
  }
  assert.throws(() => simulationOrigins('Banano', 'SIM-P17'), RangeError);
  assert.throws(() => simulationOrigins('Plátano', 'SIM-P01'), RangeError);
  assert.throws(() => simulateHarvest('Banano', 'SIM-B17', '2024-12-30'), RangeError);
});

test('simulation scores only the selected seven observations, in kg and percent', () => {
  const result = simulateHarvest('Banano', 'SIM-B17', '2024-12-29');
  assert.equal(result.weeks[0].observed, 757.83);
  assert.ok(Math.abs(result.mae - 32.59550724) < 1e-6);
  assert.ok(Math.abs(result.wapePercent! - 3.86772901) < 1e-6);
});

test('both models reproduce the paired CatBoost forecasts on the same seven target weeks', () => {
  const file = process.env.HARVEST_COMPARISON_PARITY_FILE;
  const cases: typeof pairedFixtures = file ? JSON.parse(readFileSync(file, 'utf8')) : pairedFixtures;
  const windows = new Set<string>();
  for (const { crop, farm_id, origin, quantities, quantitiesV2 } of cases) {
    const sunday = new Date(Date.parse(origin) + 6 * 86400000).toISOString().slice(0, 10);
    const result = compareHarvest(crop === 'banano' ? 'Banano' : 'Plátano', farm_id, sunday);
    windows.add(farm_id + origin);
    assert.equal(result.weeks.length, 7);
    let errorV1 = 0;
    let errorV2 = 0;
    let observedKg = 0;
    result.weeks.forEach((week, i) => {
      assert.equal(Date.parse(week.weekStart), Date.parse(origin) + (i + 1) * 7 * 86400000);
      assert.ok(Math.abs(week.quantity - quantities[i]) < 1e-8);
      assert.ok(Math.abs(week.quantityV2 - quantitiesV2[i]) < 1e-8);
      errorV1 += Math.abs(week.observed - week.quantity);
      errorV2 += Math.abs(week.observed - week.quantityV2);
      observedKg += week.observed;
    });
    assert.equal(result.mae, errorV1 / 7);
    assert.equal(result.maeV2, errorV2 / 7);
    assert.equal(result.wapePercent, errorV1 / observedKg * 100);
    assert.equal(result.wapePercentV2, errorV2 / observedKg * 100);
  }
  assert.equal(windows.size, file ? 368 : 16);
});

test('comparison rejects mixed farms or invalid origins and preserves the original simulation', () => {
  assert.throws(() => compareHarvest('Plátano', 'SIM-B17', '2024-12-29'), RangeError);
  assert.throws(() => compareHarvest('Banano', 'SIM-B17', '2025-11-16'), RangeError);
  const original = simulateHarvest('Banano', 'SIM-B17', '2024-12-29');
  const comparison = compareHarvest('Banano', 'SIM-B17', '2024-12-29');
  assert.notDeepEqual(comparison.weeks.map(w => w.observed), original.weeks.map(w => w.observed));
  assert.deepEqual(simulateHarvest('Banano', 'SIM-B17', '2024-12-29'), original);
});
