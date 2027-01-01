import { useState } from 'react';
import type { ReactNode } from 'react';
import { ArrowRight, Camera, Droplets, Leaf, RefreshCw, Wheat } from 'lucide-react';
import { useApp } from '../context';
import { number } from '../lib/domain';
import { sortFarmAlerts } from '../lib/farmAlerts';
import { buildHarvestAlerts, buildMoistureAlerts } from '../lib/farmModels';
import { farmDateText } from '../lib/farm-business-date';
import type { Page } from '../lib/types';
import { useFarmAlerts } from '../useFarmAlerts';
import { useFarmModels, type ModelData } from '../useFarmModels';
import FarmAlertsPanel from './FarmAlertsPanel';
import HarvestSimulationDialog from './HarvestSimulationDialog';
import LeafPhotoDialog from './LeafPhotoDialog';
import SigatokaSimulationDialog from './SigatokaSimulationDialog';
import WaterSimulationDialog from './WaterSimulationDialog';

type ModelKey = 'harvest' | 'sigatoka' | 'water' | 'photo';
type ModelStatus = 'LOADING' | 'ERROR' | 'ACTIVE' | 'WAITING' | 'READY';

interface ModelView {
  key: ModelKey;
  icon: typeof Leaf;
  title: string;
  name: string;
  status: ModelStatus;
  /** The result that the tile highlights. Without one the tile shows its status. */
  highlight?: string;
  purpose: string;
  results?: ReactNode;
  example: string;
  needs: string;
  basis: string;
  target?: { page: Page; label: string };
  tryLabel: string;
}

const statusLabels: Record<ModelStatus, string> = {
  LOADING: 'Consultando', ERROR: 'Sin conexión', ACTIVE: 'Activo con tus datos', WAITING: 'Esperando datos', READY: 'Listo para usar',
};
const percent = (value: number) => `${number(value, 1)} %`;
const inList = <T,>(data: ModelData<T[]>) => Array.isArray(data) ? data : [];
const statusOf = (source: ModelData<unknown[]>, results: unknown[]): ModelStatus =>
  source === null ? 'LOADING' : source === 'error' ? 'ERROR' : results.length ? 'ACTIVE' : 'WAITING';

function ModelDetail({ model, onTry }: { model: ModelView; onTry: () => void }) {
  const { navigate } = useApp();
  const Icon = model.icon;
  const waiting = model.status === 'WAITING' || model.status === 'READY';
  return <article className={`panel ai-model-detail model-${model.key}`} id="ai-model-detail" aria-label={model.title}>
    <header><span className="ai-model-icon"><Icon size={24} aria-hidden /></span>
      <div><h2>{model.title}</h2><span className={`ai-status status-${model.status.toLowerCase()}`}>{statusLabels[model.status]}</span></div></header>
    <p>{model.purpose}</p>
    {model.status === 'LOADING' && <p role="status">Consultando tus registros…</p>}
    {model.status === 'ERROR' && <p role="alert">No se pudieron consultar los datos de este modelo. Usa «Actualizar análisis» para reintentar.</p>}
    {model.status === 'ACTIVE' && <div className="ai-model-result">{model.results}</div>}
    {waiting && <>
      <div className="ai-model-example"><span>Ejemplo · No corresponde a tu finca</span><p>{model.example}</p></div>
      <p className="ai-model-needs"><strong>{model.status === 'READY' ? 'Para usarlo:' : 'Para activarlo:'}</strong> {model.needs}</p>
    </>}
    <p className="ai-note">{model.basis}</p>
    <footer>
      {model.target && <button className="button" onClick={() => navigate(model.target!.page)}>{model.target.label}<ArrowRight size={15} aria-hidden /></button>}
      <button className={model.target ? 'button secondary' : 'button'} aria-haspopup="dialog" onClick={onTry}>{model.tryLabel}</button>
    </footer>
  </article>;
}

interface AiCenterProps {
  version: number;
  refreshing: boolean;
  onRefresh: () => void;
  selectedBlockId: number;
  onSelectBlock: (id: number) => void;
}

/** The models and the alerts of the farm, side by side at the top of the agronomic center. */
export default function AiCenter({ version, refreshing, onRefresh, selectedBlockId, onSelectBlock }: AiCenterProps) {
  const { data, mode, farmId } = useApp();
  const sources = useFarmModels(version);
  const { alerts: recorded, error } = useFarmAlerts(version);
  const [chosen, setChosen] = useState<ModelKey>();
  const [dialog, setDialog] = useState<ModelKey>();
  const close = () => setDialog(undefined);
  const blockName = (id: number) => data.blocks.find(block => block.id === id)?.code ?? `Bloque ${id}`;
  const inScope = (blockId?: number) => !selectedBlockId || blockId === selectedBlockId;

  const forecasts = inList(sources.harvest);
  const harvest = forecasts.filter(forecast => forecast.weeks.length > 0);
  const shortHistory = forecasts.filter(forecast => !forecast.weeks.length);
  const nextWeek = (forecast: typeof harvest[number]) => forecast.weeks[1] ?? forecast.weeks[0];
  const sigatoka = inList(sources.sigatoka).filter(block => inScope(block.blockId));
  const moisture = inList(sources.moisture).filter(item => inScope(item.sector.blockId));

  const predictions = [...buildHarvestAlerts(harvest), ...buildMoistureAlerts(inList(sources.moisture), blockName)];
  // A failed source must not hide the predictions, and these wait for the rest to keep the order stable.
  const alerts = recorded || error ? sortFarmAlerts([...recorded ?? [], ...predictions]).filter(alert => inScope(alert.blockId)) : undefined;

  const models: ModelView[] = [
    {
      key: 'harvest', icon: Wheat, title: 'Harvest AI · Cosecha', name: 'Cosecha', status: statusOf(sources.harvest, harvest),
      highlight: harvest[0] && `${number(nextWeek(harvest[0]).quantity, 0)} ${harvest[0].yieldUnit}`,
      purpose: 'Proyecta la cantidad de banano o plátano de las próximas siete semanas en toda la finca.',
      results: harvest.map(forecast => {
        const week = nextWeek(forecast);
        return <p key={`${forecast.crop}-${forecast.yieldUnit}`}><strong>{forecast.crop}: {number(week.quantity, 1)} {forecast.yieldUnit}</strong> la próxima semana.
          {' '}{week.mae == null ? 'Aún sin error medido.' : `Error habitual: ${number(week.mae, 1)} ${forecast.yieldUnit}.`}</p>;
      }),
      example: 'La próxima semana se esperan 1.200 kg de banano, un 25 % menos que el promedio reciente. Revisa cuadrillas y transporte.',
      needs: shortHistory.length
        ? `faltan semanas seguidas de cosecha. ${shortHistory.map(item => `${item.crop} (${item.yieldUnit}): ${item.consecutiveWeeks} de ${item.requiredWeeks}`).join('. ')}.`
        : 'registra cosechas de banano o plátano durante cuatro semanas seguidas. Las alertas empiezan cuando hay historial para medir el error.',
      basis: 'Elige entre cuatro métodos estadísticos el que menos falló con tus cosechas.',
      target: { page: 'harvest', label: 'Ir a cosecha' }, tryLabel: 'Probar CatBoost',
    },
    {
      key: 'sigatoka', icon: Leaf, title: 'Sanidad AI · Prioridad por Sigatoka', name: 'Sigatoka', status: statusOf(sources.sigatoka, sigatoka),
      highlight: sigatoka[0] && `Primero ${blockName(sigatoka[0].blockId)}`,
      purpose: 'Ordena qué bloques visitar primero.',
      results: <ol>{sigatoka.slice(0, 3).map(block => <li key={block.blockId}>
        <strong>{blockName(block.blockId)}</strong> · {percent(block.incidence)} de incidencia, {number(Math.abs(block.margin), 1)} puntos
        {' '}{block.margin >= 0 ? 'sobre' : 'bajo'} el umbral de {percent(block.threshold)}. Visita del {farmDateText(block.inspectedAt, { dateStyle: 'medium' })}.
      </li>)}</ol>,
      example: 'Visita primero el bloque B2: su incidencia supera el umbral en 7 puntos.',
      needs: 'crea un plan de monitoreo de Sigatoka negra con umbral y registra una inspección del bloque.',
      basis: 'Con tus datos ordena por última incidencia menos umbral. El modelo entrenado usa datos sintéticos y solo está en el simulador.',
      target: { page: 'disease', label: 'Ir a sanidad' }, tryLabel: 'Abrir simulador',
    },
    {
      key: 'water', icon: Droplets, title: 'Water AI · Humedad del suelo', name: 'Humedad', status: statusOf(sources.moisture, moisture),
      highlight: moisture[0] && `${number(moisture[0].predicted, 1)} % en 7 días`,
      purpose: 'Estima la humedad de cada sector dentro de una semana.',
      results: moisture.map(item => <p key={item.sector.id}><strong>{blockName(item.sector.blockId)} · {item.sector.name}: {number(item.predicted, 2)} %</strong>
        {' '}en una semana. Hoy mide {number(item.moisture, 2)} %.</p>),
      example: 'El sector Goteo norte bajaría de 22,1 % a 21,8 % en una semana, por debajo de su límite de 22 %.',
      needs: 'vincula al sector un sensor que envíe humedad volumétrica y temperatura del suelo. Solo estima dentro de las condiciones con que se entrenó.',
      basis: 'Modelo experimental, entrenado bajo cubierta en Varela. No indica cuánto ni cuándo regar.',
      target: { page: 'irrigation', label: 'Ir a riego' }, tryLabel: 'Abrir simulador',
    },
    {
      key: 'photo', icon: Camera, title: 'Sanidad AI · Foto de hoja', name: 'Foto de hoja', status: 'READY',
      purpose: 'Sugiere si una hoja parece sana, con Cordana o con Sigatoka.',
      example: 'La foto se parece a Sigatoka. Pide confirmación al agrónomo.',
      needs: 'elige una foto de cerca. El resultado no se guarda ni crea alertas.',
      basis: 'Prototipo entrenado sin fotos de Colombia. No diagnostica.',
      tryLabel: 'Revisar foto de hoja',
    },
  ];
  const selected = models.find(model => model.key === chosen) ?? models.find(model => model.status === 'ACTIVE') ?? models[0];
  const total = (matches: (alert: NonNullable<typeof alerts>[number]) => boolean) => alerts && !error ? alerts.filter(matches).length : '—';

  return <div className="ai-center">
    <section className="ai-hero" aria-label="Resumen de IA y alertas">
      <div className="ai-hero-heading">
        <div><h1>Centro agronómico</h1><p>Modelos de IA, alertas y recomendaciones con los datos de tu finca.</p></div>
        <div className="ai-hero-actions">
          <label>Bloque<select aria-label="Bloque" value={selectedBlockId} onChange={event => onSelectBlock(Number(event.target.value))}>
            <option value={0}>Toda la finca</option>{data.blocks.map(block => <option key={block.id} value={block.id}>{block.code}</option>)}
          </select></label>
          <button className="button" onClick={onRefresh} disabled={refreshing}><RefreshCw size={16} aria-hidden />Actualizar análisis</button>
        </div>
      </div>
      <dl className="ai-hero-counts">
        <div className="is-high"><dt>Prioridad alta</dt><dd>{total(alert => alert.level === 'HIGH')}</dd></div>
        <div className="is-review"><dt>Por revisar</dt><dd>{total(alert => alert.level === 'MEDIUM' && !alert.prediction)}</dd></div>
        <div className="is-prediction"><dt>Predicciones</dt><dd>{total(alert => alert.prediction === true)}</dd></div>
      </dl>
      <h2>Modelos de IA</h2>
      <div className="ai-tiles" role="group" aria-label="Modelos de IA">
        {models.map(model => <button key={model.key} className={`ai-tile model-${model.key}`} aria-pressed={selected.key === model.key}
          aria-controls="ai-model-detail" onClick={() => setChosen(model.key)}>
          <span className="ai-model-icon"><model.icon size={22} aria-hidden /></span>
          <span className="ai-tile-text"><span>{model.name}</span>{model.status === 'ACTIVE' && model.highlight && <strong>{model.highlight}</strong>}
            <span className={`ai-status status-${model.status.toLowerCase()}`}>{statusLabels[model.status]}</span></span>
        </button>)}
      </div>
    </section>
    <div className="ai-columns">
      <FarmAlertsPanel alerts={alerts} error={error} />
      <ModelDetail model={selected} onTry={() => setDialog(selected.key)} />
    </div>
    {dialog === 'harvest' && <HarvestSimulationDialog onClose={close} />}
    {dialog === 'sigatoka' && <SigatokaSimulationDialog onClose={close} />}
    {dialog === 'photo' && <LeafPhotoDialog onClose={close} />}
    {dialog === 'water' && <WaterSimulationDialog key={`${mode}-${farmId}`} sectors={sources.sectors} demo={mode === 'demo'} blockName={blockName} onClose={close} />}
  </div>;
}
