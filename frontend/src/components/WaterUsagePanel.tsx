import { useEffect, useMemo, useState } from 'react';
import { Download } from 'lucide-react';
import { useApp } from '../context';
import { api } from '../lib/api';
import { demoWaterUsageReport, summarizeWaterUsage, type WaterUsageReport } from '../lib/analytics';
import { number } from '../lib/domain';
import { blocksInScope, type ReportFilters } from '../lib/farm-report';
import { readIrrigationDemo } from '../lib/irrigation';
import { downloadCsv } from './AdministrationUI';
import { Badge, Empty, Loading, Notice, Panel } from './ui';

const reportPercent = (value: number | null) => value == null ? 'Sin plan' : `${number(value, 1)}%`;

export default function WaterUsagePanel({ filters, onReady }: { filters: ReportFilters; onReady: (ready: boolean) => void }) {
  const { mode, farmId, data, notify } = useApp();
  const { from, until, fieldId, blockId } = filters;
  const [selectedSector, setSelectedSector] = useState(0);
  const [report, setReport] = useState<WaterUsageReport>();
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  useEffect(() => {
    setReport(undefined);
    let active = true;
    setLoading(true); setError('');
    const load = async () => {
      try {
        const result = mode === 'demo' ? demoWaterUsageReport(readIrrigationDemo(), data.blocks, from, until) : await api.waterUsageAnalytics(farmId, from, until);
        if (active) setReport(result);
      } catch (failure) {
        if (active) setError(failure instanceof Error ? failure.message : 'No se pudo cargar el consumo de agua.');
      } finally { if (active) setLoading(false); }
    };
    void load();
    return () => { active = false; };
  }, [data.blocks, farmId, from, mode, until]);
  const ready = !loading && Boolean(report);
  useEffect(() => { onReady(ready); return () => onReady(false); }, [ready, onReady]);
  const scopedSectors = useMemo(() => {
    const blockIds = new Set(blocksInScope(data.blocks, { fieldId, blockId }).map(block => block.id));
    return report?.sectors.filter(sector => blockIds.has(sector.blockId)) ?? [];
  }, [blockId, data.blocks, fieldId, report]);
  // A sector outside the current field or block stops applying.
  const sectorId = scopedSectors.some(sector => sector.sectorId === selectedSector) ? selectedSector : 0;
  const sectors = useMemo(() => scopedSectors.filter(sector => !sectorId || sector.sectorId === sectorId), [scopedSectors, sectorId]);
  const summary = useMemo(() => summarizeWaterUsage(sectors), [sectors]);

  function exportCsv() {
    downloadCsv(`agrovision-${mode === 'demo' ? 'demo-' : ''}consumo-agua-${from}-${until}.csv`, [
      ['Sector', 'Bloque', 'Área (ha)', 'Planificado (m³)', 'Aplicado (m³)', 'Medido (m³)', 'Estimado (m³)', 'Lluvia (mm)', 'Requerido (m³)', 'Déficit (mm)', 'Humedad promedio', 'Cumplimiento (%)'],
      ...sectors.map(sector => [sector.sectorName, sector.blockCode, sector.areaHa, sector.plannedVolumeM3, sector.actualVolumeM3, sector.measuredVolumeM3, sector.estimatedVolumeM3, sector.rainfallMm, sector.requiredVolumeM3, sector.deficitMm, sector.moistureAverage == null ? '' : `${sector.moistureAverage} ${sector.moistureUnit ?? ''}`, sector.coveragePercent ?? '']),
    ]);
    notify(`Exportados ${sectors.length} sectores${mode === 'demo' ? ' de demostración' : ''}.`);
  }

  return <Panel title="Consumo y balance de agua" action={<div className="water-report-actions"><Badge tone="blue">{from} → {until}</Badge><button className="button secondary small" onClick={exportCsv} disabled={loading || !report || !sectors.length}><Download size={14} />Exportar consumo</button></div>} className="water-analytics-panel">
    <Notice>Compara el volumen planificado con la ejecución real y separa consumos medidos por contador de estimaciones por caudal. La lluvia y el déficit provienen de los balances registrados; no son una recomendación automática.</Notice>
    <div className="record-filters water-report-filters"><label>Sector<select aria-label="Filtrar sector" value={sectorId} onChange={event => setSelectedSector(Number(event.target.value))}>
      <option value={0}>Todos los sectores</option>{scopedSectors.map(sector => <option key={sector.sectorId} value={sector.sectorId}>{sector.sectorName} · {sector.blockCode}</option>)}
    </select></label></div>
    {error && <p className="form-error" role="alert">{error}</p>}
    {loading ? <Loading /> : report && <><div className="water-analytics-kpis"><div><span>Planificado</span><strong>{number(summary.plannedVolumeM3, 2)} m³</strong><small>{summary.plannedPlanCount} planes</small></div><div><span>Aplicado</span><strong>{number(summary.actualVolumeM3, 2)} m³</strong><small>{summary.executedPlanCount} planes ejecutados</small></div><div><span>Medido</span><strong>{number(summary.measuredVolumeM3, 2)} m³</strong><small>{summary.meteredExecutionCount} ejecuciones</small></div><div><span>Estimado</span><strong>{number(summary.estimatedVolumeM3, 2)} m³</strong><small>{summary.estimatedExecutionCount} ejecuciones</small></div><div><span>Lluvia acumulada</span><strong>{number(summary.rainfallMm, 1)} mm</strong><small>{summary.moistureReadingCount} lecturas de humedad</small></div><div><span>Déficit registrado</span><strong>{number(summary.deficitMm, 1)} mm</strong><small>{reportPercent(summary.balanceCoveragePercent)} del requerido aplicado en balance</small></div></div><div className="table-wrap water-report-table"><table><thead><tr><th>Sector / bloque</th><th>Planificado</th><th>Aplicado</th><th>Medido / estimado</th><th>Lluvia / requerido</th><th>Déficit</th><th>Humedad</th><th>Cumplimiento</th></tr></thead><tbody>{sectors.map(sector => <tr key={sector.sectorId}><td><strong>{sector.sectorName}</strong><small className="table-subtitle">{sector.blockCode} · {sector.areaHa == null ? 'Área sin dato' : `${number(sector.areaHa, 2)} ha`}</small></td><td>{number(sector.plannedVolumeM3, 2)} m³<small className="table-subtitle">{sector.plannedPlanCount} planes</small></td><td>{number(sector.actualVolumeM3, 2)} m³<small className="table-subtitle">{sector.executedPlanCount} planes ejecutados</small></td><td>{number(sector.measuredVolumeM3, 2)} / {number(sector.estimatedVolumeM3, 2)} m³<small className="table-subtitle">{sector.meteredExecutionCount} medido · {sector.estimatedExecutionCount} estimado</small></td><td>{number(sector.rainfallMm, 1)} mm<small className="table-subtitle">Requerido: {number(sector.requiredVolumeM3, 2)} m³</small></td><td>{number(sector.deficitMm, 1)} mm<small className="table-subtitle">{reportPercent(sector.balanceCoveragePercent)} del balance</small></td><td>{sector.moistureAverage == null ? 'Sin dato' : `${number(sector.moistureAverage, 2)} ${sector.moistureUnit ?? ''}`}<small className="table-subtitle">{sector.moistureReadingCount} lecturas</small></td><td>{reportPercent(sector.coveragePercent)}<small className="table-subtitle">Varianza: {sector.varianceM3 >= 0 ? '+' : ''}{number(sector.varianceM3, 2)} m³</small></td></tr>)}</tbody></table>{!sectors.length && <Empty title="Sin datos de consumo" description="No hay planes, ejecuciones o sectores para este periodo y filtro." />}</div><div className="table-pagination"><span>{sectors.length} sectores analizados</span><span>Aplicado = ejecuciones registradas; medido y estimado conservan el origen del volumen.</span></div></>}
  </Panel>;
}
