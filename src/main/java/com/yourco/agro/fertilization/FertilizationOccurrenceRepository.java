package com.yourco.agro.fertilization;

import com.yourco.agro.fertilization.FertilizationDtos.OccurrenceAction;
import com.yourco.agro.fertilization.FertilizationDtos.OccurrenceChange;
import com.yourco.agro.persistence.JpaSql;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class FertilizationOccurrenceRepository {
  record Plan(String status, String recurrence) {}

  record ScheduledOccurrence(long id, long taskId, LocalDate originalDate, LocalDate scheduledDate,
    long version, String taskStatus, BigDecimal plannedQuantity, BigDecimal appliedQuantity,
    BigDecimal canceledQuantity) {
    BigDecimal pendingQuantity() {
      return plannedQuantity.subtract(appliedQuantity).subtract(canceledQuantity).max(BigDecimal.ZERO);
    }
  }

  record AuditEntry(long occurrenceId, long previousVersion, OccurrenceChange change) {}

  private static final String OCCURRENCE_SELECT = """
    SELECT occurrence.id, occurrence.task_id, occurrence.occurrence_on, task.scheduled_date,
      task.version, task.status, plan.total_quantity, occurrence.canceled_quantity,
      COALESCE((SELECT SUM(application.quantity) FROM fertilization_application application
        WHERE application.plan_id = plan.id AND (application.task_id = task.id
          OR (plan.recurrence = 'NONE' AND application.task_id IS NULL))), 0) AS applied_quantity
    FROM fertilization_plan_task occurrence
    JOIN farm_task task ON task.id = occurrence.task_id
    JOIN fertilization_plan plan ON plan.id = occurrence.plan_id
    """;

  private final JpaSql queries;

  public FertilizationOccurrenceRepository(JpaSql queries) {
    this.queries = queries;
  }

  Optional<Long> findPlanBlockId(long planId) {
    return Optional.ofNullable(queries.value("SELECT block_id FROM fertilization_plan WHERE id = ?", Long.class, planId));
  }

  Optional<Plan> lockPlan(long planId) {
    return queries.select("SELECT status, recurrence FROM fertilization_plan WHERE id = ? FOR UPDATE",
      row -> new Plan(row.text("status"), row.text("recurrence")), planId).stream().findFirst();
  }

  boolean lockTask(long planId, long taskId) {
    return !queries.values("""
      SELECT id FROM farm_task WHERE id = ?
      AND EXISTS (SELECT 1 FROM fertilization_plan_task WHERE plan_id = ? AND task_id = farm_task.id)
      FOR UPDATE
      """, Long.class, taskId, planId).isEmpty();
  }

  ScheduledOccurrence getOccurrence(long planId, long taskId) {
    return queries.selectOne(OCCURRENCE_SELECT + " WHERE occurrence.plan_id = ? AND occurrence.task_id = ?",
      FertilizationOccurrenceRepository::readOccurrence, planId, taskId);
  }

  List<ScheduledOccurrence> listOccurrences(long planId) {
    return queries.select(OCCURRENCE_SELECT + " WHERE occurrence.plan_id = ? ORDER BY task.scheduled_date, task.id",
      FertilizationOccurrenceRepository::readOccurrence, planId);
  }

  boolean hasScheduledOccurrence(long planId, long taskId, LocalDate scheduledOn) {
    return Boolean.TRUE.equals(queries.value("""
      SELECT EXISTS (SELECT 1 FROM fertilization_plan_task occurrence JOIN farm_task task ON task.id = occurrence.task_id
        WHERE occurrence.plan_id = ? AND task.id <> ? AND task.scheduled_date = ?)
      """, Boolean.class, planId, taskId, scheduledOn));
  }

  boolean isBalanceCanceled(long planId, long taskId) {
    return Boolean.TRUE.equals(queries.value("""
      SELECT EXISTS (SELECT 1 FROM fertilization_plan_task WHERE plan_id = ? AND task_id = ? AND canceled_quantity > 0)
      """, Boolean.class, planId, taskId));
  }

  void reschedule(long taskId, LocalDate scheduledOn) {
    // The link's occurrence_on is the original recurrence key used when generating tasks again.
    queries.execute("""
      UPDATE farm_task SET scheduled_date = ?, version = version + 1, updated_at = CURRENT_TIMESTAMP WHERE id = ?
      """, scheduledOn, taskId);
  }

  void cancelBalance(ScheduledOccurrence occurrence, BigDecimal canceledQuantity) {
    queries.execute("UPDATE fertilization_plan_task SET canceled_quantity = ? WHERE id = ?",
      canceledQuantity, occurrence.id());
    boolean withoutApplications = occurrence.appliedQuantity().signum() == 0;
    queries.execute("""
      UPDATE farm_task SET status = ?, fertilization_canceled = ?, version = version + 1,
        updated_at = CURRENT_TIMESTAMP WHERE id = ?
      """, withoutApplications ? "blocked" : occurrence.taskStatus(), withoutApplications, occurrence.taskId());
  }

  void recordChange(ScheduledOccurrence occurrence, UUID operationId, OccurrenceAction action, String reason,
    long actorId, LocalDate scheduledOn, BigDecimal pendingQuantity, BigDecimal canceledQuantity) {
    queries.execute("""
      INSERT INTO fertilization_occurrence_change (occurrence_id, operation_id, action, previous_version,
        previous_occurrence_on, occurrence_on, applied_quantity, previous_pending_quantity, pending_quantity,
        canceled_quantity, reason, changed_by) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
      """, occurrence.id(), operationId, action.name(), occurrence.version(), occurrence.scheduledDate(), scheduledOn,
      occurrence.appliedQuantity(), occurrence.pendingQuantity(), pendingQuantity, canceledQuantity, reason, actorId);
  }

  Optional<AuditEntry> findChange(long occurrenceId, UUID operationId) {
    return queries.select("SELECT * FROM fertilization_occurrence_change WHERE occurrence_id = ? AND operation_id = ?",
      FertilizationOccurrenceRepository::readChange, occurrenceId, operationId).stream().findFirst();
  }

  List<AuditEntry> listPlanHistory(long planId) {
    return queries.select("""
      SELECT audit.* FROM fertilization_occurrence_change audit
      JOIN fertilization_plan_task occurrence ON occurrence.id = audit.occurrence_id
      WHERE occurrence.plan_id = ? ORDER BY audit.id DESC
      """, FertilizationOccurrenceRepository::readChange, planId);
  }

  List<OccurrenceChange> listHistory(long occurrenceId) {
    return queries.select("SELECT * FROM fertilization_occurrence_change WHERE occurrence_id = ? ORDER BY id DESC",
      row -> readChange(row).change(), occurrenceId);
  }

  private static ScheduledOccurrence readOccurrence(JpaSql.Row row) {
    return new ScheduledOccurrence(row.longValue("id"), row.longValue("task_id"), row.date("occurrence_on"),
      row.date("scheduled_date"), row.longValue("version"), row.text("status"),
      row.value("total_quantity", BigDecimal.class), row.value("applied_quantity", BigDecimal.class),
      row.value("canceled_quantity", BigDecimal.class));
  }

  private static AuditEntry readChange(JpaSql.Row row) {
    var change = new OccurrenceChange(row.value("operation_id", UUID.class), OccurrenceAction.valueOf(row.text("action")),
      row.text("reason"), row.longValue("changed_by"), row.instant("changed_at"), row.date("previous_occurrence_on"),
      row.date("occurrence_on"), row.value("applied_quantity", BigDecimal.class),
      row.value("previous_pending_quantity", BigDecimal.class), row.value("pending_quantity", BigDecimal.class),
      row.value("canceled_quantity", BigDecimal.class));
    return new AuditEntry(row.longValue("occurrence_id"), row.longValue("previous_version"), change);
  }
}
