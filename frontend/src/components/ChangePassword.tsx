import { useState } from 'react';
import type { FormEvent } from 'react';
import { KeyRound } from 'lucide-react';
import { api, ApiError } from '../lib/api';
import { Panel } from './ui';

export default function ChangePassword({ email, notify }: { email: string; notify: (message: string, isError?: boolean) => void }) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = event.currentTarget; const fields = new FormData(form);
    const currentPassword = String(fields.get('currentPassword')); const newPassword = String(fields.get('newPassword'));
    setError('');
    if (newPassword !== fields.get('confirmation')) { setError('La confirmación no coincide con la contraseña nueva.'); return; }
    if (newPassword === currentPassword) { setError('La contraseña nueva debe ser distinta de la actual.'); return; }
    setBusy(true);
    try {
      await api.changePassword(currentPassword, newPassword);
      form.reset();
      notify('Contraseña actualizada. Cerramos tus demás sesiones.');
    } catch (failure) {
      setError(failure instanceof ApiError && failure.status >= 400 && failure.status < 500 ? failure.message
        : 'No se pudo confirmar el cambio. Intenta entrar con la contraseña nueva antes de repetirlo.');
    } finally { setBusy(false); }
  }

  return <Panel title="Cambiar contraseña"><form className="form-stack" onSubmit={submit}>
    <input type="text" name="username" autoComplete="username" value={email} readOnly hidden />
    <label>Contraseña actual<input type="password" name="currentPassword" autoComplete="current-password" required maxLength={64} disabled={busy} /></label>
    <label>Contraseña nueva<input type="password" name="newPassword" autoComplete="new-password" required minLength={12} maxLength={64} disabled={busy} /></label>
    <label>Repite la contraseña nueva<input type="password" name="confirmation" autoComplete="new-password" required maxLength={64} disabled={busy} /></label>
    <p className="muted">Usa entre 12 y 64 caracteres. Al guardarla se cierran tus sesiones en otros dispositivos.</p>
    {error && <p className="form-error" role="alert">{error}</p>}
    <div className="form-actions"><button className="button" disabled={busy}><KeyRound size={16} />{busy ? 'Guardando…' : 'Cambiar contraseña'}</button></div>
  </form></Panel>;
}
