import { farmDateText } from './farm-business-date.ts';
import { number } from './domain.ts';
import { change } from './farm-report.ts';
import { unitName } from './harvest-totals.ts';

export const percentText = (value: number | null) => value == null ? 'Sin dato' : `${number(value, 1)}%`;
export const quantity = (value: number, unit: string | null) => `${number(value, 1)} ${unitName(unit)}`;
export const perHectare = (value: number | null, unit: string | null) => value == null ? 'Sin dato' : `${number(value, 1)} ${unitName(unit)}/ha`;
export const dateLabel = (date: string) => farmDateText(`${date}T12:00:00-05:00`, { day: 'numeric', month: 'short', year: 'numeric' });

export function comparison(current: number | null, previous: number | null) {
  const value = change(current, previous);
  return value == null ? 'Sin datos anteriores para comparar' : `${value > 0 ? '+' : ''}${number(value, 1)}% frente al periodo anterior`;
}
