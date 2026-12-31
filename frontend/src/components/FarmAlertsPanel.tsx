import { useEffect, useState } from 'react';
import { ArrowRight, Bug, Droplets, FlaskConical, Leaf } from 'lucide-react';
import { useApp } from '../context';
import { api } from '../lib/api';
import { readDemo } from '../lib/demo';
import { buildFarmAlerts, farmAlertKindLabels, type FarmAlert, type FarmAlertKind } from '../lib/farmAlerts';
import { interpretAnalysis, readFertilizationDemo } from '../lib/fertilization';
import { addDemoMonitoringAlert, monitoringApi, type MonitoringAlert } from '../lib/inspection-monitoring';
import { demoInspections, inspectionDemoKey, loadSanitaryProblemsDemo, type Inspection } from '../lib/inspections';
import { readIrrigationDemo } from '../lib/irrigation';
import { Badge, Empty, Loading, Notice, Panel } from './ui';

const kindIcons: Record<FarmAlertKind, typeof Bug> = { DISEASE: Leaf, PEST: Bug, NUTRIENT: FlaskConical, IRRIGATION: Droplets };
const kindColors: Record<FarmAlertKind, string> = { DISEASE: 'orange', PEST: 'orange', NUTRIENT: 'green', IRRIGATION: 'blue' };
const kinds = Object.keys(farmAlertKindLabels) as FarmAlertKind[];

export default function FarmAlertsPanel({ selectedBlockId }: { selectedBlockId: number }) {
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
  }, [farmId, mode, date, data.blocks]);

  const inScope = (alerts ?? []).filter(alert => !selectedBlockId || alert.blockId === selectedBlockId);
  const visible = inScope.filter(alert => kind === 'ALL' || alert.kind === kind);
  const count = (value: FarmAlertKind) => inScope.filter(alert => alert.kind === value).length;

  return <Panel title="Alertas y recomendaciones">
    <div className="toolbar"><div className="tabs scroll-tabs">
      <button className={kind === 'ALL' ? 'active' : ''} aria-pressed={kind === 'ALL'} onClick={() => setKind('ALL')}>Todas ({inScope.length})</button>
      {kinds.map(value => <button key={value} className={kind === value ? 'active' : ''} aria-pressed={kind === value} onClick={() => setKind(value)}>
        {farmAlertKindLabels[value]} ({count(value)})</button>)}
    </div></div>
    {error ? <Notice>{error}</Notice> : !alerts ? <Loading /> : !visible.length
      ? <Empty title="Sin alertas activas" description="No hay hallazgos sanitarios, deficiencias ni falta de agua en la selección." />
      : visible.map(alert => {
        const Icon = kindIcons[alert.kind];
        return <div key={alert.id} className="activity-detail-section">
          <span className={`icon-tile ${kindColors[alert.kind]}`}><Icon size={18} /></span>
          <div>
            <strong>{alert.blockCode} · {alert.title}</strong>{' '}
            <Badge tone={alert.level === 'HIGH' ? 'red' : 'orange'}>{alert.level === 'HIGH' ? 'Prioridad alta' : 'Revisar'}</Badge>
            <p>{alert.detail}</p>
            <p><strong>Recomendación:</strong> {alert.recommendation}</p>
            <button className="text-button" onClick={() => navigate(alert.target)}>Ir a {farmAlertKindLabels[alert.kind].toLowerCase()}<ArrowRight size={14} /></button>
          </div>
        </div>;
      })}
    <p className="muted">Las recomendaciones salen de reglas sobre tus registros, no de un modelo entrenado. Las dosis y tratamientos requieren revisión del agrónomo.</p>
  </Panel>;
}
