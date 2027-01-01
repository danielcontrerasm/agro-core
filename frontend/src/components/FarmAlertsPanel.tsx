import { useEffect, useState } from 'react';
import { ArrowRight, Bug, Droplets, FlaskConical, Leaf, Wheat } from 'lucide-react';
import { useApp } from '../context';
import { api } from '../lib/api';
import { readDemo } from '../lib/demo';
import { buildFarmAlerts, farmAlertKindLabels, sortFarmAlerts, type FarmAlert, type FarmAlertKind } from '../lib/farmAlerts';
import { interpretAnalysis, readFertilizationDemo } from '../lib/fertilization';
import { addDemoMonitoringAlert, monitoringApi, type MonitoringAlert } from '../lib/inspection-monitoring';
import { demoInspections, inspectionDemoKey, loadSanitaryProblemsDemo, type Inspection } from '../lib/inspections';
import { readIrrigationDemo } from '../lib/irrigation';
import { Badge, Empty, Loading, Notice, Panel } from './ui';
import './ai-models.css';

const kindIcons: Record<FarmAlertKind, typeof Bug> = { DISEASE: Leaf, PEST: Bug, NUTRIENT: FlaskConical, IRRIGATION: Droplets, HARVEST: Wheat };
const kindColors: Record<FarmAlertKind, string> = { DISEASE: 'orange', PEST: 'orange', NUTRIENT: 'green', IRRIGATION: 'blue', HARVEST: 'gold' };
const kinds = Object.keys(farmAlertKindLabels) as FarmAlertKind[];
const sourceLabels: Record<FarmAlertKind, string> = {
  DISEASE: 'una inspección con plantas afectadas', PEST: 'un conteo de plagas', NUTRIENT: 'un análisis de suelo o foliar',
  IRRIGATION: 'un sector con límites y su humedad', HARVEST: 'las cosechas de cada semana',
};

export default function FarmAlertsPanel({ selectedBlockId, predictions, version }: {
  selectedBlockId: number; predictions: FarmAlert[]; version: number;
}) {
  const { data, farmId, mode, navigate, date } = useApp();
  const [alerts, setAlerts] = useState<FarmAlert[]>();
  const [error, setError] = useState('');
  const [kind, setKind] = useState<FarmAlertKind | 'ALL'>('ALL');

  useEffect(() => {
    let active = true;
    setAlerts(undefined);
    setError('');
    const crops = new Map(data.blocks.map(block => [block.id, block.crop]));
    const load = async () => {
      const demo = mode === 'demo';
      let inspections: Inspection[];
      let monitoringAlerts: MonitoringAlert[];
      if (demo) {
        const monitored = readDemo<Inspection[]>(inspectionDemoKey, demoInspections())
          .filter(record => record.farmId === farmId).map(addDemoMonitoringAlert);
        inspections = monitored;
        monitoringAlerts = monitored.flatMap(record => record.demoMonitoringAlert
          ? [{ ...record.demoMonitoringAlert, inspectionCanceledAt: record.canceledAt }] : []);
      } else {
        [inspections, monitoringAlerts] = await Promise.all([api.inspections(farmId), monitoringApi.alerts(farmId)]);
      }
      const [problems, fertilization, irrigation] = demo
        ? [loadSanitaryProblemsDemo(), readFertilizationDemo(), readIrrigationDemo()]
        : await Promise.all([api.sanitaryProblems(farmId), api.fertilization(farmId), api.irrigationAlertSources(farmId)]);
      return buildFarmAlerts({
        blocks: data.blocks, problems, monitoringAlerts, inspections,
        analyses: fertilization.analyses,
        interpret: analysis => interpretAnalysis(analysis, crops.get(analysis.blockId), demo),
        sectors: irrigation.sectors, waterBalances: irrigation.waterBalances ?? [], today: date,
      });
    };
    load().then(result => { if (active) setAlerts(result); })
      .catch(failure => { if (active) setError(failure instanceof Error ? failure.message : 'No se pudieron cargar las alertas.'); });
    return () => { active = false; };
  }, [farmId, mode, date, data.blocks, version]);

  const inScope = sortFarmAlerts([...alerts ?? [], ...predictions]).filter(alert => !selectedBlockId || alert.blockId === selectedBlockId);
  const visible = inScope.filter(alert => kind === 'ALL' || alert.kind === kind);
  const count = (value: FarmAlertKind) => inScope.filter(alert => alert.kind === value).length;

  return <Panel title="Alertas y recomendaciones">
    <div className="toolbar"><div className="tabs scroll-tabs">
      <button className={kind === 'ALL' ? 'active' : ''} aria-pressed={kind === 'ALL'} onClick={() => setKind('ALL')}>Todas ({inScope.length})</button>
      {kinds.map(value => <button key={value} className={kind === value ? 'active' : ''} aria-pressed={kind === value} onClick={() => setKind(value)}>
        {farmAlertKindLabels[value]} ({count(value)})</button>)}
    </div></div>
    {error ? <Notice>{error}</Notice> : !alerts ? <Loading /> : !visible.length
      ? <>
        <Empty title="Sin alertas activas" description="Ningún registro de la selección supera un límite. Una alerta aparece sola cuando registras datos que lo cruzan." />
        <p><strong>Qué puedes registrar:</strong></p>
        <ul className="farm-alert-sources">{kinds.filter(value => kind === 'ALL' || value === kind).map(value => <li key={value}>
          {farmAlertKindLabels[value]}: {sourceLabels[value]}</li>)}</ul>
      </>
      : visible.map(alert => {
        const Icon = kindIcons[alert.kind];
        return <div key={alert.id} className="activity-detail-section">
          <span className={`icon-tile ${kindColors[alert.kind]}`}><Icon size={18} /></span>
          <div>
            <strong>{alert.blockCode} · {alert.title}</strong>{' '}
            <Badge tone={alert.level === 'HIGH' ? 'red' : 'orange'}>{alert.level === 'HIGH' ? 'Prioridad alta' : 'Revisar'}</Badge>{' '}
            {alert.prediction && <Badge tone="blue">Predicción</Badge>}
            <p>{alert.detail}</p>
            <p><strong>Recomendación:</strong> {alert.recommendation}</p>
            <button className="text-button" onClick={() => navigate(alert.target)}>Ir a {farmAlertKindLabels[alert.kind].toLowerCase()}<ArrowRight size={14} /></button>
          </div>
        </div>;
      })}
    <p className="muted">Las alertas salen de reglas sobre tus registros. Las marcadas como «Predicción» vienen de una estimación y pueden fallar. Las dosis y tratamientos requieren revisión del agrónomo.</p>
  </Panel>;
}
