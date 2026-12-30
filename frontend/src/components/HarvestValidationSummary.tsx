import { useState } from 'react';
import { number } from '../lib/domain';
import type { SimulatedCrop, validation } from '../lib/harvestSimulation';
import './harvest-validation.css';

type Props = { crop: SimulatedCrop; rows: (typeof validation)[SimulatedCrop] };

export default function HarvestValidationSummary({ crop, rows }: Props) {
  const [metric, setMetric] = useState<'mae' | 'wape_percent'>('wape_percent');
  const [open, setOpen] = useState(false);
  const unit = metric === 'mae' ? 'kg' : '%';
  return <details className="harvest-validation" onToggle={event => setOpen(event.currentTarget.open)}>
    <summary tabIndex={0}>Comparar resultados en las cuatro fincas de {crop.toLocaleLowerCase('es')}</summary>
    <p>Para cada plazo se evaluaron {rows[0].count} cosechas sintéticas de 2025. El resultado incluye las cuatro fincas de prueba y todas las fechas, independientemente del corte elegido.</p>
    <label>Medida de error
      <select disabled={!open} value={metric} onChange={event => setMetric(event.target.value === 'mae' ? 'mae' : 'wape_percent')}>
        <option value="wape_percent">WAPE (%)</option>
        <option value="mae">MAE (kg)</option>
      </select>
    </label>
    <table aria-label={`Error por plazo para ${crop} en ${unit}`}>
      <thead><tr><th scope="col">Plazo</th><th scope="col">V1</th><th scope="col">V2</th><th scope="col">Estacional</th></tr></thead>
      <tbody>{rows.map(row => {
        const errors = [row.v1[metric], row.v2[metric], row.seasonal_5w[metric]];
        const lowest = Math.min(...errors);
        return <tr key={row.horizon}>
          <th scope="row">{row.horizon} {row.horizon === 1 ? 'semana' : 'semanas'}</th>
          {errors.map((value, i) => <td key={i}>
            {value === lowest ? <strong>{number(value, 2)}</strong> : number(value, 2)}
          </td>)}
        </tr>;
      })}</tbody>
    </table>
    <p>En negrita, el menor error de cada fila. V1 se reentrenó con las mismas cosechas que V2. La referencia estacional promedia cinco semanas centradas en la misma época del año anterior.</p>
  </details>;
}
