import { BarChart3, Bug, CalendarClock, ClipboardList, MapPin, ShieldCheck } from 'lucide-react';
import { useApp } from '../context';
import { number } from '../lib/domain';
import type { FarmReport, HealthTotals } from '../lib/farm-report';
import { comparison, dateLabel, decimalText, monthLabel, monthName, percentText } from '../lib/report-format';
import { blockNames, isQuarantine } from '../lib/report-insights';
import { AdminTable, Breakdown, ExportButton, Metrics } from './AdministrationUI';
import { ChangeBars, chartColors, ChartPanel, MonthChart } from './ReportCharts';
import { Badge, Notice, Panel } from './ui';

const categoryLabels = { DISEASE: 'Enfermedad', PEST: 'Plaga' };
// One hue from light to dark. The text turns white on the last two.
const heatColors = ['#fff1e8', '#fdd9c3', '#f9b68f', '#ee8a55', '#cf5d23', '#9c3d0e'];

function IncidenceHeatmap({ report }: { report: FarmReport }) {
  const { blocks } = report.health;
  const months = report.months.map(month => month.month);
  const names = blockNames(report);
  const inspected = blocks.filter(block => block.months.some(month => month.incidencePercent != null));
  const values = inspected.flatMap(block => block.months.flatMap(month => month.incidencePercent ?? []));
  const [low, high] = [Math.min(...values), Math.max(...values)];
  const level = (value: number) => high === low ? (value > 0 ? 2 : 0) : Math.min(heatColors.length - 1, Math.floor((value - low) / (high - low) * heatColors.length));
  if (!inspected.length) return <p className="admin-empty-copy">No hay inspecciones en los doce meses que terminan con el periodo.</p>;
  return <>
    <div className="table-wrap report-heatmap" tabIndex={0} role="region" aria-label="Incidencia por bloque y mes"><table>
      <thead><tr><th scope="col">Bloque</th>{months.map(month => <th scope="col" key={month}>{monthLabel(month)}</th>)}</tr></thead>
      <tbody>{inspected.map(block => <tr key={block.blockId}><th scope="row">{names.get(block.blockId)}</th>{block.months.map(month => {
        const value = month.incidencePercent;
        const title = `${names.get(block.blockId)} · ${monthName(month.month)} · ${value == null ? 'sin inspecciones' : `${percentText(value)}, ${number(month.affectedPlants)} de ${number(month.inspectedPlants)} plantas`}`;
        return <td key={month.month} title={title} style={value == null ? undefined : { background: heatColors[level(value)], color: level(value) > 3 ? '#fff' : '#192a24' }}>{value == null ? '—' : decimalText(value)}</td>;
      })}</tr>)}</tbody>
    </table></div>
    {inspected.length < blocks.length && <p className="admin-panel-note">Bloques sin inspecciones en estos meses: {number(blocks.length - inspected.length)} de {number(blocks.length)}.</p>}
  </>;
}

export default function ReportHealth({ report, fileName }: { report: FarmReport; fileName: string }) {
  const { openInspection } = useApp();
  const { current, previous, blocks, overdueVisits } = report.health;
  const names = blockNames(report);
  const prevention = report.prevention.current;
  const months = report.months.map(month => month.month);
  const problems = report.health.problems.filter(row => row.totals.inspections > 0);
  const followed = report.health.problems.filter(row => row.months.some(month => month.incidencePercent != null));
  const peak = Math.max(0, ...followed.flatMap(row => row.months.map(month => month.incidencePercent ?? 0)));
  const uninspected = blocks.filter(row => row.totals.inspections === 0).length;
  const exported = (section: string, name: string, totals: HealthTotals) => [section, name, totals.inspections, totals.discarded,
    totals.inspectedPlants, totals.affectedPlants, totals.incidencePercent, totals.averageSeverityPercent];
  const cells = (totals: HealthTotals) => [number(totals.inspections), totals.inspectedPlants ? `${number(totals.affectedPlants)} de ${number(totals.inspectedPlants)}` : '—',
    percentText(totals.incidencePercent), percentText(totals.averageSeverityPercent)];
  return <>
    <Metrics items={[
      { label: 'Inspecciones', value: number(current.inspections), note: current.discarded ? `${number(current.discarded)} con sospecha descartada` : comparison(current.inspections, previous.inspections), icon: ClipboardList, tone: 'blue' },
      { label: 'Incidencia', value: percentText(current.incidencePercent), note: previous.incidencePercent == null ? 'Sin datos anteriores para comparar' : `Periodo anterior: ${percentText(previous.incidencePercent)}`, icon: Bug, tone: 'gold' },
      { label: 'Severidad promedio', value: percentText(current.averageSeverityPercent), note: 'Promedio de las inspecciones', icon: BarChart3 },
      { label: 'Bloques sin inspección', value: `${number(uninspected)} de ${number(blocks.length)}`, note: 'En el periodo seleccionado', icon: MapPin, tone: uninspected ? 'gold' : 'green' },
      { label: 'Visitas vencidas', value: number(overdueVisits.length), note: 'Pendientes a la fecha de hoy', icon: CalendarClock, tone: overdueVisits.length ? 'red' : 'green' },
      { label: 'Prevención cumplida', value: percentText(prevention.completedPercent), note: `${number(prevention.completed)} de ${number(prevention.scheduled)} medidas programadas`, icon: ShieldCheck },
    ]} />
    <Notice>La incidencia es el total de plantas afectadas sobre el total de inspeccionadas. Se excluyen las inspecciones anuladas y las sospechas descartadas.</Notice>
    <Panel title="Visitas vencidas" className="report-overdue">
      {overdueVisits.length ? <AdminTable headers={['Bloque', 'Problema', 'Fecha prevista', 'Atraso', 'Seguimiento']} rows={overdueVisits.map(visit => ({ key: visit.inspectionId, cells: [
        names.get(visit.blockId), visit.problemName, dateLabel(visit.dueDate), <Badge tone="red">{number(visit.daysOverdue)} {visit.daysOverdue === 1 ? 'día' : 'días'}</Badge>,
        <button className="text-button" onClick={() => openInspection(visit.inspectionId)}>Abrir inspección</button>,
      ] }))} /> : <p className="admin-empty-copy">No hay visitas de seguimiento vencidas.</p>}
    </Panel>
    <div className="report-wide-grid">
      <ChartPanel title="Evolución por enfermedad y plaga" note="Plantas afectadas de las inspeccionadas en los doce meses que terminan con el periodo. Todas las gráficas usan la misma escala. Junto al nombre, el valor del periodo."
        table={followed.length > 0 && <AdminTable headers={['Mes', ...followed.map(row => row.problemName)]} rows={months.map((month, index) => ({ key: month, cells: [
          monthName(month), ...followed.map(row => percentText(row.months[index].incidencePercent))] }))} />}>
        {followed.length ? <div className="report-minis">{followed.map(row => <div key={row.problemCode}>
          <h4><span>{row.problemName}<small>{categoryLabels[row.category]}</small></span><strong>{percentText(row.totals.incidencePercent)}</strong></h4>
          <MonthChart title={`Incidencia de ${row.problemName} por mes`} months={months} height={104} max={peak * 1.1}
            series={[{ name: 'Incidencia', color: chartColors.main, values: row.months.map(month => month.incidencePercent) }]} format={value => percentText(value)} />
        </div>)}</div> : <p className="admin-empty-copy">No hay inspecciones en los doce meses que terminan con el periodo.</p>}
      </ChartPanel>
      <div className="report-stack">
        <Panel title="Qué sube y qué baja">
          <p className="admin-panel-note">Cambio de la incidencia en puntos, frente al periodo anterior.</p>
          <ChangeBars empty="Ningún problema tiene inspecciones en los dos periodos." rows={report.health.problems.map(row => ({ key: row.problemCode, name: row.problemName,
            current: row.totals.incidencePercent, previous: row.previous.incidencePercent, inPoints: true, goal: -1, sensitive: isQuarantine(row.problemCode) }))} />
        </Panel>
        <Panel title="Estado de los hallazgos">
          <p className="admin-panel-note">Resultado de las inspecciones del periodo.</p>
          {current.inspections ? <Breakdown value={number(current.inspections)} label={current.inspections === 1 ? 'inspección' : 'inspecciones'} entries={[
            { name: 'Confirmados', value: current.confirmed }, { name: 'Descartados', value: current.discarded },
            { name: 'Sospechosos', value: current.inspections - current.confirmed - current.discarded },
          ]} /> : <p className="admin-empty-copy">No hay inspecciones en este periodo.</p>}
        </Panel>
      </div>
    </div>
    <Panel title="Incidencia por bloque y mes">
      <p className="admin-panel-note">Porcentaje de plantas afectadas. Un tono más oscuro indica mayor incidencia.</p>
      <IncidenceHeatmap report={report} />
    </Panel>
    <div className="admin-lower-grid">
      <Panel title="Incidencia por problema">
        {problems.length ? <AdminTable headers={['Problema', 'Inspecciones', 'Plantas afectadas', 'Incidencia', 'Severidad']}
          rows={problems.map(row => ({ key: row.problemCode, cells: [row.problemName, ...cells(row.totals)] }))} /> : <p className="admin-empty-copy">No hay inspecciones en este periodo.</p>}
      </Panel>
      <Panel title="Incidencia por bloque" action={<ExportButton fileName={fileName} rows={[
        ['Grupo', 'Nombre', 'Inspecciones', 'Descartadas', 'Plantas inspeccionadas', 'Plantas afectadas', 'Incidencia (%)', 'Severidad promedio (%)'],
        ...problems.map(row => exported('Problema', row.problemName, row.totals)), ...blocks.map(row => exported('Bloque', names.get(row.blockId)!, row.totals)),
      ]} />}>
        <AdminTable headers={['Bloque', 'Inspecciones', 'Plantas afectadas', 'Incidencia', 'Severidad']} rows={blocks.map(row => ({ key: row.blockId, cells: [
          <>{row.blockCode}<small>{row.fieldName}</small></>, ...cells(row.totals),
        ] }))} />
      </Panel>
    </div>
  </>;
}
