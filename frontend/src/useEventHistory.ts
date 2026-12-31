import { useEffect, useRef, useState } from 'react';
import { useApp } from './context';
import { api } from './lib/api';
import { filterEvents, readAllEvents, type EventFilters } from './lib/event-history';
import type { FieldEvent } from './lib/types';

const MAX_PAGE_SIZE = 200;
const SEARCH_DELAY_MS = 300;

interface Loaded { key: string; events: FieldEvent[]; nextCursor: string | null; total: number }

/**
 * Reads the farm events that match the filters, one page at a time. total is undefined until it is known, so that a
 * screen never shows the size of a page as the size of the history.
 */
export function useEventHistory(requested: EventFilters, pageSize = 50, enabled = true) {
  const { mode, farmId, data } = useApp();
  const [search, setSearch] = useState(requested.search);
  useEffect(() => {
    const timer = window.setTimeout(() => setSearch(requested.search), SEARCH_DELAY_MS);
    return () => clearTimeout(timer);
  }, [requested.search]);
  const live = mode === 'live';
  const filters = { ...requested, search: live ? search : requested.search };
  const key = JSON.stringify([farmId, filters, pageSize]);
  const [loaded, setLoaded] = useState<Loaded>();
  const [failure, setFailure] = useState<{ key: string; message: string }>();
  const [loadingMore, setLoadingMore] = useState(false);
  const [attempt, setAttempt] = useState(0);
  const generation = useRef(0);
  const current = loaded?.key === key ? loaded : undefined;

  // data changes when the farm is reloaded or an event is edited, and the history has to follow it.
  useEffect(() => {
    if (!live || !enabled || !farmId) return;
    const request = ++generation.current;
    setLoadingMore(false);
    // A reload keeps the pages that were already open, up to the largest page.
    const limit = Math.min(MAX_PAGE_SIZE, Math.max(pageSize, current?.events.length ?? 0));
    api.eventHistory(farmId, filters, limit).then(page => {
      if (request !== generation.current) return;
      setLoaded({ key, events: page.events, nextCursor: page.nextCursor, total: page.total ?? page.events.length });
      setFailure(undefined);
    }).catch(error => { if (request === generation.current) setFailure({ key, message: messageOf(error) }); });
    return () => { generation.current++; };
  }, [live, enabled, key, data, attempt]);

  async function loadMore() {
    if (!current?.nextCursor || loadingMore) return;
    const request = generation.current;
    setLoadingMore(true);
    try {
      const page = await api.eventHistory(farmId, filters, pageSize, current.nextCursor);
      if (request !== generation.current) return;
      setLoaded({ ...current, events: [...current.events, ...page.events], nextCursor: page.nextCursor });
      setFailure(undefined);
    } catch (error) {
      if (request === generation.current) setFailure({ key, message: messageOf(error) });
    } finally {
      if (request === generation.current) setLoadingMore(false);
    }
  }

  /** Every matching event, for an export. */
  const readAll = () => live
    ? readAllEvents(cursor => api.eventHistory(farmId, filters, MAX_PAGE_SIZE, cursor))
    : Promise.resolve(filterEvents(data.events, filters));
  const retry = () => setAttempt(value => value + 1);
  const error = failure?.key === key ? failure.message : undefined;

  const [demoPages, setDemoPages] = useState({ key, count: 1 });
  if (!live) {
    const matching = enabled ? filterEvents(data.events, filters) : [];
    const pages = demoPages.key === key ? demoPages.count : 1;
    const events = matching.slice(0, pages * pageSize);
    return { events, total: matching.length as number | undefined, loading: false, loadingMore: false, error: undefined,
      hasMore: events.length < matching.length, loadMore: async () => setDemoPages({ key, count: pages + 1 }), retry, readAll };
  }
  return { events: current?.events ?? [], total: current?.total, loading: enabled && !current && !error, loadingMore, error,
    hasMore: Boolean(current?.nextCursor), loadMore, retry, readAll };
}

function messageOf(error: unknown) {
  return error instanceof Error ? error.message : 'No se pudo cargar el historial.';
}
