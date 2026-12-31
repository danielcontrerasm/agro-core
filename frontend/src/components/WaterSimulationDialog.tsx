import { useEffect, useState } from 'react';
import type { IrrigationSector } from '../lib/irrigation';
import { Modal } from './ui';
import './water-simulation.css';

type Sources = { sectors: IrrigationSector[]; demo: boolean };

export default function WaterSimulationDialog({ sectors, demo, onClose }: Sources & { onClose: () => void }) {
  const [loaded, setLoaded] = useState<typeof import('./WaterSimulator') | 'error' | null>(null);
  const [retry, setRetry] = useState(0);
  useEffect(() => {
    let active = true;
    setLoaded(null);
    import('./WaterSimulator').then(result => {
      if (active) setLoaded(result);
    }).catch(() => { if (active) setLoaded('error'); });
    return () => { active = false; };
  }, [retry]);

  return <Modal wide className="water-simulation" title="Water AI · Humedad del suelo" onClose={onClose}>
    <div className="water-simulation-body">
      <p>Estima la humedad de la próxima semana. El modelo es experimental y no indica cuánto ni cuándo regar.</p>
      {loaded === 'error' ? <div className="water-load-error" role="alert">
        No se pudo cargar el simulador.
        <button type="button" className="button secondary" onClick={() => setRetry(retry + 1)}>Reintentar</button>
      </div> : !loaded ? <p role="status">Cargando Water AI…</p> :
        <loaded.WaterSimulator sectors={sectors} demo={demo} />}
    </div>
  </Modal>;
}
