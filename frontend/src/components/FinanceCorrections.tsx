import { useEffect, useState } from 'react';
import { financeApi, financeCategoryLabels, financeTypeLabels, formatCop } from '../lib/costs';
import type { FinanceCorrection, FinanceEntry, FinanceEntryValues } from '../lib/costs';
import { farmBusinessTimeZone } from '../lib/farm-business-date';
import { Modal } from './ui';

const fields: { label: string; display: (values: FinanceEntryValues) => string }[] = [
  { label: 'Fecha', display: values => new Date(`${values.entryDate}T12:00:00`).toLocaleDateString('es-CO') },
  { label: 'Tipo', display: values => financeTypeLabels[values.type] },
  { label: 'Categoría', display: values => financeCategoryLabels[values.category] },
  { label: 'Valor', display: values => formatCop(values.amount) },
  { label: 'Descripción', display: values => values.description },
  { label: 'Ubicación', display: values => [values.fieldName, values.blockCode].filter(Boolean).join(' · ') || 'Sin ubicación vinculada' },
];

export default function FinanceCorrections({ entry, onClose }: { entry: FinanceEntry; onClose: () => void }) {
  const [corrections, setCorrections] = useState<FinanceCorrection[] | 'error'>();
  const [retry, setRetry] = useState(0);

  useEffect(() => {
    let active = true;
    setCorrections(undefined);
    financeApi.corrections(entry.farmId, entry.id)
      .then(result => { if (active) setCorrections(result); })
      .catch(() => { if (active) setCorrections('error'); });
    return () => { active = false; };
  }, [entry.farmId, entry.id, retry]);

  return <Modal title="Correcciones del movimiento" onClose={onClose}>
    <p className="muted">{entry.description} · {formatCop(entry.amount)}</p>
    {corrections === 'error' ? <p className="form-error" role="alert">No se pudieron cargar las correcciones.{' '}
      <button type="button" className="text-button" onClick={() => setRetry(value => value + 1)}>Reintentar</button></p>
      : !corrections ? <p role="status">Cargando correcciones…</p>
        : <>
          {!corrections.length && <p className="muted">Sin correcciones registradas.</p>}
          {entry.version > corrections.length && <p className="muted">Otras ediciones de este movimiento no conservan sus valores. Son anteriores a este historial o no cambiaron sus datos.</p>}
          {corrections.map(correction => <article className="activity-detail-section" key={correction.id}>
            <p><strong>{correction.correctedByName}</strong> · <time dateTime={correction.correctedAt}>{new Date(correction.correctedAt).toLocaleString('es-CO', { timeZone: farmBusinessTimeZone, dateStyle: 'medium', timeStyle: 'short' })}</time></p>
            <p>{correction.reason ?? 'Sin motivo registrado.'}</p>
            <ul>{fields.filter(field => field.display(correction.before) !== field.display(correction.after)).map(field =>
              <li key={field.label}><strong>{field.label}.</strong> Antes: {field.display(correction.before)}. Después: {field.display(correction.after)}.</li>)}</ul>
          </article>)}
        </>}
  </Modal>;
}
