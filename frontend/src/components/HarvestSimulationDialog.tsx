import { useEffect, useState } from 'react';
import { number } from '../lib/domain';
import type { SimulatedCrop } from '../lib/harvestSimulation';
import { Modal } from './ui';
import HarvestValidationSummary from './HarvestValidationSummary';

type Simulator = typeof import('../lib/harvestSimulation');

const shortDate = new Intl.DateTimeFormat('es-CO', { day: 'numeric', month: 'short', timeZone: 'UTC' });
const fullDate = new Intl.DateTimeFormat('es-CO', { dateStyle: 'medium', timeZone: 'UTC' });

export default function HarvestSimulationDialog({ onClose }: { onClose: () => void }) {
  const [simulator, setSimulator] = useState<Simulator | 'error' | null>(null);
  const [retry, setRetry] = useState(0);
  useEffect(() => {
    let active = true;
    setSimulator(null);
    import('../lib/harvestSimulation').then(module => {
      if (active) setSimulator(module);
    }).catch(() => { if (active) setSimulator('error'); });
    return () => { active = false; };
  }, [retry]);

  return <Modal wide className="harvest-simulation" title="CatBoost · Datos sintéticos" onClose={onClose}>
    <p>Compara siete semanas de cosecha simulada. Esta prueba no usa ni modifica los registros de tu finca.</p>
    {simulator === 'error' ? <div className="forecast-error" role="alert">
      <span>No se pudo cargar el simulador.</span>
      <button className="button secondary" onClick={() => setRetry(value => value + 1)}>Reintentar</button>
    </div> : simulator ? <Simulation simulator={simulator} /> : <p role="status">Cargando CatBoost…</p>}
  </Modal>;
}

function Simulation({ simulator }: { simulator: Simulator }) {
  const [compare, setCompare] = useState(true);
  const [crop, setCrop] = useState<SimulatedCrop>('Banano');
  const [selectedFarm, setSelectedFarm] = useState('');
  const [selectedDate, setSelectedDate] = useState('');
  const farms = simulator.simulationFarms(crop);
  const farm = farms.includes(selectedFarm) ? selectedFarm : farms[0];
  const origins = farm ? simulator.simulationOrigins(crop, farm) : [];
  const cutoff = origins.includes(selectedDate) ? selectedDate : origins.at(-1);
  const paired = compare && cutoff ? simulator.compareHarvest(crop, farm, cutoff) : null;
  const result = paired ?? (cutoff ? simulator.simulateHarvest(crop, farm, cutoff) : null);
  const weeks = paired?.weeks ?? result?.weeks.map(week => ({ ...week, quantityV2: null })) ?? [];
  const peak = Math.max(1, ...weeks.map(week => Math.max(week.quantity, week.quantityV2 ?? 0, week.observed)));

  return <>
    <div className="simulation-filters">
      <label>Escenario<select value={compare ? 'compare' : 'original'} onChange={event => setCompare(event.target.value === 'compare')}>
        <option value="compare">V1 vs. V2</option><option value="original">Original</option>
      </select></label>
      <label>Cultivo<select value={crop} onChange={event => setCrop(event.target.value as SimulatedCrop)}>
        <option>Banano</option><option>Plátano</option>
      </select></label>
      <label>Finca de prueba<select value={farm} disabled={!farms.length} onChange={event => setSelectedFarm(event.target.value)}>
        {farms.map(id => <option key={id}>{id}</option>)}
      </select></label>
      <label>Fecha de corte<select value={cutoff} disabled={!origins.length} onChange={event => setSelectedDate(event.target.value)}>
        {origins.map(date => <option key={date} value={date}>{fullDate.format(new Date(date))}</option>)}
      </select></label>
    </div>
    {result ? <>
      {paired ? <>
        <p>V1 y V2 se entrenaron con las mismas cosechas. V2 añade siete variables.</p>
        <CutoffConditions conditions={paired.conditions} />
      </> : <p>El escenario original usa otra serie de cosechas sintéticas. Sus errores se calculan sobre esa serie.</p>}
      <div className="simulation-metrics" aria-live="polite">
        <ErrorMetrics label={paired ? 'V1 · Historial' : 'Escenario original'} mae={result.mae} wape={result.wapePercent} />
        {paired && <ErrorMetrics label="V2 · Historial y variables" mae={paired.maeV2} wape={paired.wapePercentV2} />}
      </div>
      <table className="simulation-weeks" aria-label="Comparación semanal con datos sintéticos">
        <thead><tr>
          <th scope="col">Semana</th>
          <th scope="col">{paired ? 'V1' : 'Estimado'} (kg)</th>
          {paired && <th scope="col">V2 (kg)</th>}
          <th scope="col">Observado (kg)</th>
        </tr></thead>
        <tbody>{weeks.map(week => <tr key={week.weekStart}>
          <th scope="row">{shortDate.formatRange(new Date(week.weekStart), new Date(week.weekEnd))}</th>
          <Quantity kg={week.quantity} peak={peak} />
          {week.quantityV2 != null && <Quantity kg={week.quantityV2} peak={peak} />}
          <Quantity kg={week.observed} peak={peak} />
        </tr>)}</tbody>
      </table>
      <p>En estas siete semanas, el MAE mide el error absoluto medio en kg y el WAPE compara el error absoluto total con la cosecha simulada total. Estas cifras no miden el rendimiento en una finca real.</p>
      {paired && <HarvestValidationSummary crop={crop} rows={simulator.validation[crop]} />}
    </> : <p role="status">Sin fechas disponibles para esta selección.</p>}
  </>;
}

function Quantity({ kg, peak }: { kg: number; peak: number }) {
  return <td>{number(kg, 2)}<span aria-hidden="true" style={{ width: `${kg / peak * 100}%` }} /></td>;
}

function ErrorMetrics({ label, mae, wape }: { label: string; mae: number; wape: number | null }) {
  return <section aria-label={label}>
    <h3>{label}</h3>
    <dl>
      <div><dt>MAE</dt><dd>{number(mae, 2)} kg</dd></div>
      <div><dt>WAPE</dt><dd>{wape == null ? 'Sin base de cálculo' : `${number(wape, 2)} %`}</dd></div>
    </dl>
  </section>;
}

function CutoffConditions({ conditions }: { conditions: ReturnType<Simulator['compareHarvest']>['conditions'] }) {
  return <details className="simulation-conditions">
    <summary>Variables de V2 en la semana de corte</summary>
    <dl>
      <div><dt>Temperatura media</dt><dd>{number(conditions.temperature_c, 2)} °C</dd></div>
      <div><dt>Lluvia acumulada</dt><dd>{number(conditions.rainfall_mm, 2)} mm</dd></div>
      <div><dt>Humedad del suelo</dt><dd>{number(conditions.soil_moisture_pct, 2)} %</dd></div>
      <div><dt>Riego aplicado</dt><dd>{number(conditions.irrigation_mm, 2)} mm</dd></div>
      <div><dt>Nitrógeno aplicado</dt><dd>{number(conditions.nitrogen_kg_ha, 2)} kg/ha</dd></div>
      <div><dt>Edad media del racimo</dt><dd>{number(conditions.bunch_age_weeks, 2)} semanas</dd></div>
      <div><dt>Incidencia sanitaria</dt><dd>{number(conditions.disease_pct, 2)} %</dd></div>
    </dl>
    <p>V2 también usa el promedio de cada variable en las cuatro semanas que terminan en esta fecha.</p>
  </details>;
}
