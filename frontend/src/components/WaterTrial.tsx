import { useState } from 'react';
import { Eye, EyeOff, SlidersHorizontal } from 'lucide-react';
import { number } from '../lib/domain';
import { simulateTrial, trialSummary, trialWeeks, waterNodes } from '../lib/waterSimulation';
import type { WaterInputs } from '../lib/waterSimulation';
import WaterRangeNotice from './WaterRangeNotice';
import './water-trial.css';

type Trial = ReturnType<typeof simulateTrial>;
const monday = new Intl.DateTimeFormat('es-CO', { weekday: 'long', day: 'numeric', month: 'short', year: 'numeric', timeZone: 'UTC' });
const shortDate = new Intl.DateTimeFormat('es-CO', { day: '2-digit', month: '2-digit', timeZone: 'UTC' });
const moisture = (value: number) => `${number(value, 3)} %`;
const points = (value: number) => `${number(value, 4)} pp`;

export default function WaterTrial({ onCustomize }: { onCustomize: (inputs: WaterInputs) => void }) {
  const [node, setNode] = useState(waterNodes[0]);
  const [selectedWeek, setSelectedWeek] = useState('');
  const [revealed, setRevealed] = useState(false);
  const weeks = node ? trialWeeks(node) : [];
  const week = weeks.includes(selectedWeek) ? selectedWeek : weeks.at(-1);
  const trial = week ? simulateTrial(node, week) : null;

  return <div className="water-trial">
    <div className="water-trial-controls">
      <label>Nodo de medición
        <select value={node} disabled={!waterNodes.length} onChange={event => { setNode(event.target.value); setRevealed(false); }}>
          {waterNodes.map(id => <option key={id} value={id}>{id}</option>)}
        </select>
      </label>
      <label>Semana de referencia
        <select value={week ?? ''} disabled={!weeks.length} onChange={event => { setSelectedWeek(event.target.value); setRevealed(false); }}>
          {weeks.map(date => <option key={date} value={date}>{monday.format(new Date(date))}</option>)}
        </select>
      </label>
    </div>
    {trial ? <>
      <section className="water-trial-forecast" aria-label="Pronóstico de humedad a siete días">
        <h3>Humedad volumétrica para la semana del {monday.format(new Date(trial.targetWeek))}</h3>
        <div className="water-trial-predictions">
          <dl>
            <div><dt>LightGBM</dt><dd>{moisture(trial.predicted)}</dd></div>
            <div><dt>Repetir última lectura</dt><dd>{moisture(trial.inputs.moisture)}</dd></div>
          </dl>
          <button type="button" className="button" aria-expanded={revealed} onClick={() => setRevealed(!revealed)}>
            {revealed ? <EyeOff size={16} aria-hidden /> : <Eye size={16} aria-hidden />}
            {revealed ? 'Ocultar medición' : 'Revelar medición'}
          </button>
        </div>
        <div aria-live="polite" aria-atomic="true">
          {revealed && <dl className="water-trial-errors">
            <div><dt>Medición observada</dt><dd>{moisture(trial.observed)}</dd></div>
            <div><dt>Error de LightGBM</dt><dd>{points(Math.abs(trial.predicted - trial.observed))}</dd></div>
            <div><dt>Error al repetir</dt><dd>{points(Math.abs(trial.inputs.moisture - trial.observed))}</dd></div>
          </dl>}
        </div>
      </section>
      <WaterRangeNotice inputs={trial.inputs} />
      <div className="water-trial-analysis">
        <MoistureChart trial={trial} revealed={revealed} />
        <section className="water-trial-inputs">
          <h3>Condiciones de referencia</h3>
          <dl>
            <div><dt>Temperatura del suelo</dt><dd>{number(trial.inputs.soilTemp, 2)} °C</dd></div>
            <div><dt>ET0</dt><dd>{reading(trial.inputs.et0, 'mm/día')}</dd></div>
            <div><dt>VPD</dt><dd>{reading(trial.inputs.vpd, 'kPa')}</dd></div>
            <div><dt>Lluvia</dt><dd>{reading(trial.inputs.rain, 'mm')}</dd></div>
            <div><dt>Cambio semanal</dt><dd>{trial.inputs.previousChange == null ? 'Sin dato' : points(trial.inputs.previousChange)}</dd></div>
          </dl>
          <button type="button" className="button secondary" onClick={() => onCustomize(trial.inputs)}>
            <SlidersHorizontal size={15} aria-hidden />Ajustar condiciones
          </button>
        </section>
      </div>
      <p>Los lunes marcan el inicio de cada semana. Los errores y cambios se expresan en puntos porcentuales (pp).</p>
    </> : <p role="status">Sin semanas disponibles para este nodo.</p>}
    <TrialSummary />
    <p>Ensayo de banano Williams bajo cubierta en Varela, Magdalena. Datos semanales adaptados de{' '}
      <a tabIndex={0} href="https://doi.org/10.17632/wmb385343f.1" target="_blank" rel="noreferrer">Yesica Beltran (2026)</a>,{' '}
      <a tabIndex={0} href="https://creativecommons.org/licenses/by/4.0/" target="_blank" rel="noreferrer">CC BY 4.0</a>.
    </p>
  </div>;
}

function reading(value: number | null, unit: string) {
  return value == null ? 'Sin dato' : `${number(value, 2)} ${unit}`;
}

function MoistureChart({ trial, revealed }: { trial: Trial; revealed: boolean }) {
  const rows = [...trial.history, {
    week: trial.targetWeek, predicted: trial.predicted, observed: revealed ? trial.observed : null, baseline: trial.inputs.moisture,
  }];
  // Each forecast's baseline is the reading from the preceding week.
  const start = new Date(rows[0].week);
  start.setUTCDate(start.getUTCDate() - 7);
  const series = [{ week: start.toISOString().slice(0, 10), observed: rows[0].baseline, predicted: null }, ...rows];
  const values = series.flatMap(row => [row.observed, row.predicted]).filter((v): v is number => v != null);
  const low = Math.floor(Math.min(...values) * 100) / 100;
  const step = Math.max(1, Math.ceil((Math.max(...values) - low) * 100 / 3)) / 100;
  const x = (index: number) => `${index * 100 / (series.length - 1)}%`;
  const y = (value: number) => 115 - (value - low) * 34 / step;
  const description = series.map(row => [
    shortDate.format(new Date(row.week)),
    row.predicted == null ? '' : `estimación ${moisture(row.predicted)}`,
    row.observed == null ? '' : `medición ${moisture(row.observed)}`,
  ].filter(Boolean).join(', '));

  return <figure className="water-trial-chart">
    <figcaption>
      <h3>Humedad del suelo (%)</h3>
      <div><span>LightGBM</span><span>Medición</span></div>
    </figcaption>
    <svg role="img" aria-label={`Humedad por semana. ${description.join('. ')}`}>
      {[0, 1, 2, 3].map(index => <g key={index}>
        <line x1="0" x2="100%" y1={115 - 34 * index} y2={115 - 34 * index} stroke="#dce7e9" />
        <text x="-10" y={119 - 34 * index} textAnchor="end">{number(low + index * step, 2)}</text>
      </g>)}
      {series.map((row, index) => {
        const previous = series[index - 1];
        return <g key={row.week}>
          <title>{description[index]}</title>
          <text x={x(index)} y="140" textAnchor="middle">{shortDate.format(new Date(row.week))}</text>
          {previous?.predicted != null && row.predicted != null &&
            <line x1={x(index - 1)} x2={x(index)} y1={y(previous.predicted)} y2={y(row.predicted)}
              stroke="var(--trial-blue)" strokeWidth="2.5" strokeDasharray="5 3" />}
          {previous?.observed != null && row.observed != null &&
            <line x1={x(index - 1)} x2={x(index)} y1={y(previous.observed)} y2={y(row.observed)} stroke="var(--trial-green)" strokeWidth="2" />}
          {row.predicted != null && <circle cx={x(index)} cy={y(row.predicted)} r="5" fill="#fff" stroke="var(--trial-blue)" strokeWidth="2.5" />}
          {row.observed != null && <circle cx={x(index)} cy={y(row.observed)} r="3" fill="var(--trial-green)" />}
        </g>;
      })}
    </svg>
  </figure>;
}

function TrialSummary() {
  const { count, nodes, mae, baselineMae, rmse, baselineRmse } = trialSummary;
  return <details className="water-trial-summary">
    <summary tabIndex={0}>Comparar los {count} pares del ensayo</summary>
    <p>Resultados de prueba de los {nodes} nodos, independientes de la selección. El MAE promedia el error absoluto y el RMSE da más peso a los errores grandes. En ambos, menos es mejor.</p>
    <table aria-label="Validación del ensayo de Varela">
      <thead><tr><th scope="col">Método</th><th scope="col">MAE</th><th scope="col">RMSE</th></tr></thead>
      <tbody>
        <tr><th scope="row">LightGBM</th><td>{points(mae)}</td><td>{points(rmse)}</td></tr>
        <tr><th scope="row">Repetir última lectura</th><td>{points(baselineMae)}</td><td>{points(baselineRmse)}</td></tr>
      </tbody>
    </table>
    <p>LightGBM redujo el error medio absoluto en {points(baselineMae - mae)} en este ensayo controlado. Falta validar el modelo a campo abierto antes de usarlo para programar el riego.</p>
  </details>;
}
