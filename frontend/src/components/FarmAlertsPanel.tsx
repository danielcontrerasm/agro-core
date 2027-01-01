import { useState } from 'react';
import { ArrowRight, BellRing, Bug, CircleAlert, Droplets, FlaskConical, Leaf, Sparkles, Wheat } from 'lucide-react';
import { useApp } from '../context';
import { farmAlertKindLabels, type FarmAlert, type FarmAlertKind } from '../lib/farmAlerts';
import type { Page } from '../lib/types';
import { Loading, Notice } from './ui';

const kindIcons: Record<FarmAlertKind, typeof Bug> = { DISEASE: Leaf, PEST: Bug, NUTRIENT: FlaskConical, IRRIGATION: Droplets, HARVEST: Wheat };
const kinds = Object.keys(farmAlertKindLabels) as FarmAlertKind[];
const VISIBLE_ALERTS = 5;
const sources: Record<FarmAlertKind, { text: string; target: Page }> = {
  DISEASE: { text: 'Registra una inspección con plantas afectadas', target: 'disease' },
  PEST: { text: 'Registra un conteo de plagas', target: 'disease' },
  NUTRIENT: { text: 'Agrega un análisis de suelo o foliar', target: 'fertilization' },
  IRRIGATION: { text: 'Configura un sector con límites y mide su humedad', target: 'irrigation' },
  HARVEST: { text: 'Registra las cosechas de cada semana', target: 'harvest' },
};

function AlertCard({ alert }: { alert: FarmAlert }) {
  const { navigate } = useApp();
  const Icon = kindIcons[alert.kind];
  const high = alert.level === 'HIGH';
  return <li className={`ai-alert ${high ? 'is-high' : 'is-review'}`}>
    <span className="ai-alert-icon"><Icon size={22} aria-hidden /></span>
    <div>
      <div className="ai-alert-tags">
        <span className="ai-alert-level">{high ? 'Prioridad alta' : 'Revisar'}</span>
        {alert.prediction && <span className="ai-alert-prediction"><Sparkles size={13} aria-hidden />Predicción</span>}
        <span className="ai-alert-place">{alert.blockCode}</span>
      </div>
      <h4>{alert.title}</h4>
      <p>{alert.detail}</p>
      <p className="ai-alert-advice"><strong>Recomendación:</strong> {alert.recommendation}</p>
      <button className="text-button" onClick={() => navigate(alert.target)}>Ir a {farmAlertKindLabels[alert.kind].toLowerCase()}<ArrowRight size={15} aria-hidden /></button>
    </div>
  </li>;
}

/** Receives the alerts of the selection, already sorted. They are undefined while they load. */
export default function FarmAlertsPanel({ alerts, error }: { alerts?: FarmAlert[]; error: string }) {
  const { navigate } = useApp();
  const [kind, setKind] = useState<FarmAlertKind | 'ALL'>('ALL');
  const [showAll, setShowAll] = useState(false);
  const matching = (alerts ?? []).filter(alert => kind === 'ALL' || alert.kind === kind);
  const count = (value: FarmAlertKind) => (alerts ?? []).filter(alert => alert.kind === value).length;
  const shown = showAll ? matching : matching.slice(0, VISIBLE_ALERTS);

  return <section className="panel ai-alerts" aria-labelledby="ai-alerts-title">
    <h2 id="ai-alerts-title"><BellRing size={20} aria-hidden />Alertas y recomendaciones</h2>
    <div className="ai-alert-filters" role="group" aria-label="Filtrar alertas">
      <button aria-pressed={kind === 'ALL'} onClick={() => setKind('ALL')}>Todas ({alerts?.length ?? 0})</button>
      {kinds.map(value => <button key={value} aria-pressed={kind === value} onClick={() => setKind(value)}>
        {farmAlertKindLabels[value]} ({count(value)})</button>)}
    </div>
    {error && <Notice>{error}</Notice>}
    {!alerts ? !error && <Loading /> : shown.length ? <ul className="ai-alert-list">{shown.map(alert => <AlertCard key={alert.id} alert={alert} />)}</ul>
      : !error && <>
        <div className="ai-alert-empty"><CircleAlert size={24} aria-hidden /><div><strong>Sin alertas activas</strong>
          <p>Ningún registro de la selección cruza un límite. Cuando uno lo haga, la alerta aparecerá aquí.</p></div></div>
        <h3>Activa tus alertas</h3>
        <ul className="ai-alert-sources">{kinds.filter(value => kind === 'ALL' || value === kind).map(value => {
          const Icon = kindIcons[value];
          return <li key={value}><button className={`kind-${value.toLowerCase()}`} onClick={() => navigate(sources[value].target)}>
            <span className="ai-alert-icon"><Icon size={20} aria-hidden /></span>
            <span><strong>{farmAlertKindLabels[value]}</strong>{sources[value].text}</span><ArrowRight size={16} aria-hidden />
          </button></li>;
        })}</ul>
      </>}
    {matching.length > VISIBLE_ALERTS && <button className="button secondary" onClick={() => setShowAll(value => !value)}>
      {showAll ? 'Ver menos' : `Ver las ${matching.length} alertas`}</button>}
    <p className="ai-note">Las alertas salen de reglas sobre tus registros. Las marcadas como «Predicción» vienen de una estimación y pueden fallar. Las dosis y tratamientos requieren revisión del agrónomo.</p>
  </section>;
}
