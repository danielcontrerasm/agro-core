import { useEffect, useState } from 'react';
import { ChartNoAxesCombined } from 'lucide-react';
import { useApp } from '../context';
import { api } from '../lib/api';
import { number } from '../lib/domain';
import { productionUnits, type HarvestForecast, type ProductionRecord, type ProductionUnit } from '../lib/production';
import HarvestSimulationDialog from './HarvestSimulationDialog';
import './harvest-forecast.css';

const cropNames = {
  Banano: ['banana', 'banano'],
  Plátano: ['plantain', 'platano', 'plátano'],
};
const methods = {
  MOVING_AVERAGE: 'Promedio móvil',
  LAST_WEEK: 'Última semana',
  SEASONAL_AVERAGE: 'Promedio estacional de cinco semanas',
  KNN: 'Semanas similares (KNN)',
};
const shortDate = new Intl.DateTimeFormat('es-CO', { day: 'numeric', month: 'short', timeZone: 'UTC' });
const fullDate = new Intl.DateTimeFormat('es-CO', { dateStyle: 'long', timeZone: 'UTC' });

type Selection = Pick<HarvestForecast, 'crop' | 'yieldUnit'>;

function initialSelection(records: ProductionRecord[]): Selection {
  for (const record of records) {
    const name = record.crop?.trim().toLowerCase() ?? '';
    const [crop] = Object.entries(cropNames).find(([, aliases]) => aliases.includes(name)) ?? [];
    if (crop && productionUnits.some(unit => unit.value === record.yieldUnit)) {
      return { crop, yieldUnit: record.yieldUnit };
    }
  }
  return { crop: 'Banano', yieldUnit: 'kg' };
}

export default function HarvestForecastPanel({ records }: { records: ProductionRecord[] }) {
  const { mode, farmId } = useApp();
  const [{ crop, yieldUnit }, setSelection] = useState(() => initialSelection(records));
  const [showSimulation, setShowSimulation] = useState(false);
  return <section className="panel harvest-forecast" aria-labelledby="harvest-forecast-title">
    <div className="forecast-heading">
      <div>
        <h2 id="harvest-forecast-title"><ChartNoAxesCombined size={20} aria-hidden="true" />Harvest AI · Proyección semanal</h2>
        <p>Cantidad cosechada en toda la finca, sin incluir rechazos ni aplicar los filtros del historial.</p>
      </div>
      {mode === 'live' && <div className="forecast-selectors">
        <label>Cultivo<select value={crop} onChange={event => setSelection({ crop: event.target.value, yieldUnit })}>
          {Object.keys(cropNames).map(name => <option key={name}>{name}</option>)}
        </select></label>
        <label>Unidad de proyección<select value={yieldUnit} onChange={event => setSelection({ crop, yieldUnit: event.target.value as ProductionUnit })}>
          {productionUnits.map(unit => <option key={unit.value} value={unit.value}>{unit.label}</option>)}
        </select></label>
      </div>}
    </div>
    {mode === 'demo' ? <p>Conecta tu finca para proyectar siete semanas de banano o plátano con tus registros de cosecha.</p>
      : <ForecastQuery key={`${farmId}-${crop}-${yieldUnit}`} farmId={farmId} crop={crop} yieldUnit={yieldUnit} records={records} />}
    <div className="forecast-simulation-action">
      <button className="button secondary" aria-haspopup="dialog" onClick={() => setShowSimulation(true)}>Probar CatBoost</button>
      <span>Simulación independiente con datos sintéticos</span>
    </div>
    {showSimulation && <HarvestSimulationDialog onClose={() => setShowSimulation(false)} />}
  </section>;
}

function ForecastQuery({ farmId, crop, yieldUnit, records }: Selection & { farmId: number; records: ProductionRecord[] }) {
  const [retry, setRetry] = useState(0);
  const [forecast, setForecast] = useState<HarvestForecast | 'error' | null>(null);

  useEffect(() => {
    let active = true;
    setForecast(null);
    api.harvestForecast(farmId, crop, yieldUnit).then(result => {
      if (!active) return;
      if (result?.farmId !== farmId || result.crop !== crop || result.yieldUnit !== yieldUnit ||
        !Number.isFinite(Date.parse(result.historyThrough)) || !Array.isArray(result.weeks) ||
        result.weeks.some(week => !Number.isFinite(Date.parse(week.weekStart)) || !Number.isFinite(Date.parse(week.weekEnd)) ||
          !Number.isFinite(week.quantity))) {
        setForecast('error');
        return;
      }
      setForecast(result);
    }).catch(() => { if (active) setForecast('error'); });
    return () => { active = false; };
  }, [farmId, crop, yieldUnit, records, retry]);

  if (forecast === 'error') return <div className="forecast-error" role="alert">
    <span>No se pudo consultar la proyección de cosecha.</span>
    <button className="button secondary small" onClick={() => setRetry(value => value + 1)}>Reintentar proyección</button>
  </div>;
  if (!forecast) return <p role="status">Calculando la proyección…</p>;
  return <ForecastResults forecast={forecast} />;
}

function ForecastResults({ forecast }: { forecast: HarvestForecast }) {
  const { historyThrough, consecutiveWeeks, requiredWeeks, yieldUnit, weeks } = forecast;
  const cutoff = fullDate.format(new Date(historyThrough));
  if (!weeks.length) return <p role="status">
    <strong>Historial insuficiente.</strong> Semanas consecutivas con registros hasta el domingo {cutoff} · {consecutiveWeeks} de {requiredWeeks} necesarias. Revisa los cortes de este cultivo en {yieldUnit}. Cada corte debe tener fecha y cultivo registrados.
  </p>;

  const peak = Math.max(...weeks.map(week => week.quantity));
  return <>
    <p role="status">Historial hasta el {cutoff} · {consecutiveWeeks} semanas consecutivas. La primera estimación cubre toda la semana en curso y no se ajusta con los cortes de esta semana.</p>
    <ol aria-label="Cosecha proyectada por semana">
      {weeks.map(week => <li key={week.weekStart}>
        <span>{shortDate.formatRange(new Date(week.weekStart), new Date(week.weekEnd))}</span>
        <strong>{number(week.quantity, 3)} {yieldUnit}</strong>
        <span className="forecast-track" aria-hidden="true"><span style={{ width: `${peak ? week.quantity / peak * 100 : 0}%` }} /></span>
      </li>)}
    </ol>
    <details>
      <summary>Método y error histórico por semana</summary>
      <p>El error absoluto medio (MAE) mide cuánto se desvió la estimación en las semanas usadas para elegir el método. El error futuro puede ser distinto.</p>
      <ul>
        {weeks.map((week, index) => <li key={week.weekStart}>
          <strong>Semana {index + 1}</strong> · {methods[week.method]} · {week.mae == null ? 'Sin validación histórica'
            : `MAE de ${number(week.mae, 3)} ${yieldUnit} en ${week.validationWeeks} ${week.validationWeeks === 1 ? 'semana' : 'semanas'}`}
        </li>)}
      </ul>
    </details>
  </>;
}
