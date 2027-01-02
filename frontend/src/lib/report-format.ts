import { farmDateText } from './farm-business-date.ts';
import { number } from './domain.ts';
import { change } from './farm-report.ts';
import { unitName } from './harvest-totals.ts';

/** A small value is not a zero: one plant with Moko among thousands has to be visible. */
export const decimalText = (value: number) => value !== 0 && Math.abs(value) < 0.05 ? '<0,1' : number(value, 1);
export const changeText = (value: number, unit: string) => `${Math.abs(value) < 0.05 ? '' : value > 0 ? '+' : ''}${decimalText(value)}${unit}`;
export const percentText = (value: number | null) => value == null ? 'Sin dato' : `${decimalText(value)}%`;
export const quantity = (value: number, unit: string | null) => `${number(value, 1)} ${unitName(unit)}`;
export const perHectare = (value: number | null, unit: string | null) => value == null ? 'Sin dato' : `${number(value, 1)} ${unitName(unit)}/ha`;
export const dateLabel = (date: string) => farmDateText(`${date}T12:00:00-05:00`, { day: 'numeric', month: 'short', year: 'numeric' });

export const monthLabel = (month: string) => `${new Date(`${month}-15T12:00:00`).toLocaleDateString('es-CO', { month: 'short' })} ${month.slice(2, 4)}`;
export const monthName = (month: string) => new Date(`${month}-15T12:00:00`).toLocaleDateString('es-CO', { month: 'long', year: 'numeric' });

export function comparison(current: number | null, previous: number | null) {
  const value = change(current, previous);
  return value == null ? 'Sin datos anteriores para comparar' : `${changeText(value, '%')} frente al periodo anterior`;
}
