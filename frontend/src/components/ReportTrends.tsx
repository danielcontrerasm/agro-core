import type { FarmReport, FinanceReport } from '../lib/farm-report';
import { number } from '../lib/domain';
import { dateLabel, monthName } from '../lib/report-format';
import { indicatorChangeText, lastMonthIsPartial, reportIndicators, trendReading } from '../lib/report-insights';
import { AdminTable, ExportButton } from './AdministrationUI';
import { ChangeBars, chartColors, ChartPanel, MonthChart, ReadingBadge, Sparkline } from './ReportCharts';
import { LinkButton, Panel } from './ui';

const text = (value: number | null, format: (value: number) => string) => value == null ? 'Sin dato' : format(value);

/** The finance months are complete calendar months, while the last month of the other indicators ends with the period. */
export default function ReportTrends({ report, finances, financeMonths, financeError, onRetryFinances, selectedKey, onSelect, ownTasks, fileName }: {
  report: FarmReport; finances?: FinanceReport; financeMonths?: FinanceReport['months']; financeError?: string;
  onRetryFinances: () => void; selectedKey: string; onSelect: (key: string) => void; ownTasks: boolean; fileName: string;
}) {
  const indicators = reportIndicators(report, { ownTasks, finances: finances && financeMonths && { ...finances, months: financeMonths } })
    .filter(item => item.current != null || item.months.some(month => month.value != null));
  const selected = indicators.find(item => item.key === selectedKey) ?? indicators[0];
  const unit = selected.inPoints ? 'En puntos' : 'En porcentaje';
  const comparable = selected.blocks.filter(block => block.current != null || block.previous != null);
  return <>
    {financeError && <p className="form-error" role="alert">No se pudieron cargar los costos. {financeError} <LinkButton onClick={onRetryFinances}>Reintentar</LinkButton></p>}
    <div className="report-trends">
      <Panel title="Señales de la finca" action={<ExportButton fileName={fileName} rows={[
        ['Indicador', 'Mes', 'Valor'], ...indicators.flatMap(item => item.months.map(month => [item.name, month.month, month.value])),
      ]} />}>
        <p className="admin-panel-note">Elige un indicador para ver su evolución. El cambio compara el periodo con el anterior, del {dateLabel(report.previousFrom)} al {dateLabel(report.previousUntil)}.</p>
        <ul className="report-signals">{indicators.map(item => <li key={item.key}><button type="button" aria-pressed={item.key === selected.key} onClick={() => onSelect(item.key)}>
          <span>{item.name}<small>{text(item.current, item.format)}</small></span><Sparkline values={item.months.map(month => month.value)} /><ReadingBadge indicator={item} />
        </button></li>)}</ul>
      </Panel>
      <div>
        <ChartPanel key={selected.key} title={selected.name} note={`Mes a mes, en los doce meses que terminan con el periodo. La franja marca los meses del periodo.${lastMonthIsPartial(report.until, selected) ? ' El último mes está incompleto.' : ''}`}
          table={<AdminTable headers={['Mes', selected.name]} rows={selected.months.map(month => ({ key: month.month, cells: [monthName(month.month), text(month.value, selected.format)] }))} />}>
          <MonthChart title={`${selected.name} por mes`} months={selected.months.map(month => month.month)} height={280} format={selected.format} axis={selected.axis}
            series={[{ name: selected.name, color: chartColors.main, values: selected.months.map(month => month.value) }]} band={{ from: report.from.slice(0, 7), until: report.until.slice(0, 7) }} />
        </ChartPanel>
        <Panel title="Lectura de la tendencia"><p className="report-reading" aria-live="polite">{trendReading(selected, report.until)}</p></Panel>
        {selected.blocks.length > 0 && <ChartPanel key={`blocks-${selected.key}`} title="Cambio por bloque" note={`${unit}, frente al periodo anterior. Solo aparecen los bloques que se pueden comparar.`}
          table={comparable.length > 0 && <AdminTable headers={['Bloque', 'Este periodo', 'Periodo anterior', 'Cambio']} rows={comparable.map(block => ({ key: block.blockId, cells: [
            block.name, text(block.current, selected.format), text(block.previous, selected.format), indicatorChangeText({ ...block, inPoints: selected.inPoints })] }))} />}>
          <ChangeBars empty="Ningún bloque tiene datos del periodo anterior para comparar." rows={selected.blocks.map(block => ({ ...block, key: block.blockId, inPoints: selected.inPoints, goal: selected.goal }))} />
        </ChartPanel>}
        <ChartPanel title="Registros por mes" note="Cosechas, inspecciones, riegos, aplicaciones y demás actividades registradas."
          table={<AdminTable headers={['Mes', 'Registros']} rows={report.months.map(month => ({ key: month.month, cells: [monthName(month.month), number(month.records)] }))} />}>
          <MonthChart title="Registros por mes" months={report.months.map(month => month.month)} height={180} format={value => `${number(value)} ${value === 1 ? 'registro' : 'registros'}`}
            series={[{ name: 'Registros', color: chartColors.main, values: report.months.map(month => month.records) }]} band={{ from: report.from.slice(0, 7), until: report.until.slice(0, 7) }} />
        </ChartPanel>
      </div>
    </div>
  </>;
}
