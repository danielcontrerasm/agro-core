package com.yourco.agro.tasks;

import com.yourco.agro.auth.FarmAccess;
import com.yourco.agro.persistence.JpaSql;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class TaskService {
  private final JpaSql queries;
  private final FarmAccess access;
  private final FarmTaskRepository repository;

  public TaskService(JpaSql queries, FarmAccess access, FarmTaskRepository repository) {
    this.queries = queries;
    this.access = access;
    this.repository = repository;
  }

  @Transactional(readOnly = true)
  public List<TaskDtos.Assignee> listAssignees(long farmId) {
    access.requireAgronomic(farmId);
    return repository.listAssignees(farmId);
  }

  public List<TaskDtos.Task> list(Long farmId) {
    if (farmId != null) access.require(farmId, false);
    return repository.listVisibleTasks(access.userId(), farmId);
  }

  @Transactional
  public TaskDtos.Task create(TaskDtos.CreateRequest request) {
    access.requireAgronomic(request.farmId());
    if ((request.fieldId() == null) == (request.blockId() == null)) {
      throw failure(HttpStatus.BAD_REQUEST, "Selecciona un campo o un bloque, no ambos.");
    }
    Long targetFarm = request.fieldId() != null ? access.fieldFarm(request.fieldId()) : access.blockFarm(request.blockId());
    if (!request.farmId().equals(targetFarm)) throw failure(HttpStatus.BAD_REQUEST, "La ubicación no pertenece a esta finca.");
    var members = queries.values("SELECT user_id FROM farm_membership WHERE farm_id=? AND user_id=? FOR UPDATE",
      Long.class, request.farmId(), request.assigneeId());
    if (members.isEmpty()) throw failure(HttpStatus.BAD_REQUEST, "El responsable debe pertenecer a la finca.");
    long id = queries.insert("""
      INSERT INTO farm_task (farm_id, field_id, block_id, assignee_id, title, activity,
        scheduled_date, scheduled_time, priority, instructions, created_by_user_id)
      VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
      """, request.farmId(), request.fieldId(), request.blockId(), request.assigneeId(), request.title().trim(),
      request.activity().name(), request.date(), request.time(), request.priority().name(), request.instructions().trim(),
      access.userId());
    return repository.readCreatedTask(id);
  }

  @Transactional
  public TaskDtos.Task update(Long id, TaskDtos.UpdateRequest request) {
    var current = repository.requireTask(id);
    access.require(current.farmId(), false);
    String role = queries.value("SELECT role FROM farm_membership WHERE farm_id=? AND user_id=?",
      String.class, current.farmId(), access.userId());
    boolean manager = Set.of("ADMIN", "SUPERVISOR", "AGRONOMIST").contains(role);
    if (!manager && !current.assigneeId().equals(access.userId())) throw failure(HttpStatus.FORBIDDEN, "Solo puedes actualizar tus tareas.");
    if (request.version() != current.version()) throw failure(HttpStatus.CONFLICT, "La tarea cambió. Actualiza la página antes de continuar.");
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
    int changed = queries.execute("""
      UPDATE farm_task SET status=?, notes=?, version=version+1, updated_at=CURRENT_TIMESTAMP
      WHERE id=? AND version=?
      """, request.status().name(), notes, id, current.version());
    if (changed == 0) throw failure(HttpStatus.CONFLICT, "La tarea cambió. Actualiza la página antes de continuar.");
    return repository.requireTask(id);
  }

  private ResponseStatusException failure(HttpStatus status, String message) { return new ResponseStatusException(status, message); }
}
