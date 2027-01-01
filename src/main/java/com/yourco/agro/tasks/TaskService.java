package com.yourco.agro.tasks;

import com.yourco.agro.auth.FarmAccess;
import com.yourco.agro.auth.FarmMembershipRepository;
import com.yourco.agro.farm.FarmBusinessDate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Service
public class TaskService {
  private final FarmAccess access;
  private final FarmTaskRepository repository;
  private final FarmTaskChangeRepository changes;
  private final FarmMembershipRepository memberships;

  public TaskService(FarmAccess access, FarmTaskRepository repository, FarmTaskChangeRepository changes,
                     FarmMembershipRepository memberships) {
    this.access = access;
    this.repository = repository;
    this.changes = changes;
    this.memberships = memberships;
  }

  @Transactional(readOnly = true)
  public List<TaskDtos.Assignee> listAssignees(long farmId) {
    access.requireAgronomic(farmId);
    return repository.findAssignees(farmId);
  }

  public List<TaskDtos.Task> list(Long farmId) {
    if (farmId != null) access.require(farmId, false);
    var tasks = farmId == null
      ? repository.findVisibleTasks(access.userId())
      : repository.findVisibleFarmTasks(access.userId(), farmId);
    return tasks.stream().map(FarmTaskRepository.TaskView::toTask).toList();
  }

  @Transactional
  public TaskDtos.Task create(TaskDtos.CreateRequest request) {
    access.requireAgronomic(request.farmId());
    requireLocationAndAssignee(request.farmId(), request.fieldId(), request.blockId(), request.assigneeId());
    var task = new FarmTask();
    task.setFarmId(request.farmId());
    task.setFieldId(request.fieldId());
    task.setBlockId(request.blockId());
    task.setAssigneeId(request.assigneeId());
    task.setTitle(request.title().trim());
    task.setActivity(request.activity().name());
    task.setScheduledDate(request.date());
    task.setScheduledTime(request.time());
    task.setPriority(request.priority().name());
    task.setInstructions(request.instructions().trim());
    task.setCreatedByUserId(access.userId());
    var saved = repository.saveAndFlush(task);
    return FarmTaskRepository.toCreatedTask(saved, repository.findAssigneeName(saved.getAssigneeId()));
  }

  @Transactional
  public TaskDtos.Task update(Long id, TaskDtos.UpdateRequest request) {
    var current = requireTask(id);
    access.require(current.farmId(), false);
    boolean manager = isManager(current.farmId());
    if (!manager && !current.assigneeId().equals(access.userId())) throw failure(HttpStatus.FORBIDDEN, "Solo puedes actualizar tus tareas.");
    if (request.version() != current.version()) throw failure(HttpStatus.CONFLICT, "La tarea cambió. Actualiza la página antes de continuar.");
    if (Boolean.TRUE.equals(current.canceled())) throw failure(HttpStatus.CONFLICT, "La tarea está cancelada.");
    if (Boolean.TRUE.equals(current.fertilizationCanceled())) {
      throw failure(HttpStatus.CONFLICT, "El saldo de la ocurrencia de fertilización ya se canceló.");
    }
    if (Boolean.FALSE.equals(current.plantingHasExecution())
      && (request.status() == TaskDtos.Status.review || request.status() == TaskDtos.Status.completed)) {
      throw failure(HttpStatus.CONFLICT, "Registra una jornada de siembra antes de enviar a revisión o completar la tarea.");
    }
    if (Boolean.TRUE.equals(current.plantingClosed())
      && !(current.status() == TaskDtos.Status.review && request.status() == TaskDtos.Status.completed)) {
      throw failure(HttpStatus.CONFLICT, "El ciclo de siembra está cerrado o cancelado.");
    }
    if (current.resowingCheckId() != null && (!"SCHEDULED".equals(current.resowingStatus())
      || request.status() == TaskDtos.Status.review || request.status() == TaskDtos.Status.completed)) {
      throw failure(HttpStatus.CONFLICT, "Registra la ejecución o verifica el prendimiento desde la resiembra del surco.");
    }
    if (current.inspectionId() != null) {
      if (!Boolean.TRUE.equals(current.inspectionWorkActive())) {
        throw failure(HttpStatus.CONFLICT, "La visita de origen ya no está activa.");
      }
      if (current.followupInspectionId() == null
        && (request.status() == TaskDtos.Status.review || request.status() == TaskDtos.Status.completed)) {
        throw failure(HttpStatus.CONFLICT, "Registra una visita de seguimiento antes de revisar o completar la tarea.");
      }
      if (current.followupInspectionId() != null && request.status() != TaskDtos.Status.completed) {
        throw failure(HttpStatus.CONFLICT, "La tarea atendida requiere revisión del seguimiento.");
      }
    }
    if (current.status() == TaskDtos.Status.review && !manager) throw failure(HttpStatus.FORBIDDEN, "La revisión requiere un administrador o supervisor.");
    Map<TaskDtos.Status, Set<TaskDtos.Status>> allowed = Map.of(
      TaskDtos.Status.pending, Set.of(TaskDtos.Status.progress, TaskDtos.Status.blocked),
      TaskDtos.Status.progress, Set.of(TaskDtos.Status.review, TaskDtos.Status.blocked),
      TaskDtos.Status.blocked, Set.of(TaskDtos.Status.progress),
      TaskDtos.Status.review, Set.of(TaskDtos.Status.completed, TaskDtos.Status.progress),
      TaskDtos.Status.completed, Set.of());
    if (!allowed.get(current.status()).contains(request.status())) throw failure(HttpStatus.BAD_REQUEST, "Cambio de estado no permitido.");
    if (request.status() == TaskDtos.Status.blocked && (request.notes() == null || request.notes().isBlank())) {
      throw failure(HttpStatus.BAD_REQUEST, "Describe el motivo del bloqueo.");
    }
    String notes = request.notes() == null || request.notes().isBlank() ? current.notes() : request.notes().trim();
    int changed = repository.updateStatus(id, current.version(), request.status().name(), notes);
    if (changed == 0) throw failure(HttpStatus.CONFLICT, "La tarea cambió. Actualiza la página antes de continuar.");
    return requireTask(id);
  }

  @Transactional(readOnly = true)
  public TaskDtos.ChangeHistory listChanges(Long id) {
    var task = requireTask(id);
    access.require(task.farmId(), false);
    if (!isManager(task.farmId()) && !task.assigneeId().equals(access.userId())) {
      throw failure(HttpStatus.FORBIDDEN, "Solo puedes consultar tus tareas.");
    }
    return new TaskDtos.ChangeHistory(repository.belongsToPlan(id), changes.findChanges(id));
  }

  @Transactional
  public TaskDtos.Task replan(Long id, TaskDtos.ReplanRequest request) {
    var current = requireChangeableTask(id, request.version(), request.reason());
    boolean isRescheduled = !current.date().equals(request.date()) || !current.time().equals(request.time());
    if (!isRescheduled && current.assigneeId().equals(request.assigneeId())
      && Objects.equals(current.fieldId(), request.fieldId()) && Objects.equals(current.blockId(), request.blockId())) {
      throw failure(HttpStatus.BAD_REQUEST, "Cambia la fecha, la hora, el responsable o la ubicación.");
    }
    // An overdue task may change hands or place without moving its date.
    if (isRescheduled && (request.date().isBefore(FarmBusinessDate.today()) || request.date().getYear() > 9999)) {
      throw failure(HttpStatus.BAD_REQUEST, "La nueva fecha debe ser hoy o posterior.");
    }
    requireLocationAndAssignee(current.farmId(), request.fieldId(), request.blockId(), request.assigneeId());
    if (repository.replan(id, request.version(), request.date(), request.time(), request.assigneeId(),
      request.fieldId(), request.blockId()) == 0) {
      throw staleTask();
    }
    return recordChange("REPLAN", current, request.reason());
  }

  @Transactional
  public TaskDtos.Task cancel(Long id, TaskDtos.CancelRequest request) {
    var current = requireChangeableTask(id, request.version(), request.reason());
    if (repository.cancel(id, request.version()) == 0) throw staleTask();
    return recordChange("CANCEL", current, request.reason());
  }

  private TaskDtos.Task requireChangeableTask(Long id, long version, String reason) {
    var task = requireTask(id);
    access.requireAgronomic(task.farmId());
    // @NotBlank accepts Unicode spaces, which strip() would leave empty.
    if (reason.isBlank()) throw failure(HttpStatus.BAD_REQUEST, "Escribe el motivo del cambio.");
    if (version != task.version()) throw staleTask();
    if (Boolean.TRUE.equals(task.canceled())) throw failure(HttpStatus.CONFLICT, "La tarea está cancelada.");
    if (task.status() == TaskDtos.Status.review || task.status() == TaskDtos.Status.completed) {
      throw failure(HttpStatus.CONFLICT, "La tarea ya se ejecutó. Solo se puede cambiar si está pendiente, en curso o bloqueada.");
    }
    if (repository.belongsToPlan(id)) {
      throw failure(HttpStatus.CONFLICT, "La tarea pertenece a un plan o una visita. Haz el cambio desde ese módulo.");
    }
    return task;
  }

  private TaskDtos.Task recordChange(String action, TaskDtos.Task previous, String reason) {
    var saved = requireTask(Long.parseLong(previous.id()));
    var change = new FarmTaskChange();
    change.setTaskId(Long.valueOf(saved.id()));
    change.setAction(action);
    change.setPreviousStatus(previous.status().name());
    change.setPreviousDate(previous.date());
    change.setScheduledDate(saved.date());
    change.setPreviousTime(previous.time());
    change.setScheduledTime(saved.time());
    change.setPreviousAssigneeId(previous.assigneeId());
    change.setAssigneeId(saved.assigneeId());
    change.setPreviousLocation(findLocationLabel(previous));
    change.setLocation(findLocationLabel(saved));
    change.setReason(reason.strip());
    change.setChangedByUserId(access.userId());
    changes.save(change);
    return saved;
  }

  private String findLocationLabel(TaskDtos.Task task) {
    return task.fieldId() != null ? repository.findFieldLabel(task.fieldId()) : repository.findBlockLabel(task.blockId());
  }

  private void requireLocationAndAssignee(Long farmId, Long fieldId, Long blockId, Long assigneeId) {
    if ((fieldId == null) == (blockId == null)) {
      throw failure(HttpStatus.BAD_REQUEST, "Selecciona un campo o un bloque, no ambos.");
    }
    Long targetFarm = fieldId != null ? access.fieldFarm(fieldId) : access.blockFarm(blockId);
    if (!farmId.equals(targetFarm)) throw failure(HttpStatus.BAD_REQUEST, "La ubicación no pertenece a esta finca.");
    if (memberships.lockMember(farmId, assigneeId).isEmpty()) {
      throw failure(HttpStatus.BAD_REQUEST, "El responsable debe pertenecer a la finca.");
    }
  }

  private boolean isManager(Long farmId) {
    return memberships.findRole(farmId, access.userId())
      .filter(Set.of("ADMIN", "SUPERVISOR", "AGRONOMIST")::contains).isPresent();
  }

  private ResponseStatusException staleTask() {
    return failure(HttpStatus.CONFLICT, "La tarea cambió. Actualiza la página antes de continuar.");
  }

  private TaskDtos.Task requireTask(long taskId) {
    return repository.findTaskView(taskId).map(FarmTaskRepository.TaskView::toTask)
      .orElseThrow(() -> failure(HttpStatus.NOT_FOUND, "Tarea no encontrada."));
  }

  private ResponseStatusException failure(HttpStatus status, String message) { return new ResponseStatusException(status, message); }
}
