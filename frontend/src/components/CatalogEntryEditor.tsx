import { useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { useApp } from '../context';
import { api } from '../lib/api';
import { readCatalogDemo, readCatalogForFarm, saveCatalogDemo, updateDemoCatalog } from '../lib/catalog';
import type { CatalogChange, CropCatalog, CropVariety } from '../lib/catalog';
import { Modal, Notice } from './ui';

const stateLabel = (active: boolean) => active ? 'Activo' : 'Inactivo';

function describeChange(change: CatalogChange) {
  const pairs = [[change.previousName, change.name], [stateLabel(change.previousActive), stateLabel(change.active)]];
  return pairs.filter(([before, after]) => before !== after).map(([before, after]) => `${before} → ${after}`).join(' · ');
}

export default function CatalogEntryEditor({ crop, variety, onSaved, onClose }: {
  crop: CropCatalog; variety?: CropVariety; onSaved: (catalog: CropCatalog[]) => void; onClose: () => void;
}) {
  const { mode, farmId, profile, notify } = useApp();
  const entry = variety ?? crop;
  const varietyId = variety?.id ?? null;
  const [changes, setChanges] = useState<CatalogChange[]>(mode === 'demo' ? crop.changes ?? [] : []);
  const [historyError, setHistoryError] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    if (mode === 'demo') return;
    let active = true;
    api.catalogChanges(crop.id).then(loaded => { if (active) setChanges(loaded); })
      .catch(() => { if (active) setHistoryError('No se pudo consultar el historial de cambios.'); });
    return () => { active = false; };
  }, [mode, crop.id]);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    const update = { name: String(form.get('name')).trim(), active: form.get('state') === 'active' };
    setError('');
    if (!update.name) { setError('Completa el nombre.'); return; }
    setBusy(true);
    try {
      if (mode === 'live') {
        await api.updateCatalogEntry(crop.id, varietyId, { ...update, revision: entry.revision ?? 0 });
        onSaved(await api.cropCatalog(farmId));
      } else {
        if (!saveCatalogDemo(updateDemoCatalog(readCatalogDemo(), crop.id, varietyId, update, profile.user.name))) throw new Error('No se pudo guardar el catálogo en el navegador.');
        onSaved(readCatalogForFarm(farmId));
      }
      notify(variety ? 'Variedad actualizada.' : 'Cultivo actualizado.');
      onClose();
    } catch (failure) { setError(failure instanceof Error ? failure.message : 'No se pudo guardar el catálogo.'); }
    finally { setBusy(false); }
  }

  const entryChanges = changes.filter(change => change.varietyId === varietyId);
  return <Modal title={variety ? 'Editar variedad' : 'Editar cultivo'} onClose={() => !busy && onClose()}><form className="form-stack" onSubmit={submit}>
    <Notice>Cambia el nombre solo si es {variety ? 'la misma variedad' : 'el mismo cultivo'}: los perfiles nutricionales{variety ? '' : ' y la proyección de cosecha'} unen el nombre anterior y el nuevo. Los bloques, ciclos y materiales guardados conservan el nombre que tenían. Al desactivar, la opción deja de aparecer en los registros nuevos y los ciclos abiertos continúan.</Notice>
    <label>Código interno<input value={entry.code} disabled /></label>
    <label>Nombre visible<input name="name" required maxLength={150} defaultValue={entry.name} /></label>
    <label>Estado<select name="state" defaultValue={entry.active ? 'active' : 'inactive'}><option value="active">Activo</option><option value="inactive">Inactivo</option></select></label>
    {entryChanges.length > 0 && <div className="instructions"><h4>Historial de cambios</h4><ul>{entryChanges.map(change =>
      <li key={change.id}>{describeChange(change)} <small className="muted">{change.changedBy} · {new Date(change.changedAt).toLocaleString('es-CO')}</small></li>)}</ul></div>}
    {historyError && <p className="form-error" role="alert">{historyError}</p>}
    {error && <p className="form-error" role="alert">{error}</p>}
    <div className="form-actions"><button type="button" className="button secondary" disabled={busy} onClick={onClose}>Cancelar</button><button className="button" disabled={busy}>{busy ? 'Guardando…' : 'Guardar'}</button></div>
  </form></Modal>;
}
