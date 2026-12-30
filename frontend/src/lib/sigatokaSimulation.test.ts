import assert from 'node:assert/strict';
import test from 'node:test';
import {
  pastEvaluations, prioritizeBlocks, revealVisit, samplingInterval, simulationCloses, simulationFarms,
} from './sigatokaSimulation.ts';
import type { Scenario, Selection, SigatokaCrop } from './sigatokaSimulation.ts';

const selections: Selection[] = (['weather', 'no_weather'] as Scenario[]).flatMap(scenario =>
  (['banano', 'platano'] as SigatokaCrop[]).flatMap(crop => simulationFarms(scenario, crop).flatMap(farmId =>
    simulationCloses(scenario, crop, farmId).map(closedOn => ({ scenario, crop, farmId, closedOn })))));

test('every held-out farm offers 45 Sundays and the following week', () => {
  assert.equal(selections.length, 2 * 2 * 4 * 45);
  for (const selection of selections) {
    assert.match(selection.farmId, /^SIM-S[BP](17|18|19|20)$/);
    assert.equal(new Date(selection.closedOn).getUTCDay(), 0);
    assert.equal(Date.parse(prioritizeBlocks(selection).weekStart) - Date.parse(selection.closedOn), 86_400_000);
  }
});

test('blocks are ordered by margin, and those without an estimate stay last', () => {
  let withoutEstimate = 0;
  let withoutWeather = 0;
  for (const selection of selections) {
    const { blocks, climate } = prioritizeBlocks(selection);
    assert.deepEqual(blocks.map(block => block.code).sort(), ['B1', 'B2', 'B3', 'B4', 'B5']);
    blocks.forEach((block, index) => {
      const next = blocks[index + 1];
      if (block.margin == null) {
        withoutEstimate++;
        assert.equal(block.status, 'NO_ESTIMATE');
        if (next) assert.equal(next.margin, null);
      } else {
        assert.ok(block.estimate! >= 0 && block.estimate! <= 100);
        assert.equal(block.margin, block.estimate! - block.threshold);
        if (next?.margin != null) assert.ok(block.margin >= next.margin);
        assert.equal(block.weatherMissing, climate == null);
      }
      if (block.weatherMissing) withoutWeather++;
    });
  }
  assert.ok(withoutEstimate > 0 && withoutWeather > 0, 'the demo must exercise both fallbacks');
});

test('an estimate follows from four visits in the last six weeks, the newest at most two weeks old', () => {
  for (const selection of selections) {
    for (const block of prioritizeBlocks(selection).blocks) {
      const recent = block.history.filter(item => item.visit && item.age <= 6);
      assert.equal(block.estimate != null, recent.length >= 4 && recent[0].age <= 2);
    }
  }
});

test('the priority list never carries the visit that will be revealed', () => {
  for (const selection of selections) {
    const { blocks, weekStart } = prioritizeBlocks(selection);
    for (const block of blocks) {
      assert.ok(block.history.every(item => item.week < weekStart));
      assert.ok(pastEvaluations(selection, block.code).weeks.every(item => item.week < weekStart));
    }
  }
});

test('a revealed visit becomes the last evaluation at the next close', () => {
  const closes = simulationCloses('weather', 'banano', 'SIM-SB17');
  for (let i = 0; i < closes.length - 1; i++) {
    const now: Selection = { scenario: 'weather', crop: 'banano', farmId: 'SIM-SB17', closedOn: closes[i] };
    for (const block of prioritizeBlocks(now).blocks) {
      const last = pastEvaluations({ ...now, closedOn: closes[i + 1] }, block.code).weeks[6];
      assert.equal(last.observed, revealVisit(now, block.code)?.incidence ?? null);
      assert.deepEqual([last.v1, last.v2, last.threshold], [block.v1, block.v2, block.threshold]);
    }
  }
});

test('seven evaluations average the errors of the same rows', () => {
  for (const selection of selections.filter((_, index) => index % 20 === 0)) {
    const { weeks, mae, scored } = pastEvaluations(selection, 'B2');
    assert.equal(weeks.length, 7);
    const rows = weeks.filter(week => week.observed != null && week.v1 != null && week.v2 != null);
    assert.equal(rows.length, scored);
    if (scored) assert.ok(Math.abs(mae.v2! - rows.reduce((sum, week) => sum + Math.abs(week.v2! - week.observed!), 0) / scored) < 1e-9);
    else assert.equal(mae.v2, null);
  }
});

test('the interval reflects the size of the sample', () => {
  const small = samplingInterval({ inspected: 50, affected: 6, incidence: 12 });
  assert.ok(Math.abs(small.low - 5.62) < 0.01 && Math.abs(small.high - 23.8) < 0.01);
  const none = samplingInterval({ inspected: 50, affected: 0, incidence: 0 });
  assert.ok(none.low === 0 && none.high > 7);
});

test('unknown farms, blocks and closes are rejected', () => {
  const valid = selections[0];
  assert.throws(() => prioritizeBlocks({ ...valid, farmId: 'SIM-SB01' }), RangeError);
  assert.throws(() => prioritizeBlocks({ ...valid, closedOn: '2025-12-28' }), RangeError);
  assert.throws(() => revealVisit(valid, 'B9'), RangeError);
});
