import { useEffect, useState } from 'react';
import { useApp } from '../context';
import { api } from '../lib/api';
import { number } from '../lib/domain';
import type { Cycle } from '../lib/planting';
import { changedHarvestFields, productionUnits, qualityGrades, type HarvestCorrection, type HarvestSnapshot, type ProductionRecord } from '../lib/production';

type Field = ReturnType<typeof changedHarvestFields>[number];

const labels: Record<Field, string> = {
  fieldId: 'Ubicación', blockId: 'Ubicación', rowId: 'Ubicación', cropCycleId: 'Ciclo de cultivo',
  recordedAt: 'Fecha y hora del registro', actualHarvestDate: 'Fecha de cosecha', expectedHarvestDate: 'Fecha prevista de cosecha',
  plantingDate: 'Fecha de siembra', growthStage: 'Etapa', crop: 'Cultivo', variety: 'Variedad', harvestedAreaHa: 'Área cosechada',
  estimatedYield: 'Rendimiento estimado', harvestedQuantity: 'Cantidad cosechada', yieldUnit: 'Unidad', qualityGrade: 'Calidad o grado',
  rejectedQuantity: 'Cantidad rechazada', rejectedReason: 'Motivo del rechazo', notes: 'Notas de cosecha',
};

type Props = { record: ProductionRecord; cycles: Map<number, Cycle>; locationLabel: (record: HarvestSnapshot) => string };

export default function HarvestCorrections({ record, cycles, locationLabel }: Props) {
  const { mode } = useApp();
  const [saved, setSaved] = useState<HarvestCorrection[] | 'error'>();
  const [retry, setRetry] = useState(0);

  useEffect(() => {
    if (mode === 'demo') return;
    let active = true;
    setSaved(undefined);
    api.harvestCorrections(record.id)
      .then(result => { if (active) setSaved(result); })
      .catch(() => { if (active) setSaved('error'); });
    return () => { active = false; };
  }, [mode, record.id, retry]);

  function display(field: Field, values: HarvestSnapshot) {
    const value = values[field];
    if (labels[field] === 'Ubicación') return locationLabel(values);
    if (value == null || value === '') return 'Sin dato';
    switch (field) {
      case 'cropCycleId': return cycles.get(Number(value))?.code ?? `Ciclo #${value}`;
      case 'recordedAt': return new Date(value).toLocaleString('es-CO');
      case 'actualHarvestDate': case 'expectedHarvestDate': case 'plantingDate':
        return new Date(`${value}T12:00:00`).toLocaleDateString('es-CO');
      case 'harvestedAreaHa': return `${number(Number(value), 3)} ha`;
      case 'estimatedYield': case 'harvestedQuantity': case 'rejectedQuantity':
        return `${number(Number(value), 3)} ${values.yieldUnit ?? ''}`.trim();
      case 'growthStage': return value === 'HARVEST' ? 'Cosecha' : value;
      case 'yieldUnit': return productionUnits.find(unit => unit.value === value)?.label ?? value;
      case 'qualityGrade': return qualityGrades.find(grade => grade.value === value)?.label ?? value;
      default: return value;
    }
  }

  const corrections = mode === 'demo' ? record.corrections ?? [] : saved;
  return <section className="activity-detail-section" aria-label="Correcciones">
    <div className="panel-heading"><h3>Correcciones</h3></div>
    {corrections === 'error' ? <p className="form-error" role="alert">No se pudieron cargar las correcciones.{' '}
      <button type="button" className="text-button" onClick={() => setRetry(value => value + 1)}>Reintentar</button></p>
      : !corrections ? <p role="status">Cargando correcciones…</p>
        : !corrections.length ? <p className="muted">Sin correcciones registradas.</p>
          : corrections.map(correction => <article key={correction.version}>
            <p><strong>{correction.correctedByName}</strong> · <time dateTime={correction.correctedAt}>{new Date(correction.correctedAt).toLocaleString('es-CO')}</time></p>
            <p>{correction.reason ?? 'Sin motivo registrado.'}</p>
            <ul>
              {changedHarvestFields(correction.before, correction.after)
                // A change of place can touch the field, the block and the row. It is shown once.
                .filter((field, index, fields) => fields.findIndex(other => labels[other] === labels[field]) === index)
                .map(field => <li key={field}><strong>{labels[field]}.</strong> Antes: {display(field, correction.before)}. Después: {display(field, correction.after)}.</li>)}
            </ul>
          </article>)}
  </section>;
}
