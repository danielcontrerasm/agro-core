import { useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { ListChecks, RefreshCw } from 'lucide-react';
import { useApp } from '../context';
import { api } from '../lib/api';
import { demoPreparationOptions, readCalendarsForFarm } from '../lib/calendar';
import { localDate, statusLabels } from '../lib/domain';
import type { Cycle, PlantingAssignee, PlantingData, Preparation, PreparationTask } from '../lib/planting';
import { Badge, Notice } from './ui';

type Props = {
  cycle: Cycle;
  assignees: PlantingAssignee[];
  demoTask?: PreparationTask;
  onDemoChange: (update: (current: PlantingData) => PlantingData) => void;
};

const dayLabel = (date: string) => new Date(date + 'T12:00:00').toLocaleDateString('es-CO', { day: '2-digit', month: 'short', year: 'numeric' });

export default function PlantingPreparation({ cycle, assignees, demoTask, onDemoChange }: Props) {
  const { mode, farmId, role, notify, refresh, setTasks, tasks } = useApp();
  const [saved, setSaved] = useState<Preparation | null>(null);
  const [error, setError] = useState('');
  const [attempt, setAttempt] = useState(0);
  const [calendarId, setCalendarId] = useState(0);
  const [busy, setBusy] = useState(false);
  const preparation = mode === 'demo'
    ? { task: demoTask ?? null, options: demoPreparationOptions(readCalendarsForFarm(farmId), cycle) } : saved;
  const canSchedule = role !== 'WORKER' && !cycle.plantedOn && !['CLOSED', 'CANCELED'].includes(cycle.status);
  const option = preparation?.options.find(item => item.calendarId === calendarId) ?? preparation?.options[0];

  useEffect(() => {
    if (mode === 'demo') return;
    let active = true;
    setError('');
    setSaved(null);
    api.plantingPreparation(cycle.id)
      .then(result => { if (active) setSaved(result); })
      .catch(failure => { if (active) setError(failure instanceof Error ? failure.message : 'No se pudo consultar la preparación.'); });
    return () => { active = false; };
  }, [mode, cycle.id, attempt]);

  async function schedule(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!option || busy) return;
    const responsibleId = Number(new FormData(event.currentTarget).get('responsibleId'));
    setBusy(true);
    try {
      if (mode === 'demo') {
        createDemoTask(responsibleId);
      } else {
        const task = await api.plantingAction<PreparationTask>(`cycles/${cycle.id}/preparation-task`, { calendarId: option.calendarId, responsibleId });
        setSaved(current => current && { ...current, task });
        await refresh(true).catch(() => notify('Tarea creada. Recarga la página para verla en Mi trabajo de hoy.', true));
      }
      notify('Tarea de preparación creada.');
    } catch (failure) {
      notify(failure instanceof Error ? failure.message : 'No se pudo crear la tarea de preparación.', true);
    } finally {
      setBusy(false);
    }
  }

  function createDemoTask(responsibleId: number) {
    if (!option) return;
    const taskId = crypto.randomUUID();
    const responsibleName = assignees.find(person => person.userId === responsibleId)?.name ?? '#' + responsibleId;
    const task: PreparationTask = { ...option, taskId, responsibleId, responsibleName, status: 'pending' };
    onDemoChange(current => ({ ...current, preparations: { ...current.preparations, [cycle.id]: task } }));
    setTasks(previous => [...previous, {
      id: taskId, farmId, blockId: cycle.blockId, assigneeId: responsibleId, assignee: responsibleName, activity: 'planting',
      title: 'Preparación del lote · ' + cycle.code, date: option.scheduledOn, time: '07:00', priority: 'Media', status: 'pending',
      plantingClosed: false, version: 0,
      instructions: `Preparar el lote para el ciclo ${cycle.code}. La fecha sale del calendario «${option.seasonName}», con ${option.preparationLeadDays} días de preparación.`,
    }]);
  }

  const task = preparation?.task;
  const taskStatus = task && (tasks.find(item => item.id === String(task.taskId))?.status ?? task.status);
  return <section className="panel planting-tab-section" aria-label="Preparación del lote">
    <div className="planting-tab-section-heading">
      <div><h3>Preparación del lote</h3><p>Tarea con fecha según los días de preparación del calendario regional.</p></div>
      {taskStatus && <Badge tone={taskStatus === 'blocked' ? 'red' : 'green'}>{statusLabels[taskStatus]}</Badge>}
    </div>
    {error ? <><p className="form-error" role="alert">{error}</p>
      <button className="button secondary small" onClick={() => setAttempt(value => value + 1)}><RefreshCw size={14} />Reintentar</button></>
      : !preparation ? <p role="status">Consultando el calendario…</p>
        : task ? <p>Tarea #{task.taskId} para el {dayLabel(task.scheduledOn)} · Responsable: {task.responsibleName}. Calendario «{task.seasonName}», {task.preparationLeadDays} días antes de la siembra prevista.</p>
          : !canSchedule ? <p>Sin tarea de preparación.</p>
            : !option ? <Notice>Ninguna regla activa del calendario aplica a este ciclo con días de preparación. Revisa la región de la finca, el cultivo, la ventana y las reglas en Configuración.</Notice>
              : <form className="form-stack planting-form" onSubmit={schedule}>
                <label>Regla del calendario<select value={option.calendarId} onChange={event => setCalendarId(Number(event.target.value))}>
                  {preparation.options.map(item => <option key={item.calendarId} value={item.calendarId}>{item.seasonName} · {item.preparationLeadDays} días antes</option>)}
                </select></label>
                <label>Responsable de la preparación<select name="responsibleId" defaultValue="" required>
                  <option value="" disabled>Selecciona responsable</option>
                  {assignees.map(person => <option key={person.userId} value={person.userId}>{person.name}</option>)}
                </select></label>
                <p>Fecha de la tarea: {dayLabel(option.scheduledOn)}.{option.scheduledOn < localDate() && ' Esa fecha ya pasó y la tarea aparecerá atrasada.'}</p>
                <button className="button small" type="submit" disabled={busy}><ListChecks size={14} />{busy ? 'Guardando…' : 'Crear tarea de preparación'}</button>
              </form>}
  </section>;
}
