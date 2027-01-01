export const farmBusinessTimeZone = 'America/Bogota';

const inputFormat = new Intl.DateTimeFormat('sv-SE', {
  timeZone: farmBusinessTimeZone, year: 'numeric', month: '2-digit', day: '2-digit',
  hour: '2-digit', minute: '2-digit', hourCycle: 'h23',
});

export function farmDateTimeInput(instant = new Date()) {
  return inputFormat.format(instant).replace(' ', 'T');
}

/** The calendar day in Colombia, which differs from the UTC day after 19:00. */
export function farmDay(instant = new Date()) {
  return farmDateTimeInput(instant).slice(0, 10);
}

/** The instants that bound a range of Colombian days. An empty day leaves its side open. */
export function farmDayRange(from: string, until: string) {
  return { from: from && farmInputInstant(`${from}T00:00:00`), to: until && farmInputInstant(`${until}T23:59:59.999`) };
}

export function farmDateText(instant: string, options: Intl.DateTimeFormatOptions = {}) {
  return new Date(instant).toLocaleString('es-CO', { ...options, timeZone: farmBusinessTimeZone });
}

export function farmInputInstant(dateTime: string) {
  // The Colombian civil time used by these forms is UTC−05:00.
  return new Date(`${dateTime}-05:00`).toISOString();
}
