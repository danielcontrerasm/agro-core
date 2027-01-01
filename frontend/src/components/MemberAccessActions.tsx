import { useState } from 'react';
import { api, ApiError } from '../lib/api';
import type { Member, MemberAccessAction } from '../lib/types';
import { Modal, Notice } from './ui';

const actions: Record<MemberAccessAction, { label: string; title: string; effect: string; done: string }> = {
  suspend: { label: 'Suspender', title: 'Suspender acceso', effect: 'Dejará de entrar a la finca desde su próxima acción y conservará su rol. Puedes restaurar el acceso cuando quieras.', done: 'Acceso suspendido.' },
  restore: { label: 'Restaurar', title: 'Restaurar acceso', effect: 'Volverá a entrar a la finca con el rol que tenía.', done: 'Acceso restaurado.' },
  revoke: { label: 'Revocar', title: 'Revocar acceso', effect: 'Saldrá del equipo y dejará de entrar a la finca desde su próxima acción. Para que vuelva tendrás que asignarle un rol de nuevo.', done: 'Acceso revocado.' },
};

export default function MemberAccessActions({ farmId, member, onChanged, notify }: {
  farmId: number; member: Member; onChanged: () => void; notify: (message: string, isError?: boolean) => void;
}) {
  const [action, setAction] = useState<MemberAccessAction | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  async function confirm(chosen: MemberAccessAction) {
    setBusy(true); setError('');
    try {
      await api.changeMemberAccess(farmId, member.userId, chosen);
      notify(actions[chosen].done);
    } catch (failure) {
      if (failure instanceof ApiError && failure.status >= 400 && failure.status < 500) {
        setError(failure.message); setBusy(false);
        return;
      }
      notify('No se pudo confirmar el cambio. Revisa el acceso en el equipo antes de repetirlo.', true);
    }
    setBusy(false); setAction(null);
    onChanged();
  }

  return <>
    {(member.status === 'SUSPENDED' ? ['restore', 'revoke'] as const : ['suspend', 'revoke'] as const).map(option =>
      <button key={option} className="text-button" aria-label={`${actions[option].title} de ${member.name}`} onClick={() => { setError(''); setAction(option); }}>{actions[option].label}</button>)}
    {action && <Modal title={actions[action].title} onClose={() => !busy && setAction(null)}><div className="form-stack">
      <p><strong>{member.name}</strong> · {member.email}</p>
      <p>{actions[action].effect}</p>
      {action !== 'restore' && <Notice>Sus registros se conservan y sus tareas pendientes siguen a su nombre. Cambia el responsable donde se pueda y en los turnos recurrentes de riego. Las tareas de riego y siembra ya generadas no admiten otro responsable: un administrador o supervisor debe registrar su ejecución.</Notice>}
      {error && <p className="form-error" role="alert">{error}</p>}
      <div className="form-actions"><button type="button" className="button secondary" disabled={busy} onClick={() => setAction(null)}>Cancelar</button><button type="button" className="button" disabled={busy} onClick={() => void confirm(action)}>{busy ? 'Guardando…' : actions[action].title}</button></div>
    </div></Modal>}
  </>;
}
