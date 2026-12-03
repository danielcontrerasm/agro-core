import { useEffect, useRef, useState } from 'react';
import type { FormEvent } from 'react';
import { MapPin } from 'lucide-react';
import { useApp } from '../context';
import { ApiError } from '../lib/api';
import type { Inspection } from '../lib/inspections';
import { focusHistory, recordFocus } from '../lib/inspection-focus';
import type { FocusGeometry, FocusVertex, InspectionFocus } from '../lib/inspection-focus';
import InspectionFocusMap from './InspectionFocusMap';

export default function InspectionFocusDetails({ inspection, onSaved, disabled, onBusy }: {
  inspection: Inspection; disabled: boolean; onSaved: () => void; onBusy: (busy: boolean) => void;
}) {
  const { data, mode } = useApp();
  const block = data.blocks.find(item => item.id === inspection.blockId);
  const row = data.rows.find(item => item.id === inspection.rowId);
  const [focus, setFocus] = useState<InspectionFocus>();
  const [retry, setRetry] = useState(0);
  const [loadError, setLoadError] = useState('');
  const [error, setError] = useState('');
  const [editing, setEditing] = useState(false);
  const [selectedVersion, selectVersion] = useState<number>();
  const [type, setType] = useState<'Point' | 'Polygon'>('Point');
  const [vertices, setVertices] = useState<FocusVertex[]>([]);
  const [lat, setLat] = useState('');
  const [lng, setLng] = useState('');
  const [method, setMethod] = useState('');
  const [accuracy, setAccuracy] = useState('');
  const [busy, setBusy] = useState(false);
  const [stale, setStale] = useState(false);
  const lastAttempt = useRef<{ body: string; id: string } | undefined>(undefined);
  useEffect(() => {
    if (mode === 'demo') return;
    let active = true;
    setLoadError(''); setFocus(undefined);
    focusHistory(inspection.id).then(saved => { if (active) setFocus(saved); })
      .catch(reason => { if (active) setLoadError(reason.message); });
    return () => { active = false; };
  }, [inspection.id, mode, retry]);

  const latest = focus?.revisions[0];
  const selected = focus?.revisions.find(item => item.version === selectedVersion) ?? latest;
  const hasBoundary = !!block?.geom?.coordinates[0]?.length;
  const hasRow = !inspection.rowId || !!row?.geom?.coordinates.length;
  const canRecord = !inspection.canceledAt && !!focus && hasBoundary && hasRow;
  let draft: FocusGeometry | undefined;
  if (type === 'Point' && vertices.length) draft = { type, coordinates: vertices[0] };
  if (type === 'Polygon' && vertices.length >= 3) draft = { type, coordinates: [[...vertices, vertices[0]]] };

  function add(point: FocusVertex) {
    if (type === 'Polygon' && vertices.length >= 1000) { setError('El polígono admite hasta 1000 vértices.'); return; }
    if (type === 'Polygon' && vertices.some(v => v[0] === point[0] && v[1] === point[1])) {
      setError('El vértice ya está en el perímetro.'); return;
    }
    setVertices(type === 'Point' ? [point] : [...vertices, point]);
    setLat(''); setLng(''); setError('');
  }

  function addCoordinates() {
    const x = Number(lng), y = Number(lat);
    if (!lat.trim() || !lng.trim() || !Number.isFinite(x) || !Number.isFinite(y) || Math.abs(x) > 180 || Math.abs(y) > 90) {
      setError('Ingresa una latitud de −90 a 90 y una longitud de −180 a 180.'); return;
    }
    add([x, y]);
  }

  async function save(event: FormEvent) {
    event.preventDefault();
    if (!focus || !draft || !canRecord || busy || disabled || stale) return;
    if (lat.trim() || lng.trim()) { setError('Añade las coordenadas escritas antes de guardar.'); return; }
    const payload = { captureMethod: method.trim(), accuracyMeters: accuracy ? Number(accuracy) : null, geometry: draft, version: latest?.version ?? 0 };
    const body = JSON.stringify(payload);
    if (lastAttempt.current?.body !== body) lastAttempt.current = { body, id: crypto.randomUUID() };
    setBusy(true); onBusy(true); setError('');
    try {
      const saved = await recordFocus(inspection.id, { ...payload, requestId: lastAttempt.current.id });
      setFocus({ focusId: saved.focusId, revisions: [saved, ...focus.revisions.filter(r => r.id !== saved.id)] });
      selectVersion(saved.version); setEditing(false); onSaved();
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'No se pudo guardar la delimitación.');
      if (reason instanceof ApiError && reason.status === 409) { setStale(true); setRetry(n => n + 1); }
    } finally { setBusy(false); onBusy(false); }
  }

  function startDrawing() {
    setEditing(true); setType('Point'); setVertices([]); setLat(''); setLng('');
    setMethod(''); setAccuracy(''); setError(''); setStale(false);
  }

  return <section className="inspection-detail-section inspection-focus" aria-label="Foco georreferenciado">
    <div className="inspection-section-heading"><h3>Ubicación del foco</h3>
      {canRecord && !editing && <button type="button" className="button secondary small" disabled={disabled} onClick={startDrawing}><MapPin size={15} />
        {latest ? 'Nueva delimitación' : 'Georreferenciar foco'}</button>}
    </div>
    {mode === 'demo' ? <p>Sin georreferenciar. La captura se habilita en fincas conectadas con el perímetro del bloque registrado.</p> :
      loadError ? <p role="alert">{loadError} <button type="button" className="text-button" onClick={() => setRetry(n => n + 1)}>Reintentar</button></p> :
      !focus ? <p>Cargando delimitaciones…</p> : !latest && <p>Sin georreferenciar · {block?.code}</p>}
    {focus && !inspection.canceledAt && (!hasBoundary || !hasRow) && <p>Para delimitar el foco, registra primero {hasBoundary ? 'la geometría del surco' : 'el perímetro del bloque'}.</p>}
    {latest && !editing && <label>Historial de delimitaciones del foco #{focus!.focusId}
      <select value={selected?.version} onChange={event => selectVersion(Number(event.target.value))}>
        {focus!.revisions.map(r => <option key={r.id} value={r.version}>Versión {r.version} · {new Date(r.recordedAt).toLocaleString('es-CO')} · Inspección #{r.inspectionId}</option>)}
      </select></label>}
    {(editing || selected) && <InspectionFocusMap block={block?.geom} row={row?.geom} geometry={editing ? draft : selected?.geometry}
      vertices={editing ? vertices : undefined} pointOnRow={editing && type === 'Point' && !!row} onAdd={editing && canRecord && !busy && !disabled ? add : undefined} />}
    {!editing && selected && <p>{selected.geometry.type === 'Point' ? 'Punto' : 'Polígono'} · {selected.captureMethod}
      {selected.accuracyMeters != null && ` · Precisión ${selected.accuracyMeters} m`} · {selected.recordedByName}</p>}
    {editing && stale && latest && <div role="status">
      <p>Versión vigente {latest.version} · {latest.recordedByName} · {new Date(latest.recordedAt).toLocaleString('es-CO')}. Tu dibujo sigue en el mapa.</p>
      <button type="button" className="button secondary" onClick={() => { setStale(false); setError(''); lastAttempt.current = undefined; }}>Continuar con la versión {latest.version}</button>
    </div>}
    {editing && <form onSubmit={save}><fieldset disabled={busy || disabled} className="inspection-form-grid">
      <legend>Delimitación del foco</legend>
      <label>Geometría<select value={type} onChange={event => { setType(event.target.value as typeof type); setVertices([]); setError(''); }}>
        <option value="Point">Punto</option><option value="Polygon">Polígono</option></select></label>
      <label>Método de captura<input required maxLength={250} value={method} onChange={event => setMethod(event.target.value)} /></label>
      <label>Precisión en metros (opcional)<input type="number" min=".001" max="99999999.999" step=".001" value={accuracy} onChange={event => setAccuracy(event.target.value)} /></label>
      <p className="inspection-full-row">{type === 'Point' ? row ? 'Marca el punto sobre el surco azul o añade sus coordenadas.' : 'Marca el punto en el plano o añade sus coordenadas.' :
        'Marca tres o más vértices en orden o añade sus coordenadas. El perímetro se cierra automáticamente.'}{type === 'Polygon' && row && ' El polígono debe intersectar el surco azul.'}</p>
      <label>Latitud del foco<input type="number" min="-90" max="90" step="any" value={lat} onChange={event => setLat(event.target.value)} /></label>
      <label>Longitud del foco<input type="number" min="-180" max="180" step="any" value={lng} onChange={event => setLng(event.target.value)} /></label>
      <button type="button" className="button secondary small" onClick={addCoordinates}>Añadir coordenadas</button>
      {vertices.length > 0 && <div className="inspection-full-row"><span>{type === 'Point' ? `Latitud ${vertices[0][1]}, longitud ${vertices[0][0]}` : `${vertices.length} vértices`}</span>{' '}
        <button type="button" className="text-button" onClick={() => setVertices(vertices.slice(0, -1))}>Deshacer último punto</button></div>}
      <div className="form-actions inspection-full-row"><button type="button" className="button secondary" onClick={() => { setEditing(false); setError(''); }}>Cancelar dibujo</button>
        <button className="button" disabled={!canRecord || stale || !draft || !method.trim()}>{busy ? 'Guardando…' : 'Guardar delimitación'}</button></div>
    </fieldset></form>}
    {error && <p className="form-error" role="alert">{error}</p>}
  </section>;
}
