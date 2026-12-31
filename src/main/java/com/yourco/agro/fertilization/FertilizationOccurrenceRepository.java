package com.yourco.agro.fertilization;

import com.yourco.agro.fertilization.FertilizationDtos.OccurrenceAction;
import com.yourco.agro.fertilization.FertilizationDtos.OccurrenceChange;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface FertilizationOccurrenceRepository extends Repository<FertilizationPlanTask, Long> {
  record Plan(String status, String recurrence) {}

  record ScheduledOccurrence(long planId, long id, long taskId, LocalDate originalDate, LocalDate scheduledDate,
    long version, String taskStatus, BigDecimal plannedQuantity, BigDecimal appliedQuantity,
    BigDecimal canceledQuantity) {
    BigDecimal pendingQuantity() {
      return plannedQuantity.subtract(appliedQuantity).subtract(canceledQuantity).max(BigDecimal.ZERO);
    }
  }

  record AuditEntry(long occurrenceId, long previousVersion, OccurrenceChange change) {}

  String OCCURRENCE_SELECT = """
    select new com.yourco.agro.fertilization.FertilizationOccurrenceRepository$ScheduledOccurrence(
      occurrence.planId, occurrence.id, occurrence.taskId, occurrence.occurrenceOn, task.scheduledDate, task.version, task.status,
      plan.totalQuantity,
      coalesce((select sum(application.quantity) from FertilizationApplication application
        where application.planId = plan.id and (application.taskId = task.id
          or (plan.recurrence = 'NONE' and application.taskId is null))), 0),
      occurrence.canceledQuantity)
    from FertilizationPlanTask occurrence
    join FarmTask task on task.id = occurrence.taskId
    join FertilizationPlan plan on plan.id = occurrence.planId
    """;

  @Query("select p.blockId from FertilizationPlan p where p.id = :planId")
  Optional<Long> findPlanBlockId(@Param("planId") long planId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("""
    select new com.yourco.agro.fertilization.FertilizationOccurrenceRepository$Plan(p.status, p.recurrence)
    from FertilizationPlan p where p.id = :planId
    """)
  Optional<Plan> lockPlan(@Param("planId") long planId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("""
    select t.id from FarmTask t where t.id = :taskId
    and exists (select 1 from FertilizationPlanTask o where o.planId = :planId and o.taskId = t.id)
    """)
  List<Long> findLockedTaskIds(@Param("planId") long planId, @Param("taskId") long taskId);

  default boolean lockTask(long planId, long taskId) {
    return !findLockedTaskIds(planId, taskId).isEmpty();
  }

  @Query(OCCURRENCE_SELECT + " where occurrence.planId = :planId and occurrence.taskId = :taskId")
  Optional<ScheduledOccurrence> findOccurrence(@Param("planId") long planId, @Param("taskId") long taskId);

  default ScheduledOccurrence getOccurrence(long planId, long taskId) {
    return findOccurrence(planId, taskId).orElseThrow();
  }

  @Query(OCCURRENCE_SELECT + " where occurrence.planId in :planIds order by task.scheduledDate, task.id")
  List<ScheduledOccurrence> listOccurrences(@Param("planIds") Collection<Long> planIds);

  @Query("""
    select count(occurrence) > 0 from FertilizationPlanTask occurrence
    join FarmTask task on task.id = occurrence.taskId
    where occurrence.planId = :planId and task.id <> :taskId and task.scheduledDate = :scheduledOn
    """)
  boolean hasScheduledOccurrence(@Param("planId") long planId, @Param("taskId") long taskId,
    @Param("scheduledOn") LocalDate scheduledOn);

  @Query("""
    select count(o) > 0 from FertilizationPlanTask o
    where o.planId = :planId and o.taskId = :taskId and o.canceledQuantity > 0
    """)
  boolean isBalanceCanceled(@Param("planId") long planId, @Param("taskId") long taskId);

  // The link's occurrence_on is the original recurrence key used when generating tasks again.
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update FarmTask t set t.scheduledDate = :scheduledOn, t.version = t.version + 1, t.updatedAt = instant
    where t.id = :taskId
    """)
  int reschedule(@Param("taskId") long taskId, @Param("scheduledOn") LocalDate scheduledOn);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("update FertilizationPlanTask o set o.canceledQuantity = :canceledQuantity where o.id = :occurrenceId")
  int updateCanceledQuantity(@Param("occurrenceId") long occurrenceId,
    @Param("canceledQuantity") BigDecimal canceledQuantity);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update FarmTask t set t.status = :status, t.fertilizationCanceled = :fertilizationCanceled,
      t.version = t.version + 1, t.updatedAt = instant
    where t.id = :taskId
    """)
  int updateCanceledTask(@Param("taskId") long taskId, @Param("status") String status,
    @Param("fertilizationCanceled") boolean fertilizationCanceled);

  default void cancelBalance(ScheduledOccurrence occurrence, BigDecimal canceledQuantity) {
    // A correction can leave a balance after an earlier cancellation, so the quantities add up.
    updateCanceledQuantity(occurrence.id(), occurrence.canceledQuantity().add(canceledQuantity));
    boolean withoutApplications = occurrence.appliedQuantity().signum() == 0;
    updateCanceledTask(occurrence.taskId(), withoutApplications ? "blocked" : occurrence.taskStatus(),
      withoutApplications);
  }

  @Modifying(flushAutomatically = true)
  @Query("""
    insert into FertilizationOccurrenceChange (occurrenceId, operationId, action, previousVersion,
      previousOccurrenceOn, occurrenceOn, appliedQuantity, previousPendingQuantity, pendingQuantity,
      canceledQuantity, reason, changedBy)
    values (:occurrenceId, :operationId, :action, :previousVersion, :previousOccurrenceOn, :occurrenceOn,
      :appliedQuantity, :previousPendingQuantity, :pendingQuantity, :canceledQuantity, :reason, :changedBy)
    """)
  int insertChange(@Param("occurrenceId") long occurrenceId, @Param("operationId") UUID operationId,
    @Param("action") String action, @Param("previousVersion") long previousVersion,
    @Param("previousOccurrenceOn") LocalDate previousOccurrenceOn, @Param("occurrenceOn") LocalDate occurrenceOn,
    @Param("appliedQuantity") BigDecimal appliedQuantity,
    @Param("previousPendingQuantity") BigDecimal previousPendingQuantity,
    @Param("pendingQuantity") BigDecimal pendingQuantity, @Param("canceledQuantity") BigDecimal canceledQuantity,
    @Param("reason") String reason, @Param("changedBy") long changedBy);

  default void recordChange(ScheduledOccurrence occurrence, UUID operationId, OccurrenceAction action, String reason,
    long actorId, LocalDate scheduledOn, BigDecimal pendingQuantity, BigDecimal canceledQuantity) {
    insertChange(occurrence.id(), operationId, action.name(), occurrence.version(), occurrence.scheduledDate(),
      scheduledOn, occurrence.appliedQuantity(), occurrence.pendingQuantity(), pendingQuantity, canceledQuantity,
      reason, actorId);
  }

  @Query("""
    select audit from FertilizationOccurrenceChange audit
    where audit.occurrenceId = :occurrenceId and audit.operationId = :operationId
    """)
  Optional<FertilizationOccurrenceChange> findChangeEntry(@Param("occurrenceId") long occurrenceId,
    @Param("operationId") UUID operationId);

  default Optional<AuditEntry> findChange(long occurrenceId, UUID operationId) {
    return findChangeEntry(occurrenceId, operationId).map(FertilizationOccurrenceRepository::toAuditEntry);
  }

  @Query("""
    select audit from FertilizationOccurrenceChange audit
    join FertilizationPlanTask occurrence on occurrence.id = audit.occurrenceId
    where occurrence.planId in :planIds order by audit.id desc
    """)
  List<FertilizationOccurrenceChange> findPlanChanges(@Param("planIds") Collection<Long> planIds);

  default List<AuditEntry> listPlanHistory(Collection<Long> planIds) {
    return findPlanChanges(planIds).stream().map(FertilizationOccurrenceRepository::toAuditEntry).toList();
  }

  @Query("""
    select audit from FertilizationOccurrenceChange audit
    where audit.occurrenceId = :occurrenceId order by audit.id desc
    """)
  List<FertilizationOccurrenceChange> findOccurrenceChanges(@Param("occurrenceId") long occurrenceId);

  default List<OccurrenceChange> listHistory(long occurrenceId) {
    return findOccurrenceChanges(occurrenceId).stream().map(audit -> toAuditEntry(audit).change()).toList();
  }

  private static AuditEntry toAuditEntry(FertilizationOccurrenceChange audit) {
    var change = new OccurrenceChange(audit.getOperationId(), OccurrenceAction.valueOf(audit.getAction()),
      audit.getReason(), audit.getChangedBy(), audit.getChangedAt(), audit.getPreviousOccurrenceOn(),
      audit.getOccurrenceOn(), audit.getAppliedQuantity(), audit.getPreviousPendingQuantity(),
      audit.getPendingQuantity(), audit.getCanceledQuantity());
    return new AuditEntry(audit.getOccurrenceId(), audit.getPreviousVersion(), change);
  }
}
