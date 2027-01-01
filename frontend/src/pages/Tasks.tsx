import { useEffect, useState } from 'react';
import { Plus, Clock3, CheckCircle2, Play, ArrowRight, Ban, Eye, OctagonAlert, Layers, MapPin, UserRound, CalendarDays, AlertTriangle, ClipboardCheck, LayoutGrid, List, Leaf, Droplets, Sprout, Wheat, Bug } from 'lucide-react';
import { useApp } from '../context';
import { todayTasks, statusLabels, activityLabels, plantingAllowsTransition } from '../lib/domain';
import { farmDay } from '../lib/farm-business-date';
import type { Task } from '../lib/types';
import { Badge, Donut, Empty, Modal, Panel } from '../components/ui';
import { TaskForm } from '../components/Forms';
import TaskChanges from '../components/TaskChanges';
import FarmMap from '../components/FarmMap';
import '../workday.css';

const activityIcons = { fertilization: Sprout, irrigation: Droplets, scouting: Bug, planting: Leaf, harvest: Wheat };
const statusIcons = { pending: Clock3, progress: Play, review: Eye, blocked: OctagonAlert, completed: CheckCircle2 };
const statusFilters: { value: 'all' | Task['status']; label: string }[] = [
  { value: 'all', label: 'Todas' },
  { value: 'pending', label: 'Pendientes' },
  { value: 'progress', label: 'En curso' },
  { value: 'review', label: 'Por revisar' },
  { value: 'blocked', label: 'Bloqueadas' },
  { value: 'completed', label: 'Completadas' },
];
const workflowSteps: Task['status'][] = ['pending', 'progress', 'review', 'completed'];
const priorityLevels = { Baja: 1, Media: 2, Alta: 3 };

function StatusPill({ status, canceled = false }: { status: Task['status']; canceled?: boolean }) {
  const Icon = canceled ? Ban : statusIcons[status];
  return <span className="work-status"><span className="work-status-icon"><Icon size={14} strokeWidth={2.4} aria-hidden="true" /></span>{canceled ? 'Cancelada' : statusLabels[status]}</span>;
}

// Una tarea bloqueada no conserva la etapa anterior, por eso su recorrido se muestra detenido.
function StatusTrack({ status }: { status: Task['status'] }) {
  const reached = workflowSteps.indexOf(status);
  return <span className="work-track" aria-hidden="true">{workflowSteps.map((step, index) => <i key={step} className={index <= reached ? 'reached' : ''} />)}</span>;
}

function PriorityLevel({ priority }: { priority: Task['priority'] }) {
  return <span className={`work-priority ${priority === 'Alta' ? 'high' : ''}`}>
    <span className="work-priority-bars" aria-hidden="true">{[1, 2, 3].map(level => <i key={level} className={level <= priorityLevels[priority] ? 'on' : ''} />)}</span>
    Prioridad {priority.toLowerCase()}
  </span>;
}

export default function Tasks() {
  const { mode, data, farmId, tasks, canceledTasks, updateTask, date, setDate, role, profile, search, notify, openInspection } = useApp();
  const [filter, setFilter] = useState('all');
  const [assignee, setAssignee] = useState('all');
  const [block, setBlock] = useState(0);
  const [view, setView] = useState<'grid' | 'list'>('grid');
  const [newTask, setNewTask] = useState(false);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [notes, setNotes] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const demo = mode === 'demo';
  useEffect(() => { setSelectedId(null); setNewTask(false); setAssignee('all'); setBlock(0); setError(''); }, [farmId, mode]);
  const inFarm = (task: Task) => demo ? data.blocks.some(block => block.id === task.blockId) : task.farmId === farmId;
  const scoped = tasks.filter(inFarm);
  const dayTasks = todayTasks(scoped, date, demo && role === 'WORKER' ? profile.user.name : undefined);
  const canceledToday = canceledTasks.filter(task => inFarm(task) && task.date === date && (!demo || role !== 'WORKER' || task.assignee === profile.user.name));
  const selected = [...scoped, ...canceledTasks.filter(inFarm)].find(task => task.id === selectedId && task.inspectionWorkActive !== false);
  const location = (task: Task) => {
    const block = data.blocks.find(item => item.id === task.blockId);
    return block ? `${block.field.name} · ${block.code}` : data.fields.find(field => field.id === task.fieldId)?.name ?? 'Ubicación no disponible';
  };
  const responsibleKey = (task: Task) => demo ? task.assignee : String(task.assigneeId);
  const showsCanceled = filter === 'canceled';
  const filtered = (showsCanceled ? canceledToday : dayTasks).filter(task => (!block || task.blockId === block) && (showsCanceled || filter === 'all' || task.status === filter) && (assignee === 'all' || responsibleKey(task) === assignee) && `${task.title} ${task.assignee} ${location(task)}`.toLocaleLowerCase('es').includes(search.toLocaleLowerCase('es')));
  const countByStatus = (status: 'all' | Task['status']) => status === 'all' ? dayTasks.length : dayTasks.filter(task => task.status === status).length;
  const completed = dayTasks.filter(task => task.status === 'completed').length;
  const responsibleOptions = [...new Map(scoped.map(task => [responsibleKey(task), task.assignee])).entries()];

  async function update(status: Task['status']) {
    if (!selected || busy) return;
    setBusy(true); setError('');
    try {
      await updateTask(selected, status, notes);
      notify(`Tarea ${statusLabels[status].toLocaleLowerCase('es')}. ${demo ? 'Cambio guardado localmente.' : 'Cambio guardado en tu finca.'}`);
    } catch (failure) { setError(failure instanceof Error ? failure.message : 'No se pudo actualizar.'); }
    finally { setBusy(false); }
  }
  const open = (task: Task) => { setSelectedId(task.id); setNotes(task.notes ?? ''); setError(''); };

  return <>
    <div className="page-heading"><div><h1>Mi trabajo de hoy<span className="greeting-dot">.</span></h1><p>Consulta tus asignaciones, revisa el avance y registra novedades de las labores.</p></div>{role !== 'WORKER' && <button className="button" onClick={() => setNewTask(true)} disabled={demo ? !data.blocks.length : !data.fields.length && !data.blocks.length}><Plus size={17} />Nueva tarea</button>}</div>
    <div className="mini-stat-grid workday-kpis">
      <Panel><span className="icon-tile blue"><ClipboardCheck size={22} /></span><div><small>Tareas del día</small><strong>{dayTasks.length}</strong></div></Panel>
      <Panel><span className="icon-tile status-completed"><CheckCircle2 size={22} /></span><div><small>Completadas</small><strong>{completed}</strong></div></Panel>
      <Panel><span className="icon-tile status-progress"><Play size={22} /></span><div><small>En curso</small><strong>{dayTasks.filter(task => task.status === 'progress').length}</strong></div></Panel>
      <Panel><span className="icon-tile status-pending"><Clock3 size={22} /></span><div><small>Pendientes</small><strong>{dayTasks.filter(task => task.status === 'pending').length}</strong></div></Panel>
      <Panel><span className="icon-tile status-blocked"><OctagonAlert size={22} /></span><div><small>Bloqueadas</small><strong>{dayTasks.filter(task => task.status === 'blocked').length}</strong></div></Panel>
    </div>
    <div className="record-overview-grid">
      <Panel title="Ubicación de tareas en la finca" className="record-overview-map" action={block ? <button className="text-button" onClick={() => setBlock(0)}>Todos los bloques</button> : null}>
        <FarmMap blocks={data.blocks} fields={data.fields} farm={data.farms[0]} demo={demo} selected={block} onSelect={id => setBlock(current => current === id ? 0 : id)}
          blockPresentation={new Map(data.blocks.map(item => {
            const count = dayTasks.filter(task => task.blockId === item.id).length;
            return [item.id, { color: count ? '#17934e' : '#8d9c95', detail: `${count} ${count === 1 ? 'tarea' : 'tareas'}` }];
          }))} />
      </Panel>
      <Panel title="Avance y agenda del día">
        <div className="workday-progress">
          <Donut value={`${dayTasks.length ? Math.round(completed / dayTasks.length * 100) : 0}%`} label="Completadas" segments={[completed, dayTasks.length - completed]} colors={['#168949', '#e5ece8']} />
          <div><strong>{completed} de {dayTasks.length} tareas completadas</strong><p className="muted">Consulta el detalle en la lista de tareas asignadas.</p></div>
        </div>
        <div className="workday-agenda">
          {[...dayTasks].sort((a, b) => a.time.localeCompare(b.time)).slice(0, 6).map(task => <div key={task.id}><time>{task.time.slice(0, 5)}</time><span>{task.title}</span></div>)}
        </div>
      </Panel>
    </div>
    <div className="toolbar"><div className="work-filters" role="group" aria-label="Filtrar por estado">{statusFilters.map(({ value, label }) => {
      const Icon = value === 'all' ? Layers : statusIcons[value];
      return <button type="button" className={`work-filter status-${value}`} aria-pressed={filter === value} onClick={() => setFilter(value)} key={value}><Icon size={16} aria-hidden="true" />{label}<span>{countByStatus(value)}</span></button>;
    })}{(showsCanceled || canceledToday.length > 0) && <button type="button" className="work-filter status-all" aria-pressed={showsCanceled} onClick={() => setFilter('canceled')}><Ban size={16} aria-hidden="true" />Canceladas<span>{canceledToday.length}</span></button>}</div><div className="toolbar-controls">{role !== 'WORKER' && <label className="filter-select"><UserRound size={15} /><select aria-label="Filtrar por responsable" value={assignee} onChange={event => setAssignee(event.target.value)}><option value="all">Todo el equipo</option>{responsibleOptions.map(([key, name]) => <option key={key} value={key}>{name}</option>)}</select></label>}<button className={`icon-button ${view === 'grid' ? 'selected' : ''}`} aria-label="Vista de tarjetas" onClick={() => setView('grid')}><LayoutGrid size={17} /></button><button className={`icon-button ${view === 'list' ? 'selected' : ''}`} aria-label="Vista de lista" onClick={() => setView('list')}><List size={18} /></button></div></div>
    <div className="date-context"><CalendarDays size={16} /><strong>{new Date(`${date}T12:00:00`).toLocaleDateString('es-CO', { weekday: 'long', day: 'numeric', month: 'long' })}</strong>{date !== farmDay() && <button className="text-button" onClick={() => setDate(farmDay())}>Volver a hoy</button>}<span>Incluye pendientes de días anteriores</span></div>
    {dayTasks.length > 0 && <div className="work-distribution" aria-hidden="true">{statusFilters.filter(({ value }) => value !== 'all' && countByStatus(value) > 0).map(({ value }) => <i key={value} className={`status-${value}`} style={{ flexGrow: countByStatus(value) }} />)}</div>}
    {filtered.length ? <div className={`task-grid ${view === 'list' ? 'task-list-view' : ''}`}>{filtered.map(task => {
      const Icon = activityIcons[task.activity];
      const isOverdue = task.date < date && task.status !== 'completed';
      return <button className={`task-card status-${task.status}`} key={task.id} onClick={() => open(task)}>
        <div className="work-card-status"><StatusPill status={task.status} canceled={task.canceled} /><span className={`work-time ${isOverdue ? 'late' : ''}`}><Clock3 size={14} aria-hidden="true" />{isOverdue ? 'Atrasada' : task.time.slice(0, 5)}</span></div>
        <StatusTrack status={task.status} />
        <div className="work-card-main"><span className="work-activity-icon"><Icon size={21} aria-hidden="true" /></span><div><span className="work-activity">{activityLabels[task.activity]}</span><h3>{task.title}</h3><div className="work-location"><MapPin size={14} aria-hidden="true" />{location(task)}</div></div></div>
        <p className="work-description">{task.instructions}</p>
        <div className="work-card-footer"><span className="work-person"><span className="avatar small-avatar" aria-hidden="true">{task.assignee.split(' ').map(part => part[0]).slice(0, 2).join('')}</span><span>{task.assignee}</span></span><PriorityLevel priority={task.priority} /><ArrowRight className="work-open" size={17} aria-hidden="true" /></div>
      </button>;
    })}</div> : <Panel><Empty title="Todo despejado por aquí" description="No hay tareas con estos filtros. Prueba otra fecha, estado o responsable." action={<button className="button secondary" onClick={() => { setFilter('all'); setAssignee('all'); setBlock(0); }}>Limpiar filtros</button>} /></Panel>}
    {newTask && <TaskForm key={farmId} onClose={() => setNewTask(false)} />}
    {selected && <Modal title="Detalle de la tarea" onClose={() => { if (!busy) setSelectedId(null); }}><div className="task-detail">
      <div className={`work-detail-status status-${selected.status}`}><div><StatusPill status={selected.status} canceled={selected.canceled} /><Badge>{activityLabels[selected.activity]}</Badge></div><StatusTrack status={selected.status} /></div><h2>{selected.title}</h2>
      <div className="detail-meta"><span><MapPin size={16} />{location(selected)}</span><span><UserRound size={16} />{selected.assignee}</span><span><CalendarDays size={16} />{selected.date} · {selected.time.slice(0, 5)}</span></div>
      <div className="instructions"><h4>Instrucciones de trabajo</h4><p>{selected.instructions}</p></div>
      {selected.inspectionId != null && <div className="task-detail-actions">
        <button type="button" className="button secondary" disabled={busy} onClick={() => openInspection(selected.inspectionId!)}>Abrir visita #{selected.inspectionId}</button>
        {selected.followupInspectionId != null && <button type="button" className="button secondary" disabled={busy} onClick={() => openInspection(selected.followupInspectionId!)}>Ver seguimiento #{selected.followupInspectionId}</button>}
      </div>}
      <TaskChanges key={selected.id} task={selected} location={location(selected)} disabled={busy} />
      <label className="form-label">Notas y novedades<textarea value={notes} onChange={event => setNotes(event.target.value)} maxLength={4000} disabled={busy || selected.canceled || selected.status === 'completed' || (selected.status === 'review' && role === 'WORKER')} rows={3} placeholder="Describe qué realizaste o por qué no pudiste continuar…" /></label>
      {error && <p className="form-error" role="alert">{error}</p>}
      {!selected.canceled && <div className="task-detail-actions">
        {selected.resowingCheckId && <a className="button" href={`#planting?cycle=${selected.resowingCycleId}&check=${selected.resowingCheckId}`}>Abrir resiembra del surco<ArrowRight size={16} /></a>}
        {selected.plantingClosed && <p>El ciclo de siembra está cerrado.</p>}
        {!selected.plantingClosed && selected.plantingHasExecution === false && selected.status === 'progress' &&
          <p>Registra una jornada en Siembra y ciclos para enviar la tarea a revisión.</p>}
        {['pending', 'blocked'].includes(selected.status) && selected.resowingStatus !== 'CANCELED' && plantingAllowsTransition(selected, 'progress') && <button className="button" disabled={busy} onClick={() => update('progress')}><Play size={16} />{selected.status === 'blocked' ? 'Retomar tarea' : 'Iniciar tarea'}</button>}
        {selected.status === 'progress' && !selected.resowingCheckId && plantingAllowsTransition(selected, 'review') && (selected.inspectionId == null
          ? <button className="button" disabled={busy} onClick={() => update('review')}><CheckCircle2 size={17} />Enviar a revisión</button>
          : <p>Registra el seguimiento desde la visita para pasar la tarea a revisión.</p>)}
        {['pending', 'progress'].includes(selected.status) && plantingAllowsTransition(selected, 'blocked') && <button className="button secondary" disabled={busy} onClick={() => update('blocked')}><AlertTriangle size={16} />Reportar bloqueo</button>}
        {selected.status === 'review' && role !== 'WORKER' && !selected.resowingCheckId && <>
          {plantingAllowsTransition(selected, 'completed') && <button className="button" disabled={busy} onClick={() => update('completed')}><CheckCircle2 size={17} />Aprobar trabajo</button>}
          {selected.inspectionId == null && plantingAllowsTransition(selected, 'progress') && <button className="button secondary" disabled={busy} onClick={() => update('progress')}>Devolver a ejecución</button>}
        </>}
        {selected.status === 'completed' && <p className="form-success"><CheckCircle2 size={17} />Trabajo completado y revisado.</p>}
      </div>}
      <small className="muted">{demo ? 'Este flujo es una demostración local. No genera eventos reales ni sincroniza evidencias.' : 'Los estados y las notas se guardan en la finca. Completar una tarea no crea un registro de actividad agrícola.'}</small>
    </div></Modal>}
  </>;
}
