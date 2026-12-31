import { useEffect, useRef, useState } from 'react';
import type { FormEvent } from 'react';
import { ChartSpline, SlidersHorizontal } from 'lucide-react';
import { number } from '../lib/domain';
import type { IrrigationSector } from '../lib/irrigation';
import type { WaterInputs } from '../lib/waterSimulation';
import { nextReadingChange, predictMoisture, readingIssue, waterFeatures } from '../lib/waterSimulation';
import WaterTrial from './WaterTrial';
import WaterRangeNotice, { labels } from './WaterRangeNotice';

export type WaterSources = { sectors: IrrigationSector[]; demo: boolean; blockName: (id: number) => string };

export function WaterSimulator(sources: WaterSources) {
  const [scenario, setScenario] = useState<'trial' | 'manual' | WaterInputs>('trial');
  return <>
    <div className="water-modes" role="group" aria-label="Modo del simulador">
      <button type="button" aria-pressed={scenario === 'trial'} onClick={() => setScenario('trial')}>
        <ChartSpline size={17} aria-hidden />Ensayo de Varela
      </button>
      <button type="button" aria-pressed={scenario !== 'trial'} onClick={() => { if (scenario === 'trial') setScenario('manual'); }}>
        <SlidersHorizontal size={17} aria-hidden />Simulación libre
      </button>
    </div>
    {scenario === 'trial' ? <WaterTrial onCustomize={setScenario} /> :
      <FreeSimulation {...sources} initial={scenario === 'manual' ? undefined : scenario} />}
  </>;
}

function FreeSimulation({ sectors, demo, blockName, initial }: WaterSources & { initial?: WaterInputs }) {
  const [source, setSource] = useState(initial ? 'trial' : 'manual');
  const [now, setNow] = useState(Date.now);
  const select = useRef<HTMLSelectElement>(null);
  useEffect(() => {
    if (initial) {
      select.current?.focus();
      select.current?.closest('[role="dialog"]')?.scrollTo(0, 0);
    }
  }, [initial]);
  useEffect(() => {
    let timer: number | undefined;
    function refresh() {
      window.clearTimeout(timer);
      const time = Date.now();
      setNow(time);
      const next = nextReadingChange(sectors, time);
      if (next !== null) {
        // A sector can stay valid for 720 hours, beyond the browser timeout limit.
        timer = window.setTimeout(refresh, Math.min(next - Date.now(), 2_147_483_647));
      }
    }
    refresh();
    window.addEventListener('focus', refresh);
    window.addEventListener('pageshow', refresh);
    document.addEventListener('visibilitychange', refresh);
    return () => {
      window.clearTimeout(timer);
      window.removeEventListener('focus', refresh);
      window.removeEventListener('pageshow', refresh);
      document.removeEventListener('visibilitychange', refresh);
    };
  }, [sectors]);
  const sector = sectors.find(item => String(item.id) === source);
  const issue = sector ? readingIssue(sector, now)
    : source === 'manual' || source === 'trial' ? null : 'El sector ya no está disponible.';
  const reading = sector?.latest;
  return <div className="water-free">
    <label>Origen de la humedad
      <select ref={select} value={source} onChange={event => { setNow(Date.now()); setSource(event.target.value); }}>
        <option value="manual">Entrada manual</option>
        {initial && <option value="trial">Condiciones del ensayo de Varela</option>}
        {sectors.map(item => {
          const reason = readingIssue(item, now);
          return <option key={item.id} value={item.id} disabled={!!reason}>
            {item.name} · {blockName(item.blockId)} · #{item.id} · {reason ?? `${number(item.latest!.value, 3)} % a ${item.depthCm} cm`}
          </option>;
        })}
      </select>
    </label>
    {issue ? <p className="form-error" role="alert">{issue}. Elige otro origen.</p> :
      reading ? <p>{demo ? 'Dato ficticio de demostración' : 'Última lectura del sector'} del {new Date(reading.recordedAt).toLocaleString('es-CO')}.
        {' '}Es una muestra puntual. Úsala solo como ejemplo de media semanal.</p> :
        <p>{source === 'trial' ? 'Modifica las condiciones del ensayo para explorar otro escenario.' :
          sectors.length ? 'Ingresa los promedios de una semana o usa la última lectura volumétrica de un sector.' :
            'No hay sectores disponibles. Puedes ingresar los promedios semanales a mano.'}</p>}
    <ScenarioForm key={JSON.stringify([source, reading?.id, reading?.recordedAt, reading?.value, issue])}
      initial={source === 'trial' ? initial : undefined} sector={sector}
      disabled={!!issue} refreshAge={() => setNow(Date.now())} />
    <p>El cálculo se realiza en este navegador. Los valores que pruebes no se guardan ni cambian la programación de riego.</p>
  </div>;
}

type Result = { inputs: WaterInputs; predicted: number };

function ScenarioForm({ initial, sector, disabled, refreshAge }: {
  initial?: WaterInputs; sector?: IrrigationSector; disabled: boolean; refreshAge: () => void;
}) {
  const [result, setResult] = useState<Result>();
  const [error, setError] = useState('');
  const output = useRef<HTMLElement>(null);
  useEffect(() => { if (result) output.current?.scrollIntoView({ block: 'nearest' }); }, [result]);
  function resetResult() {
    setResult(undefined);
    setError('');
  }
  function calculate(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    resetResult();
    if (sector && readingIssue(sector)) {
      refreshAge();
      return;
    }
    const form = new FormData(event.currentTarget);
    function optional(key: keyof WaterInputs) {
      const field = form.get(key);
      if (!field) return null;
      // Preserve the original precision of unchanged trial values around tree thresholds.
      const original = initial?.[key];
      return original != null && Number(field) === Number(original.toFixed(10)) ? original : Number(field);
    }
    const inputs = {
      moisture: sector?.latest?.value ?? optional('moisture') ?? NaN, soilTemp: optional('soilTemp') ?? NaN,
      et0: optional('et0'), vpd: optional('vpd'), rain: optional('rain'), previousChange: optional('previousChange'),
    };
    try {
      setResult({ inputs, predicted: predictMoisture(inputs) });
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : 'Revisa las condiciones.');
    }
  }
  return <form className="water-conditions" onSubmit={calculate} onInput={resetResult}>
    <div className="water-fields">
      {waterFeatures.map(key => {
        const moisture = key === 'moisture';
        const required = moisture || key === 'soilTemp';
        const value = moisture && sector ? sector.latest?.value : initial?.[key];
        return <label key={key}>{labels[key]}
          <input type="number" name={key} step="any" required={required} readOnly={moisture && !!sector}
            min={key === 'previousChange' ? -100 : key === 'soilTemp' ? -273.15 : 0}
            max={moisture || key === 'previousChange' ? 100 : undefined}
            defaultValue={value == null ? '' : Number(value.toFixed(10))} placeholder={required ? 'Obligatorio' : 'Opcional'} />
        </label>;
      })}
    </div>
    <p>Usa datos de la última semana completa. El cambio es la humedad de esa semana menos la anterior, en puntos porcentuales (pp). Deja en blanco lo que desconozcas.</p>
    {error && <p className="form-error" role="alert">{error}</p>}
    <button type="submit" className="button" disabled={disabled}>Calcular estimación</button>
    {result && <section ref={output} className="water-result" aria-label="Resultado de la simulación" aria-live="polite">
      <h3>Humedad volumétrica de la próxima semana</h3>
      <dl>
        <div><dt>LightGBM</dt><dd>{number(result.predicted, 3)} %</dd></div>
        <div><dt>Repetir última lectura</dt><dd>{number(result.inputs.moisture, 3)} %</dd></div>
        <div><dt>Cambio estimado</dt><dd>{result.predicted > result.inputs.moisture ? '+' : ''}{number(result.predicted - result.inputs.moisture, 4)} pp</dd></div>
      </dl>
      <WaterRangeNotice inputs={result.inputs} />
      <p>Modelo entrenado con banano Williams bajo cubierta en Varela. Falta validarlo a campo abierto.</p>
    </section>}
  </form>;
}
