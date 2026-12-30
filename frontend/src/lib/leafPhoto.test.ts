import assert from 'node:assert/strict';
import test from 'node:test';
import { readSuggestion } from './leafPhoto.ts';

test('the suggestion orders the classes and needs the minimum', () => {
  assert.deepEqual(readSuggestion([0.02, 0.9, 0.08], 0.9), {
    ranking: [{ index: 1, probability: 0.9 }, { index: 2, probability: 0.08 }, { index: 0, probability: 0.02 }], clear: true,
  });
  assert.equal(readSuggestion([0.02, 0.899, 0.081], 0.9).clear, false);
});
