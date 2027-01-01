import { useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { useApp } from '../context';
import { api } from '../lib/api';
import { describeLocation } from '../lib/location-geometry';
import type { GeometryChange, LocationTarget } from '../lib/location-geometry';
import { Modal, Notice } from './ui';

export default function LocationGeometryEditor({ target, onClose }: { target: LocationTarget; onClose: () => void }) {
  const { refresh, notify } = useApp();
  // The farm reloads when the window regains focus. The form keeps the outline and revision that the user opened.
  const [{ resource, place }] = useState(target);
  const { title, name, measure } = describeLocation(target);
  const [changes, setChanges] = useState<GeometryChange[]>([]);
  const [historyError, setHistoryError] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    let active = true;
    api.geometryChanges(resource, place.id).then(loaded => { if (active) setChanges(loaded); })
      .catch(() => { if (active) setHistoryError('No se pudo consultar el historial del contorno.'); });
    return () => { active = false; };
  }, [resource, place.id]);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    const reason = String(form.get('reason')).trim();
    setError('');
    let coordinates: unknown;
    try { coordinates = JSON.parse(String(form.get('coordinates'))); } catch { /* The check below explains the format. */ }
    if (!Array.isArray(coordinates)) { setError('Escribe las coordenadas como una lista JSON.'); return; }
    if (!reason) { setError('Escribe el motivo del cambio.'); return; }
    setBusy(true);
    try {
      await api.reshape(resource, place.id, { [resource === 'rows' ? 'line' : 'polygon']: { coordinates }, reason, revision: place.geometryRevision ?? 0 });
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : 'No se pudo guardar el contorno.');
      setBusy(false);
      return;
    }
    onClose();
    try { await refresh(true); notify('Contorno actualizado.'); }
    catch { notify('El contorno se guardó, pero no se pudo actualizar la vista. Pulsa Actualizar.', true); }
  }

  return <Modal title={title} onClose={() => !busy && onClose()}><form className="form-stack" onSubmit={submit}>
    <p><strong>{name}</strong></p>
    <Notice>Solo cambia la ubicación en el mapa. {measure ? `Se conservan ${measure} y los registros guardados.` : 'Los registros guardados se conservan.'}{resource === 'blocks' && ' La cobertura de fertilización de las aplicaciones anteriores conserva el contorno que tenían.'}{resource !== 'fields' && ' Los focos de inspección conservan su punto y pueden quedar fuera; en la próxima visita, márcalos sobre la nueva ubicación.'}</Notice>
    <label>Coordenadas {resource === 'rows' ? 'de la línea' : 'del polígono'}<textarea name="coordinates" rows={6} required defaultValue={JSON.stringify(place.geom?.coordinates)} /><small>Formato JSON en orden [longitud, latitud].</small></label>
    <label>Motivo<textarea name="reason" required maxLength={2000} rows={2} /></label>
    {changes.length > 0 && <div className="instructions"><h4>Cambios del contorno</h4><ul>{changes.map(change => <li key={change.id}>
      {change.reason} <small className="muted">{change.changedBy} · {new Date(change.changedAt).toLocaleString('es-CO')}</small>
      <details><summary>Ver coordenadas anteriores</summary><code style={{ overflowWrap: 'anywhere' }}>{JSON.stringify(change.previousGeom.coordinates)}</code></details>
    </li>)}</ul></div>}
    {historyError && <p className="form-error" role="alert">{historyError}</p>}
    {error && <p className="form-error" role="alert">{error}</p>}
    <div className="form-actions"><button type="button" className="button secondary" disabled={busy} onClick={onClose}>Cancelar</button><button className="button" disabled={busy}>{busy ? 'Guardando…' : 'Guardar contorno'}</button></div>
  </form></Modal>;
}
