package com.yourco.agro.inspections;

import com.yourco.agro.auth.FarmAccess;
import com.yourco.agro.auth.FarmMembershipRepository;
import com.yourco.agro.farm.FarmBusinessDate;
import com.yourco.agro.tasks.TaskDtos;
import com.yourco.agro.tasks.TaskService;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static com.yourco.agro.inspections.InspectionVisitWorkDtos.*;

@Service
public class InspectionVisitWorkService {
  private final InspectionService inspections;
  private final InspectionFocusRepository focuses;
  private final InspectionVisitWorkRepository work;
  private final TaskService tasks;
  private final FarmAccess access;
  private final FarmMembershipRepository memberships;

  InspectionVisitWorkService(InspectionService inspections, InspectionFocusRepository focuses, InspectionVisitWorkRepository work,
    TaskService tasks, FarmAccess access, FarmMembershipRepository memberships) {
    this.inspections = inspections;
    this.focuses = focuses;
    this.work = work;
    this.tasks = tasks;
    this.access = access;
    this.memberships = memberships;
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public VisitWork getWork(long inspectionId) {
    var inspection = inspections.get(inspectionId);
    return snapshot(inspection, focuses.findFocusId(inspectionId));
  }

  @Transactional(readOnly = true)
  public Event getEvent(long inspectionId, long version) {
    inspections.get(inspectionId);
    return work.findHistory(inspectionId).stream().filter(event -> event.version() == version).findFirst()
      .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Actuación de visita no encontrada"));
  }

  @Transactional(readOnly = true)
  public List<Assignee> findAssignees(long inspectionId) {
    var visit = inspections.get(inspectionId);
    return tasks.listAssignees(visit.farmId()).stream()
      .map(member -> new Assignee(member.userId(), member.name())).toList();
  }

  @Transactional
  public VisitWork recordEvent(long inspectionId, RecordEvent input) {
    var visit = inspections.get(inspectionId);
    access.requireAgronomic(visit.farmId());
    // A catalog change must see a visit's first uncommitted task or reminder after it acquires the problem row.
    work.lockProblem(visit.problemCode());
    var inspection = inspections.lockedInspection(inspectionId);
    long focusId = focuses.findFocusId(inspectionId);
    if (focusId != inspectionId) {
      focuses.lockFocus(focusId);
    }
    var current = snapshot(inspection, focusId);
    String reason = input.reason() == null || input.reason().isBlank() ? null : input.reason().strip();
    var request = new RecordEvent(input.requestId(), input.version(), input.action(), input.assigneeId(),
      input.scheduledDate(), input.scheduledTime(), reason);
    var previous = work.findRequestVersion(inspectionId, request.requestId());
    long actorId = access.userId();
    if (previous.isPresent()) {
      var event = current.events().stream().filter(item -> item.version() == previous.get()).findFirst().orElseThrow();
      if (event.version() - 1 == request.version() && event.recordedByUserId() == actorId && event.action() == request.action()
        && event.assigneeId() == request.assigneeId() && Objects.equals(event.scheduledDate(), request.scheduledDate())
        && Objects.equals(event.scheduledTime(), request.scheduledTime()) && Objects.equals(event.reason(), request.reason())) {
        return current;
      }
      throw conflict("El identificador de solicitud corresponde a otra operación");
    }
    if (request.version() != current.version()) {
      throw conflict("La gestión de la visita cambió; actualiza el historial");
    }
    if (!current.pending() || (request.action() != Action.RESCHEDULE && !current.overdue())) {
      throw conflict("La visita debe estar pendiente y vencida para asignar o recordar su atención");
    }
    if (memberships.lockMember(inspection.farmId(), request.assigneeId()).isEmpty()) {
      throw invalid("Selecciona un responsable que pertenezca a la finca");
    }
    if (request.action() == Action.REMIND) {
      if (reason == null || request.scheduledDate() != null || request.scheduledTime() != null) {
        throw invalid("El recordatorio requiere un mensaje y no admite una fecha u hora de programación");
      }
      if (current.events().stream().anyMatch(event -> event.active() && event.assigneeId() == request.assigneeId())) {
        throw conflict("Ya existe un recordatorio pendiente de lectura para este destinatario y visita");
      }
    } else {
      schedule(inspection, request, current);
      work.setEffectiveDate(inspectionId, request.scheduledDate());
      work.archiveReminders(inspectionId);
    }
    work.appendEvent(inspectionId, current.focusId(), inspection.farmId(), current.effectiveDueDate(), request, actorId);
    return snapshot(inspection, focusId);
  }

  private void schedule(InspectionDtos.Inspection inspection, RecordEvent request, VisitWork current) {
    if (request.scheduledDate() == null || request.scheduledDate().isBefore(FarmBusinessDate.today())
      || request.scheduledDate().getYear() > 9999 || request.scheduledTime() == null
      || request.scheduledTime().getSecond() != 0 || request.scheduledTime().getNano() != 0) {
      throw invalid("Indica la fecha de hoy o posterior y una hora con precisión de minutos");
    }
    if (request.action() == Action.ASSIGN) {
      if (current.taskId() != null) {
        throw conflict("La visita ya tiene una tarea asignada");
      }
      var task = tasks.create(new TaskDtos.CreateRequest(inspection.farmId(), null, inspection.blockId(), request.assigneeId(),
        "Visita sanitaria #" + inspection.id(), TaskDtos.Activity.scouting, request.scheduledDate(), request.scheduledTime(),
        TaskDtos.Priority.Alta, "Registrar el seguimiento del foco en la inspección #" + inspection.id() + "."));
      work.linkTask(Long.parseLong(task.id()), inspection.id());
      return;
    }
    if (current.taskId() == null || current.taskStatus() == TaskDtos.Status.completed || current.taskStatus() == TaskDtos.Status.review) {
      throw conflict("La visita requiere una tarea pendiente de ejecución para reprogramarla");
    }
    if (request.reason() == null) {
      throw invalid("Indica el motivo de la reasignación o reprogramación");
    }
    if (Objects.equals(current.assigneeId(), request.assigneeId()) && Objects.equals(current.scheduledDate(), request.scheduledDate())
      && Objects.equals(current.scheduledTime(), request.scheduledTime())) {
      throw invalid("Modifica el responsable, la fecha o la hora de la tarea");
    }
    if (!work.rescheduleTask(current.taskId(), request)) {
      throw conflict("La tarea cambió de estado; actualiza la visita");
    }
  }

  @Transactional(readOnly = true)
  public List<Reminder> listInbox(long farmId) {
    access.require(farmId, false);
    return work.findInbox(farmId, access.userId());
  }

  @Transactional
  public Reminder markRead(long farmId, long reminderId) {
    access.require(farmId, false);
    return work.markRead(farmId, access.userId(), reminderId)
      .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Recordatorio no encontrado en tu buzón"));
  }

  private VisitWork snapshot(InspectionDtos.Inspection inspection, long focusId) {
    long id = inspection.id();
    var state = work.findVisitState(id);
    var task = work.findTask(id).orElse(null);
    var events = work.findHistory(id);
    LocalDate effectiveDate = task == null ? inspection.nextVisit() : task.date();
    return new VisitWork(id, focusId, inspection.nextVisit(), effectiveDate, state.isPending(),
      state.isPending() && effectiveDate.isBefore(FarmBusinessDate.today()), events.isEmpty() ? 0 : events.get(events.size() - 1).version(),
      task == null ? null : task.id(), task == null ? null : task.assigneeId(), task == null ? null : task.assigneeName(),
      task == null ? null : task.date(), task == null ? null : task.time(), task == null ? null : task.status(), state.followupId(), events);
  }

  @EventListener
  void syncFollowup(InspectionService.Recorded event) {
    if (event.inspection().parentInspectionId() != null) {
      syncVisits(work.findTrackedAncestors(event.inspection().parentInspectionId()));
    }
  }

  @EventListener
  void syncVisit(InspectionService.VisitChanged event) {
    syncVisits(work.findTrackedAncestors(event.inspectionId()));
  }

  @EventListener
  void syncProblem(InspectionService.ProblemChanged event) {
    syncVisits(work.findTrackedForProblem(event.code()));
  }

  private void syncVisits(List<Long> inspectionIds) {
    for (long inspectionId : inspectionIds) {
      var state = work.findVisitState(inspectionId);
      work.syncTask(inspectionId, state);
      if (!state.isPending()) {
        work.archiveReminders(inspectionId);
      }
    }
  }

  private static ResponseStatusException invalid(String message) {
    return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
  }

  private static ResponseStatusException conflict(String message) {
    return new ResponseStatusException(HttpStatus.CONFLICT, message);
  }
}
