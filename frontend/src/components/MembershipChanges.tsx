import { useEffect, useState } from 'react';
import { History } from 'lucide-react';
import { api } from '../lib/api';
import { roleLabels } from '../lib/domain';
import { farmBusinessTimeZone } from '../lib/farm-business-date';
import type { MemberChange } from '../lib/types';
import { Panel } from './ui';

const momentLabel = (instant: string) =>
  new Date(instant).toLocaleString('es-CO', { dateStyle: 'medium', timeStyle: 'short', timeZone: farmBusinessTimeZone });

const accessLabels = { SUSPEND: 'Acceso suspendido', RESTORE: 'Acceso restaurado', REVOKE: 'Acceso revocado' };

function describe({ action, previousRole, role }: MemberChange) {
  if (action !== 'ASSIGN') return accessLabels[action];
  return previousRole ? `${roleLabels[previousRole]} → ${roleLabels[role]}` : `Recibió acceso como ${roleLabels[role]}`;
}

/** The revision changes after each team update, so an open history shows it. */
export default function MembershipChanges({ farmId, revision }: { farmId: number; revision: number }) {
  const [isOpen, setIsOpen] = useState(false);
  const [changes, setChanges] = useState<MemberChange[]>([]);
  const [nextBeforeId, setNextBeforeId] = useState<number | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    if (!isOpen) return;
    let active = true;
    setLoading(true); setError('');
    api.memberChanges(farmId).then(page => {
      if (!active) return;
      setChanges(page.entries); setNextBeforeId(page.nextBeforeId);
    }).catch(() => { if (active) setError('No se pudo consultar el historial de permisos.'); })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [isOpen, farmId, revision, attempt]);

  async function loadOlder(beforeId: number) {
    setLoading(true); setError('');
    try {
      const page = await api.memberChanges(farmId, beforeId);
      // A reload while this page was on its way starts the list again from the newest change.
      setChanges(current => current.at(-1)?.id === beforeId ? [...current, ...page.entries] : current);
      setNextBeforeId(current => current === beforeId ? page.nextBeforeId : current);
    } catch { setError('No se pudieron cargar los cambios anteriores.'); } finally { setLoading(false); }
  }

  return <Panel className="member-history" title="Historial de permisos" action={<button className="button secondary small" aria-expanded={isOpen} onClick={() => setIsOpen(shown => !shown)}><History size={15} />{isOpen ? 'Ocultar historial' : 'Ver historial'}</button>}>
    {!isOpen ? <p className="muted">Consulta quién cambió los permisos de cada persona y cuándo.</p> : <>
      {changes.length > 0 && <div className="table-wrap"><table><thead><tr><th>Persona</th><th>Cambio</th><th>Quién lo hizo</th><th>Fecha en Colombia</th></tr></thead><tbody>
        {changes.map(change => <tr key={change.id}><td>{change.userName}</td><td>{describe(change)}</td><td>{change.changedByName}</td><td>{momentLabel(change.changedAt)}</td></tr>)}
      </tbody></table></div>}
      {loading && <p className="muted">Cargando historial…</p>}
      {error && <><p className="form-error" role="alert">{error}</p>{!changes.length && <button className="button secondary small" onClick={() => setAttempt(previous => previous + 1)}>Reintentar historial</button>}</>}
      {!loading && !error && !changes.length && <p className="muted">Aún no hay cambios registrados.</p>}
      {!loading && nextBeforeId != null && <button className="button secondary small" onClick={() => void loadOlder(nextBeforeId)}>Cargar cambios anteriores</button>}
      <p className="page-note">El historial empieza con el primer cambio hecho desde que existe este registro.</p>
    </>}
  </Panel>;
}
