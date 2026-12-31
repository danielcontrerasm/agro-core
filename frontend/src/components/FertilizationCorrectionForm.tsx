import { useState } from 'react';
import type { FormEvent } from 'react';
import { number } from '../lib/domain';
import type { FertilizationApplication } from '../lib/fertilization';

export default function FertilizationCorrectionForm({ application, unit, busy, onSave, onClose }: {
  application: FertilizationApplication;
  unit: string;
  busy: boolean;
  onSave: (correction: { operationId: string; version: number; quantity: number; reason: string }) => Promise<void>;
  onClose: () => void;
}) {
  // The same identifier is sent again if the response is lost.
  const [operationId] = useState(() => crypto.randomUUID());
  const [error, setError] = useState('');

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (busy) return;
    const form = new FormData(event.currentTarget);
    const quantity = Number(form.get('correctedQuantity'));
    const reason = String(form.get('correctionReason') ?? '').trim();
    if (!reason) return setError('Escribe el motivo de la corrección.');
    if (quantity === application.quantity) return setError('Indica una cantidad distinta a la registrada.');
    setError('');
    try {
      await onSave({ operationId, version: application.version ?? 0, quantity, reason });
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : 'No se pudo corregir la aplicación.');
    }
  }

  return <form className="fertilization-form" aria-label="Corregir cantidad aplicada" onSubmit={submit}>
    <fieldset className="fertilization-form-section" disabled={busy}>
      <legend>Corregir cantidad aplicada</legend>
      <div className="fertilization-form-grid">
        <p className="full-span">Registrado: {number(application.quantity, 6)} {unit}. La salida original se conserva. La diferencia se ajusta en el mismo lote y el gasto se recalcula con el costo unitario de la aplicación.</p>
        <label>Cantidad correcta ({unit})<input autoFocus name="correctedQuantity" type="number" min="0.000001" step="0.000001" required defaultValue={application.quantity} /></label>
        <label className="full-span">Motivo<textarea name="correctionReason" maxLength={4000} rows={3} required /></label>
        {error && <p className="form-error full-span" role="alert">{error}</p>}
      </div>
      <div className="form-actions">
        <button className="button secondary" type="button" onClick={onClose}>Volver</button>
        <button className="button" type="submit">{busy ? 'Guardando…' : 'Guardar corrección'}</button>
      </div>
    </fieldset>
  </form>;
}
