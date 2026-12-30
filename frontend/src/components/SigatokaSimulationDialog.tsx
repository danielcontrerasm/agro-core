import { useEffect, useMemo, useState } from 'react';
import { number } from '../lib/domain';
import type {
  BlockStatus, ClimateSummary, PrioritizedBlock, Scenario, Selection, SigatokaCrop, Visit,
} from '../lib/sigatokaSimulation';
import type { Block } from '../lib/types';
import FarmMap from './FarmMap';
import { Modal } from './ui';
import './sigatoka-simulation.css';

type Simulator = typeof import('../lib/sigatokaSimulation');

const shortDate = new Intl.DateTimeFormat('es-CO', { day: 'numeric', month: 'short', timeZone: 'UTC' });
const fullDate = new Intl.DateTimeFormat('es-CO', { dateStyle: 'medium', timeZone: 'UTC' });
const cropNames: Record<SigatokaCrop, string> = { banano: 'Banano', platano: 'Plátano' };
const scenarioNames: Record<Scenario, string> = { weather: 'El clima influye', no_weather: 'El clima no influye' };
const statuses: Record<BlockStatus, { label: string; color: string }> = {
  REACHES: { label: 'Alcanza el umbral', color: '#c8452f' },
  NEAR: { label: 'Cerca del umbral', color: '#d9a21b' },
  BELOW: { label: 'Por debajo', color: '#3f9150' },
  NO_ESTIMATE: { label: 'Sin estimación', color: '#7b8794' },
};
const percent = (value: number | null, digits = 1) => value == null ? '—' : `${number(value, digits)}\u00a0%`;
// Rounding first avoids showing a tiny negative difference as "-0".
const points = (value: number | null) => value == null ? '—' : `${number(Math.round(value * 100) / 100 || 0, 2)}\u00a0pp`;
const signedPoints = (value: number) => `${value > 0 ? '+' : ''}${number(value, 1)} pp`;

export default function SigatokaSimulationDialog({ onClose }: { onClose: () => void }) {
  const [simulator, setSimulator] = useState<Simulator | 'error' | null>(null);
  const [retry, setRetry] = useState(0);
  useEffect(() => {
    let active = true;
    setSimulator(null);
    import('../lib/sigatokaSimulation').then(module => {
      if (active) setSimulator(module);
    }).catch(() => { if (active) setSimulator('error'); });
    return () => { active = false; };
  }, [retry]);

  return <Modal wide className="sigatoka-simulation" title="Sanidad AI · Datos sintéticos" onClose={onClose}>
    <p>Practica cómo priorizar visitas por Sigatoka negra en fincas ficticias. Esta prueba no lee ni modifica los registros de tu finca, y no diagnostica la enfermedad.</p>
    {simulator === 'error' ? <div className="sigatoka-error" role="alert">
      <span>No se pudo cargar el simulador.</span>
      <button className="button secondary" onClick={() => setRetry(value => value + 1)}>Reintentar</button>
    </div> : simulator ? <Simulation simulator={simulator} /> : <p role="status">Cargando Sanidad AI…</p>}
  </Modal>;
}

function Simulation({ simulator }: { simulator: Simulator }) {
  const [scenario, setScenario] = useState<Scenario>('weather');
  const [crop, setCrop] = useState<SigatokaCrop>('banano');
  const [selectedFarm, setSelectedFarm] = useState('');
  const [selectedClose, setSelectedClose] = useState('');
  const [slots, setSlots] = useState(simulator.evaluatedSlots);
  const [selectedBlock, setSelectedBlock] = useState('');
  const farms = simulator.simulationFarms(scenario, crop);
  const farmId = farms.includes(selectedFarm) ? selectedFarm : farms[0];
  const closes = simulator.simulationCloses(scenario, crop, farmId);
  const closedOn = closes.includes(selectedClose) ? selectedClose : closes[closes.length - 1];
  const selection: Selection = { scenario, crop, farmId, closedOn };
  const { blocks, climate, weekStart, weekEnd } = simulator.prioritizeBlocks(selection);
  const block = blocks.find(item => item.code === selectedBlock) ?? blocks[0];

  return <>
    <div className="sigatoka-filters">
      <label>Escenario<select value={scenario} onChange={event => setScenario(event.target.value as Scenario)}>
        {Object.entries(scenarioNames).map(([value, name]) => <option key={value} value={value}>{name}</option>)}
      </select></label>
      <label>Cultivo<select value={crop} onChange={event => setCrop(event.target.value as SigatokaCrop)}>
        {Object.entries(cropNames).map(([value, name]) => <option key={value} value={value}>{name}</option>)}
      </select></label>
      <label>Finca de prueba<select value={farmId} onChange={event => setSelectedFarm(event.target.value)}>
        {farms.map(id => <option key={id}>{id}</option>)}
      </select></label>
      <label>Domingo de cierre<select value={closedOn} onChange={event => setSelectedClose(event.target.value)}>
        {closes.map(date => <option key={date} value={date}>{fullDate.format(new Date(date))}</option>)}
      </select></label>
      <label>Visitas disponibles<select value={slots} onChange={event => setSlots(Number(event.target.value))}>
        {[1, 2, 3, 4].map(count => <option key={count}>{count}</option>)}
      </select></label>
    </div>
    <h3>Prioridades del {shortDate.formatRange(new Date(weekStart), new Date(weekEnd))}</h3>
    <div className="sigatoka-overview">
      <PriorityMap blocks={blocks} farmId={farmId} crop={cropNames[crop]} selected={block.code} onSelect={setSelectedBlock} />
      <PriorityTable blocks={blocks} slots={slots} selected={block.code} onSelect={setSelectedBlock} />
    </div>
    <p>El orden usa la estimación V2 menos el umbral del bloque. «Cerca del umbral» indica un margen menor que el error medio de la prueba ({points(simulator.simulationSummary(scenario, crop).mae.v2)}).</p>
    <BlockDetail key={`${scenario}-${crop}-${farmId}-${closedOn}-${block.code}`} simulator={simulator} selection={selection} block={block} climate={climate} />
    <ValidationSummary simulator={simulator} scenario={scenario} crop={crop} />
  </>;
}

function PriorityMap({ blocks, farmId, crop, selected, onSelect }: {
  blocks: PrioritizedBlock[]; farmId: string; crop: string; selected: string; onSelect: (code: string) => void;
}) {
  const codes = blocks.map(block => block.code).sort();
  const mapBlocks = useMemo<Block[]>(() => {
    const farm = { id: 0, name: farmId };
    return codes.map((code, index) => ({ id: index + 1, code, crop, field: { id: 0, name: farmId, farm } }));
  }, [codes.join(), farmId, crop]);
  const presentation = new Map(blocks.map(block => [codes.indexOf(block.code) + 1, {
    color: statuses[block.status].color,
    label: `${block.code} · ${percent(block.estimate, 0)}`,
    detail: statuses[block.status].label,
  }]));
  return <div className="sigatoka-map">
    <FarmMap demo blocks={mapBlocks} blockPresentation={presentation} selected={codes.indexOf(selected) + 1}
      onSelect={id => { if (id) onSelect(codes[id - 1]); }} />
    <ul className="sigatoka-legend" aria-label="Colores del mapa">
      {Object.values(statuses).map(status => <li key={status.label}><i style={{ background: status.color }} />{status.label}</li>)}
    </ul>
  </div>;
}

function PriorityTable({ blocks, slots, selected, onSelect }: {
  blocks: PrioritizedBlock[]; slots: number; selected: string; onSelect: (code: string) => void;
}) {
  return <div className="table-wrap" tabIndex={0} role="region" aria-label="Lista de prioridades">
    <table aria-label="Bloques ordenados por prioridad">
      <thead><tr>
        <th scope="col">Bloque</th><th scope="col">Última visita</th><th scope="col">Estimación</th>
        <th scope="col">Umbral</th><th scope="col">Margen</th><th scope="col">Orden sugerido</th>
      </tr></thead>
      <tbody>{blocks.map((block, index) => <tr key={block.code} className={block.code === selected ? 'selected' : undefined}>
        <th scope="row"><button className="text-button" aria-pressed={block.code === selected} onClick={() => onSelect(block.code)}>{block.code}</button></th>
        <td>{percent(block.lastVisit?.incidence ?? null)}</td>
        <td>{percent(block.estimate)}{block.weatherMissing && <small>V1, sin clima</small>}</td>
        <td>{percent(block.threshold)}</td>
        <td>{block.margin == null ? '—' : signedPoints(block.margin)}<small>{statuses[block.status].label}</small></td>
        <td>{block.margin == null ? 'En agenda' : `${index + 1} · ${index < slots ? 'Adelantar' : 'En agenda'}`}</td>
      </tr>)}</tbody>
    </table>
  </div>;
}

function sampleText(visit: Visit) {
  return `${visit.affected} de ${visit.inspected} plantas`;
}

function BlockDetail({ simulator, selection, block, climate }: {
  simulator: Simulator; selection: Selection; block: PrioritizedBlock; climate: ClimateSummary;
}) {
  const [revealed, setRevealed] = useState(false);
  const past = simulator.pastEvaluations(selection, block.code);
  const interval = (visit: Visit) => {
    const { low, high } = simulator.samplingInterval(visit);
    return `entre ${percent(low, 0)} y ${percent(high, 0)}`;
  };
  return <section className="sigatoka-detail" aria-label={`Detalle de ${block.code}`}>
    <h3>Bloque {block.code}</h3>
    {block.lastVisit && <p>Última visita: {sampleText(block.lastVisit)}, {percent(block.lastVisit.incidence)}. Por el tamaño de la muestra, la incidencia real podría estar {interval(block.lastVisit)}.</p>}
    {block.estimate == null && <p>{block.staleVisit ? 'Sin estimación: la última visita tiene más de dos semanas.' : 'Sin estimación: hacen falta cuatro visitas en las últimas seis semanas.'} El bloque conserva su lugar en la agenda.</p>}
    <dl className="sigatoka-estimates">
      <div><dt>V1 · Historial</dt><dd>{percent(block.v1)}</dd></div>
      <div><dt>V2 · Historial y clima</dt><dd>{percent(block.v2)}</dd></div>
      <div><dt>Umbral al cierre</dt><dd>{percent(block.threshold)}</dd></div>
    </dl>
    <button className="button secondary" disabled={revealed} onClick={() => setRevealed(true)}>Revelar visita</button>
    <div aria-live="polite">{revealed && <RevealedVisit visit={simulator.revealVisit(selection, block.code)} block={block} />}</div>

    <h4>Últimas siete evaluaciones</h4>
    <table aria-label="Últimas siete evaluaciones" className="sigatoka-weeks">
      <thead><tr><th scope="col">Semana</th><th scope="col">V1</th><th scope="col">V2</th><th scope="col">Observado</th><th scope="col">Umbral</th><th scope="col">Resultado</th></tr></thead>
      <tbody>{past.weeks.map(week => <tr key={week.week}>
        <th scope="row">{shortDate.format(new Date(week.week))}</th>
        <td>{percent(week.v1)}</td><td>{percent(week.v2)}</td><td>{percent(week.observed)}</td><td>{percent(week.threshold)}</td>
        <td>{week.observed == null ? 'Sin observación' : week.observed >= week.threshold ? 'Alcanzado' : 'Por debajo'}</td>
      </tr>)}</tbody>
    </table>
    <p>{past.scored ? `Error medio en ${past.scored} ${past.scored === 1 ? 'semana comparable' : 'semanas comparables'}: V1 ${points(past.mae.v1)}, V2 ${points(past.mae.v2)}, repetir la última visita ${points(past.mae.last)}. Siete semanas de un bloque no bastan para elegir un modelo.`
      : 'Sin semanas comparables para calcular el error.'}</p>

    <details>
      <summary tabIndex={0}>Datos conocidos al cierre</summary>
      <ul>{block.history.map(({ week, visit }) => <li key={week}>
        {shortDate.format(new Date(week))}: {visit ? `${percent(visit.incidence)} (${sampleText(visit)})` : 'sin visita'}
      </li>)}</ul>
      <p>{climate ? `Clima de la última semana: ${number(climate.week.rainfall, 1)} mm, ${number(climate.week.temperature, 1)} °C y ${number(climate.week.humidity, 1)} % de humedad. En cuatro semanas: ${number(climate.fourWeeks.rainfall, 1)} mm, ${number(climate.fourWeeks.temperature, 1)} °C y ${number(climate.fourWeeks.humidity, 1)} %.`
        : 'Falta clima en las últimas cuatro semanas. La lista usa V1.'}</p>
    </details>
  </section>;
}

function RevealedVisit({ visit, block }: { visit: Visit | null; block: PrioritizedBlock }) {
  if (!visit) return <p>Sin observación. No hubo visita esa semana y no cuenta para el error.</p>;
  const error = (estimate: number | null) => estimate == null ? 'sin estimación' : points(Math.abs(estimate - visit.incidence));
  return <p><strong>{sampleText(visit)} con síntomas: {percent(visit.incidence)}.</strong> {visit.incidence >= block.threshold ? 'Alcanza' : 'No alcanza'} el umbral. Error de V1: {error(block.v1)}. Error de V2: {error(block.v2)}.</p>;
}

function ValidationSummary({ simulator, scenario, crop }: { simulator: Simulator; scenario: Scenario; crop: SigatokaCrop }) {
  const { mae, hits, possibleHits, seeds, v2Gain, count, completeWeeks } = simulator.simulationSummary(scenario, crop);
  const rows: { name: string; error: number | null; found: number }[] = [
    { name: 'Agenda por fecha', error: null, found: hits.agenda },
    { name: 'Repetir la última visita', error: mae.last, found: hits.last },
    { name: 'Promedio de cuatro visitas', error: mae.mean_4, found: hits.mean_4 },
    { name: 'Regresión lineal, historial', error: mae.linear_v1, found: hits.linear_v1 },
    { name: 'Regresión lineal, historial y clima', error: mae.linear_v2, found: hits.linear_v2 },
    { name: 'CatBoost V1', error: mae.v1, found: hits.v1 },
    { name: 'CatBoost V2', error: mae.v2, found: hits.v2 },
  ];
  return <details className="sigatoka-validation">
    <summary tabIndex={0}>¿Aporta algo CatBoost? Resultados de {seeds} simulaciones</summary>
    <p>{cropNames[crop]}, {scenarioNames[scenario].toLocaleLowerCase('es')}. Son {number(count)} visitas de fincas que los modelos no vieron. Los cruces se cuentan en {number(completeWeeks)} semanas con los cinco bloques visitados y {simulator.evaluatedSlots} cupos.</p>
    <table aria-label="Comparación de métodos">
      <thead><tr><th scope="col">Método</th><th scope="col">Error medio</th><th scope="col">Cruces encontrados</th></tr></thead>
      <tbody>{rows.map(row => <tr key={row.name}>
        <th scope="row">{row.name}</th><td>{points(row.error)}</td><td>{number(row.found)} de {number(possibleHits)}</td>
      </tr>)}</tbody>
    </table>
    <p>Añadir clima a CatBoost cambia el error en {points(v2Gain.mean)} de media, con un rango de {points(v2Gain.min)} a {points(v2Gain.max)} (positivo favorece a V2). V2 gana en {v2Gain.wins} de {seeds} simulaciones.</p>
    <p>Las curvas de la enfermedad son supuestos del simulador. Estas cifras no predicen el resultado en una finca real.</p>
  </details>;
}
