package com.yourco.agro.fertilization;

import com.yourco.agro.auth.FarmAccess;
import com.yourco.agro.farm.FarmBusinessDate;
import com.yourco.agro.fertilization.FertilizationDtos.CancelOccurrenceBalance;
import com.yourco.agro.fertilization.FertilizationDtos.Occurrence;
import com.yourco.agro.fertilization.FertilizationDtos.OccurrenceAction;
import com.yourco.agro.fertilization.FertilizationDtos.OccurrenceChange;
import com.yourco.agro.fertilization.FertilizationDtos.RescheduleOccurrence;
import com.yourco.agro.fertilization.FertilizationOccurrenceRepository.AuditEntry;
import com.yourco.agro.fertilization.FertilizationOccurrenceRepository.ScheduledOccurrence;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class FertilizationOccurrenceService {
  private static final Set<String> OPEN_STATUSES = Set.of("pending", "progress", "blocked");
  private static final Set<String> RESCHEDULABLE_STATUSES = Set.of("pending", "blocked");

  private final FertilizationOccurrenceRepository repository;
  private final FarmAccess access;

  public FertilizationOccurrenceService(FertilizationOccurrenceRepository repository, FarmAccess access) {
    this.repository = repository;
    this.access = access;
  }

  @Transactional
  public Occurrence reschedule(long planId, long taskId, RescheduleOccurrence request) {
    var occurrence = requireOccurrenceForChange(planId, taskId);
    var action = OccurrenceAction.RESCHEDULE;
    String reason = request.reason().strip();
    if (isReplay(occurrence, request.operationId(), action, request.version(), request.scheduledOn(), reason)) {
      return getResult(planId, taskId);
    }
    requireCurrentVersion(occurrence, request.version());
    LocalDate today = FarmBusinessDate.today();
    LocalDate scheduledOn = request.scheduledOn();
    if (!canReschedule(occurrence, today)) {
      throw conflict("Solo se puede reprogramar una ocurrencia vigente y sin aplicaciones.");
    }
    if (!scheduledOn.isAfter(today) || scheduledOn.equals(occurrence.scheduledDate()) || scheduledOn.getYear() > 9999) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Selecciona una fecha futura distinta a la actual.");
    }
    if (repository.hasScheduledOccurrence(planId, taskId, scheduledOn)) {
      throw conflict("Ya hay una ocurrencia del plan programada en esa fecha.");
    }

    repository.reschedule(taskId, scheduledOn);
    repository.recordChange(occurrence, request.operationId(), action, reason, access.userId(), scheduledOn,
      occurrence.pendingQuantity(), occurrence.canceledQuantity());
    return getResult(planId, taskId);
  }

  @Transactional
  public Occurrence cancelBalance(long planId, long taskId, CancelOccurrenceBalance request) {
    var occurrence = requireOccurrenceForChange(planId, taskId);
    var action = OccurrenceAction.CANCEL_BALANCE;
    String reason = request.reason().strip();
    if (isReplay(occurrence, request.operationId(), action, request.version(), null, reason)) {
      return getResult(planId, taskId);
    }
    requireCurrentVersion(occurrence, request.version());
    if (!canCancelBalance(occurrence)) {
      throw conflict("La ocurrencia no tiene saldo por cancelar o su tarea está en revisión o completada.");
    }

    BigDecimal canceledQuantity = occurrence.pendingQuantity();
    repository.cancelBalance(occurrence, canceledQuantity);
    repository.recordChange(occurrence, request.operationId(), action, reason, access.userId(), occurrence.scheduledDate(),
      BigDecimal.ZERO, canceledQuantity);
    return getResult(planId, taskId);
  }

  /** The occurrences of each plan. Only those of the given recurring approved plans can be rescheduled. */
  Map<Long, List<Occurrence>> listOccurrences(Collection<Long> planIds, Set<Long> approvedRecurringIds) {
    var historyByOccurrence = repository.listPlanHistory(planIds).stream().collect(Collectors.groupingBy(
      AuditEntry::occurrenceId, Collectors.mapping(AuditEntry::change, Collectors.toList())));
    LocalDate today = FarmBusinessDate.today();
    return repository.listOccurrences(planIds).stream().collect(Collectors.groupingBy(ScheduledOccurrence::planId,
      Collectors.mapping(occurrence -> presentOccurrence(occurrence, approvedRecurringIds.contains(occurrence.planId()), today,
        historyByOccurrence.getOrDefault(occurrence.id(), List.of())), Collectors.toList())));
  }

  boolean isBalanceCanceled(long planId, long taskId) {
    return repository.isBalanceCanceled(planId, taskId);
  }

  BigDecimal findCanceledQuantity(long planId, Long taskId) {
    return taskId == null ? BigDecimal.ZERO : repository.findOccurrence(planId, taskId)
      .map(ScheduledOccurrence::canceledQuantity).orElse(BigDecimal.ZERO);
  }

  private ScheduledOccurrence requireOccurrenceForChange(long planId, long taskId) {
    long blockId = repository.findPlanBlockId(planId).orElseThrow(FertilizationOccurrenceService::notFound);
    access.require(access.blockFarm(blockId), true);
    var plan = repository.lockPlan(planId).orElseThrow(FertilizationOccurrenceService::notFound);
    if (!"APPROVED".equals(plan.status()) || "NONE".equals(plan.recurrence())) {
      throw conflict("Solo se pueden cambiar ocurrencias de un plan recurrente aprobado.");
    }
    if (!repository.lockTask(planId, taskId)) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "La tarea no pertenece al plan.");
    }
    return repository.getOccurrence(planId, taskId);
  }

  private boolean isReplay(ScheduledOccurrence occurrence, UUID operationId, OccurrenceAction action, long version,
    LocalDate scheduledOn, String reason) {
    var previous = repository.findChange(occurrence.id(), operationId);
    if (previous.isEmpty()) {
      return false;
    }
    var audit = previous.get();
    var change = audit.change();
    if (change.changedBy() != access.userId() || change.action() != action || audit.previousVersion() != version
      || !change.reason().equals(reason) || (scheduledOn != null && !scheduledOn.equals(change.occurrenceOn()))) {
      throw conflict("Este identificador ya corresponde a otro cambio de la ocurrencia.");
    }
    return true;
  }

  private Occurrence getResult(long planId, long taskId) {
    var occurrence = repository.getOccurrence(planId, taskId);
    return presentOccurrence(occurrence, true, FarmBusinessDate.today(), repository.listHistory(occurrence.id()));
  }

  private static Occurrence presentOccurrence(ScheduledOccurrence occurrence, boolean approvedRecurring,
    LocalDate today, List<OccurrenceChange> history) {
    return new Occurrence(occurrence.taskId(), occurrence.scheduledDate(), occurrence.originalDate(), occurrence.version(),
      occurrence.taskStatus(), occurrence.plannedQuantity(), occurrence.appliedQuantity(), occurrence.canceledQuantity(),
      occurrence.pendingQuantity(), approvedRecurring && canReschedule(occurrence, today),
      approvedRecurring && canCancelBalance(occurrence), history);
  }

  private static boolean canReschedule(ScheduledOccurrence occurrence, LocalDate today) {
    return RESCHEDULABLE_STATUSES.contains(occurrence.taskStatus()) && occurrence.appliedQuantity().signum() == 0
      && occurrence.pendingQuantity().signum() > 0 && !occurrence.scheduledDate().isBefore(today);
  }

  private static boolean canCancelBalance(ScheduledOccurrence occurrence) {
    return OPEN_STATUSES.contains(occurrence.taskStatus()) && occurrence.pendingQuantity().signum() > 0;
  }

  private static void requireCurrentVersion(ScheduledOccurrence occurrence, long version) {
    if (occurrence.version() != version) {
      throw conflict("La tarea cambió. Actualiza la página antes de continuar.");
    }
  }

  private static ResponseStatusException conflict(String message) {
    return new ResponseStatusException(HttpStatus.CONFLICT, message);
  }

  private static ResponseStatusException notFound() {
    return new ResponseStatusException(HttpStatus.NOT_FOUND, "Plan de fertilización no encontrado.");
  }
}
