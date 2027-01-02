import test from 'node:test';
import assert from 'node:assert/strict';
import { demoFarmReport, type FarmReport, type FinanceReport } from './farm-report.ts';
import { indicatorChangeText, indicatorReading, lastMonthIsPartial, reportIndicators, reportNews, trendReading } from './report-insights.ts';
import type { Inspection } from './inspections.ts';
import type { ProductionRecord } from './production.ts';
import type { Block, Task } from './types.ts';

const farm = { id: 1, name: 'Finca QA' };
const north = { id: 1, name: 'Norte', farm };
const south = { id: 2, name: 'Sur', farm };
const blocks: Block[] = [{ id: 1, code: 'A', field: north, crop: 'banana', areaHa: 2 }, { id: 2, code: 'A', field: south, crop: 'banana', areaHa: 2 }];
const problems = [['SIGATOKA', 'Sigatoka negra'], ['MOKO', 'Moko'], ['FUSARIUM', 'Marchitez por Fusarium'], ['WEEVILS', 'Picudos']];
const today = '2026-11-02';

const cut = (date: string, harvestedQuantity: number, values: Partial<ProductionRecord> = {}) => ({ id: 1, recordType: 'HARVEST', recordedAt: `${date}T12:00:00Z`,
  actualHarvestDate: date, blockId: 1, harvestedQuantity, yieldUnit: 'kg', ...values }) as ProductionRecord;
let visitId = 0;
const visit = (date: string, problemCode: string, affectedPlants: number, values: Partial<Inspection> = {}) => ({ id: ++visitId, farmId: 1, blockId: 1, problemCode,
  problemName: problems.find(([code]) => code === problemCode)![1], inspectedAt: `${date}T12:00:00Z`, inspectedPlants: 100, affectedPlants, severityPercent: 10,
  assessmentStatus: 'CONFIRMED', resolved: false, nextVisit: '2026-12-31', version: 0, ...values }) as Inspection;

function report(values: { harvests?: ProductionRecord[]; inspections?: Inspection[]; tasks?: Task[]; until?: string } = {}): FarmReport {
  return demoFarmReport({
    data: { farms: [farm], fields: [north, south], blocks, rows: [], events: [] }, harvests: values.harvests ?? [], inspections: values.inspections ?? [],
    problems: problems.map(([code, name]) => ({ code, name, category: 'DISEASE', active: true })), tasks: values.tasks ?? [], prevention: [],
    irrigation: { sectors: [], measurements: [], plans: [], executions: [] },
  }, { from: '2026-10-01', until: values.until ?? '2026-10-31', fieldId: 0, blockId: 0 }, today);
}
const news = (value: FarmReport) => reportNews(value, reportIndicators(value));
const indicator = (value: FarmReport, key: string) => reportIndicators(value).find(item => item.key === key)!;

test('a change is good or bad by its goal, and small ones are stable', () => {
  const reading = (current: number | null, previous: number | null, goal: 1 | -1 | 0, inPoints = false) => indicatorReading({ current, previous, goal, inPoints });
  assert.equal(reading(110, 100, 1), 'better');
  assert.equal(reading(110, 100, -1), 'worse');
  assert.equal(reading(110, 100, 0), 'neutral');
  assert.equal(reading(100.9, 100, 1), 'stable');
  assert.equal(reading(4.2, 4, -1, true), 'stable');
  assert.equal(reading(4.4, 4, -1, true), 'worse');
  assert.equal(reading(-50, -100, 1), 'better');
  assert.equal(reading(5, 0, 1), 'unknown');
  assert.equal(reading(5, 0, -1, true), 'worse');
  assert.equal(reading(null, 4, -1, true), 'unknown');
  assert.equal(indicatorReading({ current: 0.1, previous: 0, goal: -1, inPoints: true, sensitive: true }), 'worse');
  assert.equal(indicatorReading({ current: 0, previous: 0, goal: -1, inPoints: true, sensitive: true }), 'stable');
  assert.equal(indicatorChangeText({ current: 4.4, previous: 4, inPoints: true }), '+0,4 puntos');
});

test('an empty farm has no invented news or readings', () => {
  const empty = report();
  assert.deepEqual(news(empty), { headline: 'No hay cosechas en este periodo', good: [], attention: [{ name: 'Bloques sin inspección', text: '2 de 2 en el periodo.' }], moreAttention: 0 });
  assert.ok(reportIndicators(empty).every(item => indicatorReading(item) === 'unknown'));
  assert.match(trendReading(indicator(empty, 'incidence'), empty.until), /No hay datos suficientes.*Aún no hay dos meses completos/);
});

test('Moko and the overdue visits go before the other alerts, and a rising problem reaches the headline', () => {
  const value = report({
    harvests: [cut('2026-10-05', 90), cut('2026-09-05', 100)],
    inspections: [visit('2026-10-05', 'MOKO', 1), visit('2026-10-05', 'FUSARIUM', 0), visit('2026-10-05', 'SIGATOKA', 9, { nextVisit: '2026-10-31' }),
      visit('2026-09-05', 'SIGATOKA', 4), visit('2026-10-06', 'WEEVILS', 2), visit('2026-09-06', 'WEEVILS', 1)],
  });
  const { headline, good, attention, moreAttention } = news(value);
  assert.equal(headline, 'La producción baja 10% y Sigatoka negra aumenta');
  assert.deepEqual(attention.map(item => item.name), ['Moko', 'Visitas vencidas', 'Sigatoka negra', 'Producción']);
  // The yield, the total incidence and the weevils are also worse.
  assert.equal(moreAttention, 3);
  assert.match(attention[0].text, /^1 planta afectada/);
  assert.match(attention[1].text, /1 pendiente hoy\. La más antigua lleva 2 días/);
  assert.match(attention[2].text, /9% \(\+5 puntos\)/);
  assert.deepEqual(good.map(item => item.name), ['Marchitez por Fusarium']);
});

test('a problem that was not inspected is not reported as absent', () => {
  const value = report({ inspections: [visit('2026-10-05', 'FUSARIUM', 50, { assessmentStatus: 'DISCARDED' })] });
  assert.ok(!news(value).good.some(item => item.name.includes('Fusarium')));
});

test('blocks with the same code are told apart by their field and one without harvests is compared', () => {
  const value = report({ harvests: [cut('2026-10-05', 50), cut('2026-09-05', 40), cut('2026-09-06', 70, { blockId: 2 })] });
  assert.deepEqual(indicator(value, 'production').blocks.map(({ name, current, previous }) => [name, current, previous]), [['A · Norte', 50, 40], ['A · Sur', 0, 70]]);
});

test('the trend leaves the incomplete month out of the highest and the lowest', () => {
  const harvests = [cut('2026-08-05', 300), cut('2026-09-05', 100), cut('2026-10-05', 5)];
  assert.equal(lastMonthIsPartial('2026-10-31'), false);
  assert.equal(lastMonthIsPartial('2026-10-15'), true);
  // The costs of a closed month are complete even if the period ends inside it.
  assert.equal(lastMonthIsPartial('2026-10-15', { wholeMonths: true }, today), false);
  assert.equal(lastMonthIsPartial('2026-11-02', { wholeMonths: true }, today), true);
  assert.match(trendReading(indicator(report({ harvests }), 'yield'), '2026-10-31'), /más alto fue agosto de 2026, con 150 kg\/ha, y el más bajo, octubre de 2026/);
  assert.match(trendReading(indicator(report({ harvests, until: '2026-10-15' }), 'yield'), '2026-10-15'), /el más bajo, septiembre de 2026/);
});

test('the costs only take part when the finance report is given, and expenses have no good direction', () => {
  const totals = { expenses: 200, income: 0, margin: -200, entryCount: 1 };
  const finances = { totals, previousTotals: { ...totals, expenses: 100, margin: -100 }, months: [] } as unknown as FinanceReport;
  assert.ok(!reportIndicators(report()).some(item => item.key === 'margin'));
  const indicators = reportIndicators(report(), { finances });
  assert.equal(indicatorReading(indicators.find(item => item.key === 'expenses')!), 'neutral');
  assert.equal(indicatorReading(indicators.find(item => item.key === 'margin')!), 'worse');
});

test('harvests in another unit are not read as a period without harvests', () => {
  const value = report({ harvests: [cut('2026-09-05', 100), cut('2026-10-05', 500, { yieldUnit: 'cajas' })] });
  assert.equal(news(value).headline, 'Se cosecharon 500 cajas');
  assert.equal(indicator(value, 'production').current, 500);
  assert.ok(!news(value).attention.some(item => item.name === 'Producción'));
  const both = report({ harvests: [cut('2026-09-05', 100), cut('2026-10-05', 200), cut('2026-10-05', 500, { yieldUnit: 'cajas' })] });
  assert.equal(news(both).headline, 'La producción en kg sube 100%');
});

test('one affected plant among thousands is never written as zero', () => {
  const moko = report({ inspections: [visit('2026-10-05', 'MOKO', 1, { inspectedPlants: 2500 }), visit('2026-09-05', 'MOKO', 0)] });
  const item = indicator(moko, 'problem-MOKO');
  assert.equal(item.format(item.current!), '<0,1%');
  assert.equal(indicatorReading(item), 'worse');
  assert.equal(indicatorChangeText(item), '<0,1 puntos');
  assert.equal(indicatorChangeText({ current: 0, previous: 0, inPoints: true }), '0 puntos');
});
