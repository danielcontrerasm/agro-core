import { useEffect, useRef, useState, type KeyboardEvent, type ReactNode } from 'react';
import { ArrowDown, ArrowUp, Minus } from 'lucide-react';
import { number } from '../lib/domain';
import { monthLabel, monthName } from '../lib/report-format';
import { indicatorChange, indicatorChangeText, indicatorReading, type Reading, type ReportIndicator } from '../lib/report-insights';
import { Badge, Panel } from './ui';

export const chartColors = { main: '#16834f', reference: '#7d8f85', better: '#257de0', worse: '#f47230', stable: '#8a9b91' };
const readingLabels: Record<Reading, string> = { better: 'Mejora', worse: 'Empeora', stable: 'Estable', neutral: 'Cambia', unknown: 'Sin comparación' };
const readingTones: Record<Reading, string> = { better: 'green', worse: 'red', stable: 'neutral', neutral: 'neutral', unknown: 'neutral' };

export function ReadingBadge({ indicator }: { indicator: ReportIndicator }) {
  const reading = indicatorReading(indicator);
  const value = indicatorChange(indicator);
  const Icon = reading === 'stable' || value == null ? Minus : value > 0 ? ArrowUp : ArrowDown;
  return <Badge tone={readingTones[reading]}><Icon size={13} aria-hidden="true" />{readingLabels[reading]}{reading === 'unknown' || reading === 'stable' ? '' : ` ${indicatorChangeText(indicator)}`}</Badge>;
}

/** A panel whose chart can be read as a table. */
export function ChartPanel({ title, note, table, children, className }: { title: string; note: string; table?: ReactNode; children: ReactNode; className?: string }) {
  const [showsTable, setShowsTable] = useState(false);
  return <Panel title={title} className={className} action={table && <button type="button" className="button secondary small" aria-pressed={showsTable} onClick={() => setShowsTable(value => !value)}>Ver datos</button>}>
    <p className="admin-panel-note">{note}</p>
    {showsTable ? table : children}
  </Panel>;
}

function useWidth(initial: number) {
  const element = useRef<HTMLDivElement>(null);
  const [width, setWidth] = useState(initial);
  useEffect(() => {
    const observer = new ResizeObserver(([entry]) => { if (entry.contentRect.width) setWidth(Math.round(entry.contentRect.width)); });
    observer.observe(element.current!);
    return () => observer.disconnect();
  }, []);
  return { element, width };
}

function ticks(low: number, high: number) {
  const rough = (high - low) / 4 || 1;
  const power = 10 ** Math.floor(Math.log10(rough));
  const step = [1, 2, 2.5, 5, 10].find(value => value * power >= rough - 1e-9)! * power;
  const first = Math.floor(low / step + 1e-9);
  const last = Math.max(first + 1, Math.ceil(high / step - 1e-9));
  return Array.from({ length: last - first + 1 }, (_, index) => (first + index) * step);
}

export interface ChartSeries { name: string; color: string; dashed?: boolean; values: (number | null)[] }

/** Joins consecutive months. A month without data leaves a gap instead of looking like a zero. */
function linePath(values: (number | null)[], x: (index: number) => number, y: (value: number) => number) {
  return values.map((value, index) => value == null ? '' : `${index && values[index - 1] != null ? 'L' : 'M'}${x(index)} ${y(value)}`).join('');
}

/** One line per series by month. `max` shares the scale between small charts, which are summarized for screen readers and have no cursor. */
export function MonthChart({ title, months, series, format, axis, band, height = 230, max }: {
  title: string; months: string[]; series: ChartSeries[]; format: (value: number) => string; axis?: (value: number) => string;
  band?: { from: string; until: string }; height?: number; max?: number;
}) {
  const { element, width } = useWidth(max == null ? 640 : 220);
  const [selected, setSelected] = useState<number>();
  const small = max != null;
  const values = series.flatMap(item => item.values).filter(value => value != null);
  const scale = small ? [0, max || 1] : ticks(Math.min(0, ...values), Math.max(0, ...values));
  // Steps such as 0.25 need their decimals, or two lines would have the same label.
  const decimals = [0, 1, 2, 3].find(digits => Math.abs(Number((scale[1] - scale[0]).toFixed(digits)) - (scale[1] - scale[0])) < 1e-9) ?? 3;
  const axisText = axis ?? (value => number(value, decimals));
  const [low, high] = [scale[0], scale.at(-1)!];
  const left = small ? 4 : 12 + 7.5 * Math.max(...scale.map(value => axisText(value).length));
  const bottom = height - 24;
  const slot = (width - left - 8) / months.length;
  const x = (index: number) => left + slot * (index + .5);
  const y = (value: number) => bottom - (bottom - 18) * (value - low) / (high - low);
  const every = small ? months.length - 1 : Math.ceil(months.length / Math.max(1, (width - left) / 58));
  const summary = `${title}. ${series.map(item => `${item.name}: ${months.map((month, index) =>
    `${monthLabel(month)}, ${item.values[index] == null ? 'sin dato' : format(item.values[index]!)}`).join('; ')}`).join('. ')}`;

  function moveWithKeys(event: KeyboardEvent) {
    const current = selected ?? months.length;
    const next = ({ ArrowLeft: current - 1, ArrowRight: selected == null ? 0 : current + 1, Home: 0, End: months.length - 1 } as Record<string, number>)[event.key];
    if (event.key === 'Escape') setSelected(undefined);
    if (next == null) return;
    event.preventDefault();
    setSelected(Math.min(months.length - 1, Math.max(0, next)));
  }

  const inBand = band ? months.map((month, index) => month >= band.from && month <= band.until ? index : -1).filter(index => index >= 0) : [];
  return <div className="report-chart">
    {series.length > 1 && <div className="admin-chart-key" aria-hidden="true">{series.map(item => <span key={item.name}><i style={{ background: item.color }} />{item.name}</span>)}</div>}
    <div ref={element} className="report-chart-plot" {...(small ? { role: 'img', 'aria-label': summary } : {
      role: 'group', tabIndex: 0, 'aria-label': `${title}. Usa las flechas izquierda y derecha para leer cada mes.`, onKeyDown: moveWithKeys,
      onBlur: () => setSelected(undefined), onPointerLeave: () => setSelected(undefined),
      onPointerMove: event => setSelected(Math.min(months.length - 1, Math.max(0, Math.floor((event.clientX - event.currentTarget.getBoundingClientRect().left - left) / slot)))),
    })}>
      <svg viewBox={`0 0 ${width} ${height}`} aria-hidden="true">
        {inBand.length > 0 && <rect className="report-chart-band" x={x(inBand[0]) - slot / 2} y={10} width={slot * inBand.length} height={bottom - 10} />}
        {small ? <path className="report-chart-zero" d={`M0 ${bottom}H${width}`} /> : scale.map(value => <g key={value}>
          <path className={value === 0 ? 'report-chart-zero' : 'report-chart-grid'} d={`M${left} ${y(value)}H${width}`} />
          <text x={left - 8} y={y(value) + 4} textAnchor="end">{axisText(value)}</text>
        </g>)}
        {months.map((month, index) => (months.length - 1 - index) % every === 0 &&
          <text key={month} x={small && index === 0 ? 0 : small ? width : x(index)} y={height - 5} textAnchor={small ? index === 0 ? 'start' : 'end' : 'middle'}>{monthLabel(month)}</text>)}
        {selected != null && <path className="report-chart-cursor" d={`M${x(selected)} 10V${bottom}`} />}
        {series.map(item => <g key={item.name}>
          <path d={linePath(item.values, x, y)} fill="none" stroke={item.color} strokeWidth={2} strokeLinejoin="round" strokeLinecap="round" strokeDasharray={item.dashed ? '5 5' : undefined} />
          {item.values.map((value, index) => value != null && (index === selected || index === months.length - 1 || (item.values[index - 1] ?? item.values[index + 1]) == null)
            && <circle key={months[index]} cx={x(index)} cy={y(value)} r={small ? 3 : 4.5} fill={item.color} stroke="#fff" strokeWidth={small ? 1 : 2} />)}
        </g>)}
      </svg>
      {!small && <div role="status" className="report-chart-tip" hidden={selected == null} style={selected == null ? undefined
        : x(selected) > width / 2 ? { right: width - x(selected) + 10 } : { left: x(selected) + 10 }}>
        {selected != null && <><strong>{monthName(months[selected])}</strong>{series.map(item => <span key={item.name}>{item.name}: {item.values[selected] == null ? 'sin dato' : format(item.values[selected]!)}</span>)}</>}
      </div>}
    </div>
  </div>;
}

/** The shape of the last months. The value and its change are always written next to it. */
export function Sparkline({ values }: { values: (number | null)[] }) {
  const known = values.filter(value => value != null);
  if (known.length < 2) return null;
  const low = Math.min(...known);
  const range = Math.max(...known) - low || 1;
  return <svg className="report-sparkline" viewBox="0 0 100 30" preserveAspectRatio="none" aria-hidden="true">
    <path d={linePath(values, index => 2 + index * 96 / (values.length - 1), value => 26 - (value - low) / range * 22)} fill="none" stroke={chartColors.main} strokeWidth={2} vectorEffect="non-scaling-stroke" strokeLinecap="round" />
  </svg>;
}

type Change = Pick<ReportIndicator, 'current' | 'previous' | 'inPoints' | 'goal' | 'sensitive'> & { key: string | number; name: string };

/** Changes against the previous period. Rows without a comparison are left out. */
export function ChangeBars({ rows, empty }: { rows: Change[]; empty: string }) {
  const changes = rows.flatMap(row => { const value = indicatorChange(row); return value == null ? [] : [{ ...row, value, reading: indicatorReading(row) }]; })
    .sort((first, second) => second.value - first.value);
  if (!changes.length) return <p className="admin-empty-copy">{empty}</p>;
  const peak = Math.max(...changes.map(row => Math.abs(row.value))) || 1;
  const color = (reading: Reading) => reading === 'better' ? chartColors.better : reading === 'worse' ? chartColors.worse : chartColors.stable;
  return <>
    <div className="admin-chart-key" aria-hidden="true">{(['better', 'worse', 'stable'] as const).filter(reading => changes.some(row => row.reading === reading))
      .map(reading => <span key={reading}><i style={{ background: color(reading) }} />{readingLabels[reading]}</span>)}</div>
    <ul className="report-changes">{changes.map(row => <li key={row.key}><span>{row.name}<span className="sr-only">: {readingLabels[row.reading]}</span></span>
      <div aria-hidden="true"><i className={row.value < 0 ? 'falls' : ''} style={{ width: `${Math.abs(row.value) / peak * 50}%`, background: color(row.reading) }} /></div>
      <strong>{indicatorChangeText(row)}</strong></li>)}</ul>
  </>;
}
