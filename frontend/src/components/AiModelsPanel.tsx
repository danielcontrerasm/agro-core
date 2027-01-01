import { useState } from 'react';
import type { ReactNode } from 'react';
import { ArrowRight, Camera, Droplets, Leaf, Wheat } from 'lucide-react';
import { useApp } from '../context';
import { number } from '../lib/domain';
import { farmDateText } from '../lib/farm-business-date';
import type { Page } from '../lib/types';
import type { FarmModels, ModelData } from '../useFarmModels';
import LeafPhotoDialog from './LeafPhotoDialog';
import SigatokaSimulationDialog from './SigatokaSimulationDialog';
import HarvestSimulationDialog from './HarvestSimulationDialog';
import WaterSimulationDialog from './WaterSimulationDialog';
import { Badge, Panel } from './ui';
import './ai-models.css';

type Dialog = 'harvest' | 'sigatoka' | 'photo' | 'water';
const percent = (value: number) => `${number(value, 1)} %`;

interface ModelCardProps {
  icon: typeof Leaf;
  color: string;
  title: string;
  purpose: string;
  data: ModelData<unknown[]>;
  results: ReactNode;
  example: string;
  needs: string;
  basis: string;
  target: Page;
  targetLabel: string;
  tryLabel: string;
  onTry: () => void;
}

function ModelCard({ icon: Icon, color, title, purpose, data, results, example, needs, basis, target, targetLabel, tryLabel, onTry }: ModelCardProps) {
  const { navigate } = useApp();
  const ready = Array.isArray(data) && data.length > 0;
  return <article className="ai-model" aria-label={title}>
    <header>
      <span className={`icon-tile ${color}`}><Icon size={18} aria-hidden /></span>
      <h4>{title}</h4>
      {data === null ? <Badge tone="neutral">Consultando</Badge> : data === 'error' ? <Badge tone="red">Sin conexión</Badge>
        : ready ? <Badge>Con datos de tu finca</Badge> : <Badge tone="orange">Esperando datos</Badge>}
    </header>
    <p>{purpose}</p>
    {data === null ? <p role="status">Consultando tus registros…</p>
      : data === 'error' ? <p role="alert">No se pudieron consultar los datos de este modelo. Usa «Actualizar análisis» para reintentar.</p>
        : ready ? <div className="ai-model-result">{results}</div> : <>
          <div className="ai-model-example"><Badge tone="neutral">Ejemplo</Badge><p>{example}</p><small>No corresponde a tu finca.</small></div>
          <p><strong>Para activarlo:</strong> {needs}</p>
        </>}
    <small className="muted">{basis}</small>
    <footer>
      <button className="text-button" onClick={() => navigate(target)}>{targetLabel}<ArrowRight size={14} aria-hidden /></button>
      <button className="button secondary small" aria-haspopup="dialog" onClick={onTry}>{tryLabel}</button>
    </footer>
  </article>;
}

export default function AiModelsPanel({ models, selectedBlockId }: { models: FarmModels; selectedBlockId: number }) {
  const { data, mode, farmId } = useApp();
  const [dialog, setDialog] = useState<Dialog | null>(null);
  const close = () => setDialog(null);
  const blockName = (id: number) => data.blocks.find(block => block.id === id)?.code ?? `Bloque ${id}`;
  const inScope = (blockId: number) => !selectedBlockId || blockId === selectedBlockId;

  const harvest = Array.isArray(models.harvest) ? models.harvest.filter(forecast => forecast.weeks.length > 0) : models.harvest;
  const shortHistory = Array.isArray(models.harvest) ? models.harvest.filter(forecast => !forecast.weeks.length) : [];
  const sigatoka = Array.isArray(models.sigatoka) ? models.sigatoka.filter(block => inScope(block.blockId)) : models.sigatoka;
  const moisture = Array.isArray(models.moisture) ? models.moisture.filter(item => inScope(item.sector.blockId)) : models.moisture;

  return <Panel title="Modelos de IA" className="ai-models-panel">
    <p className="muted">Cada modelo muestra aquí su resultado en cuanto la finca tiene los registros que necesita.</p>
    <div className="ai-models">
      <ModelCard icon={Wheat} color="gold" title="Harvest AI · Cosecha" data={harvest}
        purpose="Proyecta la cantidad de banano o plátano de las próximas siete semanas en toda la finca."
        results={Array.isArray(harvest) && harvest.map(forecast => {
          const week = forecast.weeks[1] ?? forecast.weeks[0];
          return <p key={`${forecast.crop}-${forecast.yieldUnit}`}><strong>{forecast.crop}: {number(week.quantity, 1)} {forecast.yieldUnit}</strong> la próxima semana.
            {' '}{week.mae == null ? 'Aún sin error medido.' : `Error habitual: ${number(week.mae, 1)} ${forecast.yieldUnit}.`}</p>;
        })}
        example="La próxima semana se esperan 1.200 kg de banano, un 25 % menos que el promedio reciente. Revisa cuadrillas y transporte."
        needs={shortHistory.length
          ? `faltan semanas seguidas de cosecha. ${shortHistory.map(item => `${item.crop} (${item.yieldUnit}): ${item.consecutiveWeeks} de ${item.requiredWeeks}`).join('. ')}.`
          : 'registra cosechas de banano o plátano durante cuatro semanas seguidas. Las alertas empiezan cuando hay historial para medir el error.'}
        basis="Elige entre cuatro métodos estadísticos el que menos falló con tus cosechas."
        target="harvest" targetLabel="Ir a cosecha" tryLabel="Probar CatBoost" onTry={() => setDialog('harvest')} />
      <ModelCard icon={Leaf} color="orange" title="Sanidad AI · Prioridad por Sigatoka" data={sigatoka}
        purpose="Ordena qué bloques visitar primero."
        results={Array.isArray(sigatoka) && <ol>{sigatoka.slice(0, 3).map(block => <li key={block.blockId}>
          <strong>{blockName(block.blockId)}</strong> · {percent(block.incidence)} de incidencia, {number(Math.abs(block.margin), 1)} puntos
          {' '}{block.margin >= 0 ? 'sobre' : 'bajo'} el umbral de {percent(block.threshold)}. Visita del {farmDateText(block.inspectedAt, { dateStyle: 'medium' })}.
        </li>)}</ol>}
        example="Visita primero el bloque B2: su incidencia supera el umbral en 7 puntos."
        needs="crea un plan de monitoreo de Sigatoka negra con umbral y registra una inspección del bloque."
        basis="Con tus datos ordena por última incidencia menos umbral. El modelo entrenado usa datos sintéticos y solo está en el simulador."
        target="disease" targetLabel="Ir a sanidad" tryLabel="Abrir simulador" onTry={() => setDialog('sigatoka')} />
      <ModelCard icon={Droplets} color="blue" title="Water AI · Humedad del suelo" data={moisture}
        purpose="Estima la humedad de cada sector dentro de una semana."
        results={Array.isArray(moisture) && moisture.map(item => <p key={item.sector.id}>
          <strong>{blockName(item.sector.blockId)} · {item.sector.name}: {number(item.predicted, 2)} %</strong> en una semana. Hoy mide {number(item.moisture, 2)} %.</p>)}
        example="El sector Goteo norte bajaría de 22,1 % a 21,8 % en una semana, por debajo de su límite de 22 %."
        needs="vincula al sector un sensor que envíe humedad volumétrica y temperatura del suelo. Solo estima dentro de las condiciones con que se entrenó."
        basis="Modelo experimental, entrenado bajo cubierta en Varela. No indica cuánto ni cuándo regar."
        target="irrigation" targetLabel="Ir a riego" tryLabel="Abrir simulador" onTry={() => setDialog('water')} />
      <article className="ai-model" aria-label="Sanidad AI · Foto de hoja">
        <header><span className="icon-tile green"><Camera size={18} aria-hidden /></span><h4>Sanidad AI · Foto de hoja</h4><Badge>Listo para usar</Badge></header>
        <p>Sugiere si una hoja parece sana, con Cordana o con Sigatoka.</p>
        <div className="ai-model-example"><Badge tone="neutral">Ejemplo</Badge><p>La foto se parece a Sigatoka. Pide confirmación al agrónomo.</p><small>No corresponde a tu finca.</small></div>
        <p><strong>Para usarlo:</strong> elige una foto de cerca. El resultado no se guarda ni crea alertas.</p>
        <small className="muted">Prototipo entrenado sin fotos de Colombia. No diagnostica.</small>
        <footer><button className="button secondary small" aria-haspopup="dialog" onClick={() => setDialog('photo')}>Revisar foto de hoja</button></footer>
      </article>
    </div>
    {dialog === 'harvest' && <HarvestSimulationDialog onClose={close} />}
    {dialog === 'sigatoka' && <SigatokaSimulationDialog onClose={close} />}
    {dialog === 'photo' && <LeafPhotoDialog onClose={close} />}
    {dialog === 'water' && <WaterSimulationDialog key={`${mode}-${farmId}`} sectors={models.sectors} demo={mode === 'demo'} blockName={blockName} onClose={close} />}
  </Panel>;
}
