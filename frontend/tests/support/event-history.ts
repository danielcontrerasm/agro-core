import type { Page } from '@playwright/test';

/** Answers the event history like the API. Call it after the general API route, because the last route wins. */
export async function mockEventHistory(page: Page, events: { id: number; eventType: string; [field: string]: unknown }[] = []) {
  const requests: URLSearchParams[] = [];
  await page.route('**/api/v1/events/history?**', route => {
    const query = new URL(route.request().url()).searchParams;
    requests.push(query);
    const types = query.getAll('eventType');
    const matching = events.filter(event => !types.length || types.includes(event.eventType));
    const start = Number(query.get('cursor') ?? 0);
    const end = start + Number(query.get('limit') ?? 50);
    return route.fulfill({ json: { events: matching.slice(start, end), nextCursor: end < matching.length ? String(end) : null,
      total: query.has('cursor') ? null : matching.length } });
  });
  return requests;
}
