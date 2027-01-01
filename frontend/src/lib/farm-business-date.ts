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

export function farmInputInstant(dateTime: string) {
  // The Colombian civil time used by these forms is UTC−05:00.
  return new Date(`${dateTime}-05:00`).toISOString();
}
