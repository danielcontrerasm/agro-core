import test from 'node:test';
import assert from 'node:assert/strict';
import { eventHistoryQuery, filterEvents, readAllEvents, searchedTypes } from './event-history.ts';
import type { FieldEvent } from './types.ts';

const block = { id: 3, code: 'N-1', field: { id: 2, name: 'Norte', farm: { id: 1 } } };
const event = (id: number, occurredAt: string, values: Partial<FieldEvent> = {}): FieldEvent =>
  ({ id, eventType: 'HANDLING_EVENT', occurredAt, createdByUserId: 1, block, ...values });

test('the query sends only the filters in use and the activity types named like the search', () => {
  assert.equal(eventHistoryQuery(1, { blockId: 0, search: '  ' }, 50), 'farmId=1&limit=50');
  assert.equal(eventHistoryQuery(1, { eventTypes: ['IRRIGATION_EVENT', 'HARVEST_EVENT'], rowId: 4, search: 'RIEGO' }, 3, 'abc'),
    'farmId=1&limit=3&eventType=IRRIGATION_EVENT&eventType=HARVEST_EVENT&rowId=4&search=RIEGO&searchType=IRRIGATION_EVENT&cursor=abc');
  assert.deepEqual(searchedTypes('sin coincidencias'), []);
});

test('demo events use the block of the row, match the search in names and text, and go from newest to oldest', () => {
  const events = [
    event(1, '2026-10-01T10:00:00Z', { notes: 'Poda' }),
    event(2, '2026-10-02T10:00:00Z', { block: undefined, row: { id: 9, rowCode: 'S-1', block } }),
    event(3, '2026-10-02T10:00:00Z', { eventType: 'IRRIGATION_EVENT' }),
  ];
  const ids = (filters: Parameters<typeof filterEvents>[1]) => filterEvents(events, filters).map(item => item.id);
  assert.deepEqual(ids({}), [3, 2, 1]);
  assert.deepEqual(ids({ blockId: 3, eventTypes: ['HANDLING_EVENT'] }), [2, 1]);
  assert.deepEqual(ids({ fieldId: 8 }), []);
  assert.deepEqual(ids({ rowId: 9 }), [2]);
  assert.deepEqual(ids({ search: 'poda' }), [1]);
  assert.deepEqual(ids({ search: 'riego' }), [3]);
  assert.deepEqual(ids({ search: 'n-1' }), [3, 2, 1]);
  assert.deepEqual(ids({ from: '2026-10-02T00:00:00Z' }), [3, 2]);
  // The bounds have milliseconds and the events may not.
  assert.deepEqual(filterEvents([event(4, '2026-10-02T04:59:59Z')], { to: '2026-10-02T04:59:59.999Z' }).length, 1);
});

test('reading everything follows the cursor until the last page', async () => {
  const cursors: (string | undefined)[] = [];
  const events = await readAllEvents(async cursor => {
    cursors.push(cursor);
    return { events: [event(cursors.length, '2026-10-01T10:00:00Z')], nextCursor: cursors.length < 3 ? `c${cursors.length}` : null, total: null };
  });
  assert.deepEqual(events.map(item => item.id), [1, 2, 3]);
  assert.deepEqual(cursors, [undefined, 'c1', 'c2']);
});
