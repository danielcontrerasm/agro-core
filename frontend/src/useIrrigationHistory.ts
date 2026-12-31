import { useEffect, useRef, useState } from 'react';
import type { IrrigationPage } from './lib/irrigation';

const PAGE_SIZE = 50;
const MAX_PAGE_SIZE = 200;

type ReadPage<P> = (limit: number, cursor?: string) => Promise<P>;

/**
 * Reads the irrigation plans or executions of a connected farm one page at a time. key identifies the farm and the
 * filter. revision changes when the farm is reloaded or a record is saved, and the open pages have to follow it.
 */
export function useIrrigationHistory<T, P extends IrrigationPage<T>>(key: string, enabled: boolean, revision: unknown, read: ReadPage<P>) {
  const [loaded, setLoaded] = useState<{ key: string; first: P; items: T[]; nextCursor: string | null }>();
  const [failure, setFailure] = useState<{ key: string; message: string }>();
  const [loadingMore, setLoadingMore] = useState(false);
  const [attempt, setAttempt] = useState(0);
  const generation = useRef(0);
  const current = loaded?.key === key ? loaded : undefined;

  useEffect(() => {
    if (!enabled) return;
    const request = ++generation.current;
    setLoadingMore(false);
    // A reload keeps the pages that were already open, up to the largest page.
    read(Math.min(MAX_PAGE_SIZE, Math.max(PAGE_SIZE, current?.items.length ?? 0))).then(page => {
      if (request !== generation.current) return;
      setLoaded({ key, first: page, items: page.items, nextCursor: page.nextCursor });
      setFailure(undefined);
    }).catch(error => { if (request === generation.current) setFailure({ key, message: messageOf(error) }); });
    return () => { generation.current++; };
  }, [enabled, key, revision, attempt]);

  async function loadMore() {
    if (!current?.nextCursor || loadingMore) return;
    const request = generation.current;
    const cursor = current.nextCursor;
    setLoadingMore(true);
    try {
      const page = await read(PAGE_SIZE, cursor);
      if (request !== generation.current) return;
      // A reload may have replaced the list meanwhile. The page only continues a list that still ends at its cursor.
      setLoaded(latest => latest?.key === key && latest.nextCursor === cursor
        ? { ...latest, items: [...latest.items, ...page.items], nextCursor: page.nextCursor } : latest);
      setFailure(undefined);
    } catch (error) {
      if (request === generation.current) setFailure({ key, message: messageOf(error) });
    } finally {
      if (request === generation.current) setLoadingMore(false);
    }
  }

  const error = failure?.key === key ? failure.message : undefined;
  return { items: current?.items ?? [], first: current?.first, loading: !current && !error, loadingMore, error,
    hasMore: Boolean(current?.nextCursor), loadMore, retry: () => setAttempt(value => value + 1) };
}

/** Every record of the selection, for an export. */
export async function readAllPages<T>(read: ReadPage<IrrigationPage<T>>) {
  const items: T[] = [];
  let cursor: string | undefined;
  do {
    const page = await read(MAX_PAGE_SIZE, cursor);
    items.push(...page.items);
    cursor = page.nextCursor ?? undefined;
  } while (cursor);
  return items;
}

function messageOf(error: unknown) {
  return error instanceof Error ? error.message : 'No se pudo cargar el historial de riego.';
}
