import { useState } from 'react';
import type { FormEvent } from 'react';
import { number } from '../lib/domain';
import { farmDateTimeInput } from '../lib/farm-business-date';
import type { FertilizationTask } from '../lib/fertilization';

export type OccurrenceAction = 'reschedule' | 'cancel-balance';

export default function FertilizationOccurrenceForm({ action, occurrence, unit, busy, onSave, onClose }: {
  action: OccurrenceAction;
  occurrence: FertilizationTask;
  unit: string;
  busy: boolean;
  onSave: (reason: string, scheduledOn?: string) => Promise<void>;
  onClose: () => void;
}) {
  const reschedule = action === 'reschedule';
  const title = reschedule ? 'Reprogramar ocurrencia' : 'Cancelar saldo pendiente';
  const [error, setError] = useState('');
  const nextDate = new Date(`${farmDateTimeInput().slice(0, 10)}T00:00:00Z`);
  nextDate.setUTCDate(nextDate.getUTCDate() + 1);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (busy) return;
    const form = new FormData(event.currentTarget);
    const reason = String(form.get('reason') ?? '').trim();
    if (!reason) {
      setError('Escribe el motivo del cambio.');
      return;
    }
    setError('');
    try {
      await onSave(reason, reschedule ? String(form.get('scheduledOn')) : undefined);
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : 'No se pudo actualizar la ocurrencia.');
    }
  }

  return <form className="fertilization-form" aria-label={title} onSubmit={submit}>
    <fieldset className="fertilization-form-section" disabled={busy}>
      <legend>{title} · Tarea #{occurrence.taskId}</legend>
      <div className="fertilization-form-grid">
        {reschedule
          ? <label>Nueva fecha<input autoFocus name="scheduledOn" type="date" required defaultValue={occurrence.occurrenceOn} min={nextDate.toISOString().slice(0, 10)} /></label>
          : <p className="full-span">Se cancelarán {number(occurrence.pendingQuantity ?? 0, 6)} {unit} pendientes. Se conservan {number(occurrence.appliedQuantity ?? 0, 6)} {unit} aplicados y sus registros.</p>}
        <label className="full-span">Motivo<textarea autoFocus={!reschedule} name="reason" maxLength={4000} rows={3} required /></label>
        {error && <p className="form-error full-span" role="alert">{error}</p>}
      </div>
      <div className="form-actions">
        <button className="button secondary" type="button" onClick={onClose}>Volver</button>
        <button className="button" type="submit">{busy ? 'Guardando…' : reschedule ? 'Guardar nueva fecha' : 'Confirmar cancelación'}</button>
      </div>
    </fieldset>
  </form>;
}
