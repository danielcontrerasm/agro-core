import { number } from '../lib/domain';
import { trainingRanges, waterFeatures } from '../lib/waterSimulation';
import type { WaterInputs } from '../lib/waterSimulation';

export const labels = {
  moisture: 'Humedad volumétrica (%)', soilTemp: 'Temperatura del suelo (°C)',
  et0: 'ET₀ media (mm/día)', vpd: 'Déficit de presión de vapor (kPa)',
  rain: 'Lluvia semanal (mm)', previousChange: 'Cambio de humedad (pp)',
};

export default function WaterRangeNotice({ inputs }: { inputs: WaterInputs }) {
  const outside = waterFeatures.flatMap((key, index) => {
    const [min, max] = trainingRanges[index];
    const value = inputs[key];
    return value != null && (value < min || value > max)
      ? [`${labels[key]} de ${number(min, 10)} a ${number(max, 10)}`] : [];
  });
  if (!outside.length) return null;
  return <div className="water-range">
    <strong>Fuera del rango de entrenamiento</strong>
    <p>La estimación es menos fiable. Estos fueron los intervalos de ajuste.</p>
    <ul>{outside.map(text => <li key={text}>{text}</li>)}</ul>
  </div>;
}
