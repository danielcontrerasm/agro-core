import { eventLabels } from './domain.ts';
import type { EventType, FieldEvent } from './types';

/** Empty values do not filter. from and to are instants in ISO format. */
export interface EventFilters {
  eventTypes?: EventType[]; fieldId?: number; blockId?: number; rowId?: number; from?: string; to?: string; search?: string;
}

/** Events from newest to oldest. Only the first page has the total. */
export interface EventPage { events: FieldEvent[]; nextCursor: string | null; total: number | null }

const lower = (text: string) => text.toLocaleLowerCase('es');

/** The server does not know the Spanish activity names, so it receives the types whose name matches the search. */
export function searchedTypes(search: string): EventType[] {
  return (Object.keys(eventLabels) as EventType[]).filter(type => lower(eventLabels[type]).includes(lower(search)));
}

export function eventHistoryQuery(farmId: number, filters: EventFilters, limit: number, cursor?: string) {
  const query = new URLSearchParams({ farmId: String(farmId), limit: String(limit) });
  filters.eventTypes?.forEach(type => query.append('eventType', type));
  for (const key of ['fieldId', 'blockId', 'rowId', 'from', 'to'] as const) {
    if (filters[key]) query.set(key, String(filters[key]));
  }
  const search = filters.search?.trim();
  if (search) {
    query.set('search', search.slice(0, 100));
    searchedTypes(search).forEach(type => query.append('searchType', type));
  }
  if (cursor) query.set('cursor', cursor);
  return query.toString();
}

/** Applies in the demo the filters that the server applies with a connected farm. */
export function filterEvents(events: FieldEvent[], filters: EventFilters) {
  const search = lower(filters.search?.trim() ?? '');
  const from = filters.from ? Date.parse(filters.from) : -Infinity;
  const to = filters.to ? Date.parse(filters.to) : Infinity;
  return events.filter(event => {
    const block = event.block ?? event.row?.block;
    return (!filters.eventTypes?.length || filters.eventTypes.includes(event.eventType))
      && (!filters.fieldId || block?.field.id === filters.fieldId)
      && (!filters.blockId || block?.id === filters.blockId)
      && (!filters.rowId || event.row?.id === filters.rowId)
      && Date.parse(event.occurredAt) >= from && Date.parse(event.occurredAt) <= to
      && (!search || lower(eventLabels[event.eventType]).includes(search) || lower(`${event.notes ?? ''} ${block?.code ?? ''}`).includes(search));
  }).sort((first, second) => second.occurredAt.localeCompare(first.occurredAt) || second.id - first.id);
}

export async function readAllEvents(read: (cursor?: string) => Promise<EventPage>) {
  const events: FieldEvent[] = [];
  let cursor: string | undefined;
  do {
    const page = await read(cursor);
    events.push(...page.events);
    cursor = page.nextCursor ?? undefined;
  } while (cursor);
  return events;
}
