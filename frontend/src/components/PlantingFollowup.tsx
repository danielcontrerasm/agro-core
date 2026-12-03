import { useRef, useState } from 'react';
import type { FormEvent } from 'react';
import { useApp } from '../context';
import { api, ApiError } from '../lib/api';
import { localDate } from '../lib/domain';
import type { Cycle, EstablishmentCheck, MaterialLot, PlantingAssignee, PlantingData, Resowing } from '../lib/planting';
import type { Row } from '../lib/types';
import { Badge, Empty, Modal, Notice } from './ui';

type Action = { kind: 'schedule'; check: EstablishmentCheck }
  | { kind: 'execute' | 'verify'; check: EstablishmentCheck; record: Resowing };
type Props = {
  cycle: Cycle;
  rows: Row[];
  resowings: Resowing[];
  materials: MaterialLot[];
  assignees: PlantingAssignee[];
  onDemoChange: (update: (current: PlantingData) => PlantingData) => void;
  onSaved: () => Promise<void>;
};
const statusLabels = { SCHEDULED: 'Programada', EXECUTED: 'Ejecutada', VERIFIED: 'Verificada', CANCELED: 'Cancelada' };
const titles = { schedule: 'Programar resiembra', execute: 'Registrar resiembra', verify: 'Verificar prendimiento' };
const submitLabels = { schedule: 'Crear tarea de resiembra', execute: 'Guardar ejecución', verify: 'Guardar verificación' };
const dateLabel = (date: string) => new Date(date + 'T12:00:00').toLocaleDateString('es-CO');
const quantity = (plants: number) => plants.toLocaleString('es-CO');

export default function PlantingFollowup({ cycle, rows, resowings, materials, assignees, onDemoChange, onSaved }: Props) {
  const { mode, farmId, role, profile, notify, setTasks, refresh, tasks } = useApp();
  const [action, setAction] = useState<Action | null>(null);
  const [lotId, setLotId] = useState<number>(0);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const submitting = useRef(false);
  const canManage = role !== 'WORKER';
  const openCycle = cycle.status !== 'CLOSED' && cycle.status !== 'CANCELED';
  const today = localDate();
  const availableLots = materials.filter(lot => (lot.quantityAvailable ?? 0) >= 1);
  const lot = availableLots.find(item => item.id === lotId);
  const checks = cycle.establishmentChecks ?? [];
  const rowLabel = (rowId: number) => rows.find(row => row.id === rowId)?.rowCode ?? '#' + rowId;
  const missingPlants = (check: EstablishmentCheck) => Math.max(0, check.deadPlants - check.replacedPlants);
  const maxPlanned = action ? Math.min(missingPlants(action.check), Math.floor(lot?.quantityAvailable ?? 0)) : 0;

  function open(next: Action) {
    setError('');
    setAction(next);
    if (next.kind === 'schedule') setLotId(0);
  }

  async function save(path: string, payload: object, demo: () => void, message: string) {
    if (submitting.current) return;
    submitting.current = true;
    setBusy(true);
    setError('');
    try {
      if (mode === 'demo') demo();
      else await api.plantingAction(path, payload);
    } catch (failure) {
      setError(failure instanceof ApiError && failure.status === 0
        ? 'No se pudo confirmar el registro. Puedes reintentar con los mismos datos.'
        : failure instanceof Error ? failure.message : 'No se pudo guardar la resiembra.');
      submitting.current = false;
      setBusy(false);
      return;
    }
    setAction(null);
    if (mode === 'live') {
      try {
        await Promise.all([onSaved(), refresh(true)]);
      } catch {
        notify(message + ' Recarga la página para actualizar la lista de tareas.', true);
        submitting.current = false;
        setBusy(false);
        return;
      }
    }
    notify(message);
    submitting.current = false;
    setBusy(false);
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!action) return;
    const form = new FormData(event.currentTarget);
    const { check } = action;
    if (action.kind === 'schedule') {
      const responsibleId = Number(form.get('responsibleId'));
      const scheduledOn = String(form.get('scheduledOn'));
      const plannedPlants = Number(form.get('plannedPlants'));
      const rowId = check.rowId;
      if (!rowId || !lot || plannedPlants < 1 || plannedPlants > maxPlanned) {
        setError('Revisa las plantas pendientes de reponer y el saldo disponible del lote.');
        return;
      }
      const payload = { responsibleId, scheduledOn, materialLotId: lot.id, plannedPlants };
      await save('establishment-checks/' + check.id + '/resowings', payload, () => {
        const taskId = crypto.randomUUID();
        onDemoChange(current => {
          const records = current.resowings ?? [];
          const id = Math.max(0, ...records.map(record => record.id)) + 1;
          const record: Resowing = { id, cycleId: cycle.id, checkId: check.id, rowId, taskId, ...payload, status: 'SCHEDULED' };
          return { ...current, resowings: [...records, record] };
        });
        setTasks(previous => [...previous, {
          id: taskId, farmId, blockId: cycle.blockId, date: scheduledOn, time: '07:00', priority: 'Media', status: 'pending',
          assigneeId: responsibleId, assignee: assignees.find(person => person.userId === responsibleId)?.name ?? '#' + responsibleId,
          activity: 'planting', title: 'Resiembra · ' + cycle.code + ' · ' + rowLabel(rowId),
          instructions: 'Reponer ' + plannedPlants + ' plantas con material del lote #' + lot.id + '.',
          resowingCycleId: cycle.id, resowingCheckId: check.id, resowingStatus: 'SCHEDULED', version: 0,
        }]);
      }, 'Tarea de resiembra creada.');
      return;
    }

    const { record } = action;
    const isExecution = action.kind === 'execute';
    const payload = isExecution
      ? { executedOn: String(form.get('executedOn')), replantedPlants: Number(form.get('replantedPlants')) }
      : { verifiedOn: String(form.get('verifiedOn')), establishedPlants: Number(form.get('establishedPlants')) };
    const status = isExecution ? 'EXECUTED' : 'VERIFIED';
    await save('resowings/' + record.id + (isExecution ? '/execution' : '/verification'), payload, () => {
      onDemoChange(current => ({ ...current, resowings: (current.resowings ?? []).map(item =>
        item.id === record.id ? { ...item, ...payload, status } : item) }));
      setTasks(previous => previous.map(task => task.id === String(record.taskId)
        ? { ...task, status: isExecution ? 'review' : 'completed', resowingStatus: status, version: (task.version ?? 0) + 1 }
        : task));
    }, isExecution ? 'Ejecución de resiembra registrada.' : 'Prendimiento verificado.');
  }

  return <section className="panel planting-tab-section">
    <div className="planting-tab-section-heading"><div><h3>Seguimientos</h3><p>Controles de mortalidad y resiembras por surco.</p></div><Badge tone="neutral">{checks.length} controles</Badge></div>
    {checks.length ? <div className="planting-record-list">
      {checks.map(check => {
        const record = resowings.find(item => item.checkId === check.id);
        const pending = missingPlants(check);
        return <article className="planting-record-item" key={check.id} id={'establishment-check-' + check.id} tabIndex={-1}>
          <div className="planting-record-item-top"><strong>Control del {dateLabel(check.checkedOn)}</strong><Badge tone="neutral">{check.uniformity || 'Registrado'}</Badge></div>
          <p>{check.rowId ? 'Surco ' + rowLabel(check.rowId) : 'Control general del ciclo'}</p>
          <p>Revisadas: {quantity(check.plantsChecked)} · Vivas: {quantity(check.survivingPlants)} · Muertas: {quantity(check.deadPlants)} · Repuestas al control: {quantity(check.replacedPlants)}</p>
          {check.causes && <small>{check.causes}</small>}{check.notes && <small>{check.notes}</small>}
          {record ? <div className="planting-resowing-history">
            <div className="planting-record-item-top"><strong>Resiembra</strong><Badge tone={record.status === 'CANCELED' ? 'neutral' : 'green'}>{statusLabels[record.status]}</Badge></div>
            <p>Tarea #{record.taskId} · Responsable: {assignees.find(person => person.userId === record.responsibleId)?.name
              ?? tasks.find(task => task.id === String(record.taskId))?.assignee ?? '#' + record.responsibleId}</p>
            <p>Lote de material #{record.materialLotId} {materials.find(item => item.id === record.materialLotId)?.sourceReference}</p>
            <dl>
              <div><dt>Programación · {dateLabel(record.scheduledOn)}</dt><dd>{quantity(record.plannedPlants)} plantas previstas</dd></div>
              {record.executedOn && <div><dt>Resiembra · {dateLabel(record.executedOn)}</dt><dd>{quantity(record.replantedPlants ?? 0)} plantas resembradas</dd></div>}
              {record.verifiedOn && <div><dt>Verificación · {dateLabel(record.verifiedOn)}</dt><dd>{quantity(record.establishedPlants ?? 0)} plantas prendidas de {quantity(record.replantedPlants ?? 0)} resembradas</dd></div>}
            </dl>
            {record.status === 'SCHEDULED' && openCycle && (canManage || record.responsibleId === profile.user.id) &&
              <button className="button secondary small" onClick={() => open({ kind: 'execute', record, check })}>Registrar resiembra</button>}
            {record.status === 'EXECUTED' && canManage &&
              <button className="button secondary small" onClick={() => open({ kind: 'verify', record, check })}>Verificar prendimiento</button>}
          </div> : pending > 0 && openCycle && canManage && (check.rowId
              ? <button className="button secondary small" onClick={() => open({ kind: 'schedule', check })}>Programar resiembra</button>
              : <small>Para programar la resiembra, registra la mortalidad en un control con surco.</small>)}
        </article>;
      })}
    </div> : <Empty title="Sin seguimiento" description="Registra el primer control después de la ejecución de campo." />}
    {action && <Modal title={titles[action.kind]} onClose={() => { if (!busy) setAction(null); }}>
      <form className="form-stack planting-form" onSubmit={submit}>
        <Notice>
          Surco {rowLabel(action.check.rowId!)} · Control del {dateLabel(action.check.checkedOn)}.
          {action.kind === 'schedule' && ' ' + quantity(missingPlants(action.check)) + ' plantas pendientes de reponer en este control.'}
          {action.kind === 'execute' && ' Lote #' + action.record.materialLotId + ' · ' + quantity(action.record.plannedPlants) + ' plantas reservadas.'}
          {action.kind === 'verify' && ' Lote #' + action.record.materialLotId + ' · ' + quantity(action.record.replantedPlants ?? 0) + ' plantas resembradas.'}
        </Notice>
        {action.kind === 'schedule' && <>
          <label>Responsable<select name="responsibleId" defaultValue="" required><option value="" disabled>Selecciona responsable</option>{assignees.map(person => <option key={person.userId} value={person.userId}>{person.name}</option>)}</select></label>
          <label>Fecha programada<input type="date" name="scheduledOn" defaultValue={today} min={action.check.checkedOn} required /></label>
          <label>Lote de material<select name="materialLotId" value={lotId || ''} onChange={event => setLotId(Number(event.target.value))} required>
            <option value="" disabled>{availableLots.length ? 'Selecciona lote' : 'Sin material disponible'}</option>
            {availableLots.map(item => <option key={item.id} value={item.id}>#{item.id} · {item.sourceReference ?? item.supplier} · {quantity(item.quantityAvailable ?? 0)} disponibles</option>)}
          </select></label>
          <label>Plantas a resembrar<input key={lotId} name="plannedPlants" type="number" min="1" step="1" max={maxPlanned} defaultValue={maxPlanned || ''} required /></label>
        </>}
        {action.kind === 'execute' && <>
          <label>Fecha de resiembra<input type="date" name="executedOn" defaultValue={today} min={action.check.checkedOn} max={today} required /></label>
          <label>Plantas resembradas<input type="number" name="replantedPlants" min="1" max={action.record.plannedPlants} step="1" required /></label>
        </>}
        {action.kind === 'verify' && <>
          <label>Fecha de verificación<input type="date" name="verifiedOn" defaultValue={today} min={action.record.executedOn ?? undefined} max={today} required /></label>
          <label>Plantas prendidas<input type="number" name="establishedPlants" min="0" max={action.record.replantedPlants ?? 0} step="1" required /></label>
        </>}
        {error && <p className="form-error" role="alert">{error}</p>}
        <div className="form-actions"><button className="button secondary" type="button" disabled={busy} onClick={() => setAction(null)}>Cancelar</button>
          <button className="button" type="submit" disabled={busy || (action.kind === 'schedule' && maxPlanned < 1)}>{busy ? 'Guardando…' : submitLabels[action.kind]}</button>
        </div>
      </form>
    </Modal>}
  </section>;
}
