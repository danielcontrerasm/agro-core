package com.yourco.agro.inspections;

import com.yourco.agro.persistence.JpaSql;
import com.yourco.agro.tasks.TaskDtos.Status;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;

import static com.yourco.agro.inspections.InspectionVisitWorkDtos.*;

@Repository
class InspectionVisitWorkRepository {
  record VisitState(boolean sourceActive, Long followupId) {
    boolean isPending() {
      return sourceActive && followupId == null;
    }
  }

  record Task(long id, long assigneeId, String assigneeName, LocalDate date, LocalTime time, Status status) {}

  private static final String ACTIVE_REMINDER = """
    (e.action = 'REMIND' AND e.read_at IS NULL AND e.archived_at IS NULL) AS active
    """;
  private static final String INBOX = """
    SELECT e.*, i.problem_code, i.block_id, u.name AS author_name,
    """ + ACTIVE_REMINDER + """
    FROM inspection_visit_work_event e JOIN phytosanitary_inspection i ON i.id = e.inspection_id
    JOIN app_user u ON u.id = e.recorded_by_user_id
    WHERE e.farm_id = ? AND e.assignee_id = ? AND e.action = 'REMIND'
    """;

  private final JpaSql queries;

  InspectionVisitWorkRepository(JpaSql queries) {
    this.queries = queries;
  }

  void lockProblem(String problemCode) {
    queries.value("SELECT code FROM phytosanitary_problem WHERE code = ? FOR SHARE", String.class, problemCode);
  }

  VisitState findVisitState(long inspectionId) {
    return queries.selectOne("""
      WITH RECURSIVE descendants AS (
        SELECT id, canceled_at, inspected_at FROM phytosanitary_inspection WHERE parent_inspection_id = ?
        UNION ALL
        SELECT i.id, i.canceled_at, i.inspected_at FROM phytosanitary_inspection i
        JOIN descendants d ON i.parent_inspection_id = d.id
      )
      SELECT (p.active AND NOT i.resolved AND i.assessment_status <> 'DISCARDED' AND i.canceled_at IS NULL) AS active,
        (SELECT id FROM descendants WHERE canceled_at IS NULL ORDER BY inspected_at, id LIMIT 1) AS followup_id
      FROM phytosanitary_inspection i JOIN phytosanitary_problem p ON p.code = i.problem_code WHERE i.id = ?
      """, row -> new VisitState(row.booleanValue("active"), row.value("followup_id", Long.class)), inspectionId, inspectionId);
  }

  List<Long> findTrackedAncestors(long inspectionId) {
    return queries.values("""
      WITH RECURSIVE ancestry AS (
        SELECT id, parent_inspection_id FROM phytosanitary_inspection WHERE id = ?
        UNION ALL SELECT i.id, i.parent_inspection_id FROM phytosanitary_inspection i
        JOIN ancestry a ON i.id = a.parent_inspection_id
      )
      SELECT i.id FROM phytosanitary_inspection i JOIN ancestry a ON i.id = a.id
      WHERE EXISTS (SELECT 1 FROM inspection_visit_work_event e WHERE e.inspection_id = i.id)
      ORDER BY i.id DESC FOR UPDATE OF i
      """, Long.class, inspectionId);
  }

  List<Long> findTrackedForProblem(String problemCode) {
    return queries.values("""
      SELECT i.id FROM phytosanitary_inspection i
      WHERE i.problem_code = ? AND EXISTS (SELECT 1 FROM inspection_visit_work_event e WHERE e.inspection_id = i.id)
      ORDER BY i.id DESC FOR UPDATE OF i
      """, Long.class, problemCode);
  }

  Optional<Task> findTask(long inspectionId) {
    return queries.select("""
      SELECT t.*, u.name AS assignee FROM farm_task t JOIN app_user u ON u.id = t.assignee_id WHERE t.inspection_id = ?
      """, row -> new Task(row.longValue("id"), row.longValue("assignee_id"), row.text("assignee"),
      row.date("scheduled_date"), row.time("scheduled_time"), Status.valueOf(row.text("status"))), inspectionId).stream().findFirst();
  }

  boolean isMember(long farmId, long userId) {
    return !queries.values("SELECT user_id FROM farm_membership WHERE farm_id = ? AND user_id = ? FOR UPDATE",
      Long.class, farmId, userId).isEmpty();
  }

  void linkTask(long taskId, long inspectionId) {
    queries.execute("UPDATE farm_task SET inspection_id = ?, inspection_work_active = TRUE WHERE id = ?", inspectionId, taskId);
  }

  void setEffectiveDate(long inspectionId, LocalDate date) {
    queries.execute("UPDATE phytosanitary_inspection SET scheduled_visit_date = ? WHERE id = ?", date, inspectionId);
  }

  boolean rescheduleTask(long taskId, RecordEvent request) {
    return queries.execute("""
      UPDATE farm_task SET assignee_id = ?, scheduled_date = ?, scheduled_time = ?,
        updated_at = clock_timestamp(), version = version + 1
      WHERE id = ? AND status IN ('pending', 'progress', 'blocked') AND inspection_work_active
      """, request.assigneeId(), request.scheduledDate(), request.scheduledTime(), taskId) == 1;
  }

  void syncTask(long inspectionId, VisitState state) {
    queries.execute("""
      UPDATE farm_task SET followup_inspection_id = ?, inspection_work_active = ?,
        status = CASE WHEN NOT ? THEN CASE WHEN status = 'completed' THEN 'completed' ELSE 'blocked' END
          WHEN CAST(? AS bigint) IS NOT NULL THEN 'review' ELSE 'pending' END,
        version = version + 1, updated_at = clock_timestamp()
      WHERE inspection_id = ? AND (followup_inspection_id IS DISTINCT FROM CAST(? AS bigint) OR inspection_work_active <> ?)
      """, state.followupId(), state.sourceActive(), state.sourceActive(), state.followupId(),
      inspectionId, state.followupId(), state.sourceActive());
  }

  void archiveReminders(long inspectionId) {
    queries.execute("""
      UPDATE inspection_visit_work_event SET archived_at = clock_timestamp()
      WHERE inspection_id = ? AND action = 'REMIND' AND read_at IS NULL AND archived_at IS NULL
      """, inspectionId);
  }

  Optional<Long> findRequestVersion(long inspectionId, UUID requestId) {
    return queries.values("""
      SELECT version FROM inspection_visit_work_event WHERE inspection_id = ? AND request_id = ?
      """, Long.class, inspectionId, requestId).stream().findFirst();
  }

  void appendEvent(long inspectionId, long focusId, long farmId, LocalDate dueDate, RecordEvent request, long actorId) {
    queries.execute("""
      INSERT INTO inspection_visit_work_event(inspection_id, focus_id, farm_id, due_date, request_id, version,
        action, assignee_id, scheduled_date, scheduled_time, reason, recorded_by_user_id)
      VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
      """, inspectionId, focusId, farmId, dueDate, request.requestId(), request.version() + 1, request.action().name(),
      request.assigneeId(), request.scheduledDate(), request.scheduledTime(), request.reason(), actorId);
  }

  List<Event> findHistory(long inspectionId) {
    return queries.select("""
      SELECT e.*, a.name AS assignee_name, u.name AS author_name,
      """ + ACTIVE_REMINDER + """
      FROM inspection_visit_work_event e JOIN app_user a ON a.id = e.assignee_id
      JOIN app_user u ON u.id = e.recorded_by_user_id WHERE e.inspection_id = ? ORDER BY e.version
      """, row -> new Event(row.longValue("id"), row.longValue("version"), Action.valueOf(row.text("action")),
      row.longValue("assignee_id"), row.text("assignee_name"), row.date("scheduled_date"), row.time("scheduled_time"),
      row.text("reason"), row.instant("recorded_at"), row.longValue("recorded_by_user_id"), row.text("author_name"),
      row.instant("read_at"), row.booleanValue("active")), inspectionId);
  }

  List<Reminder> findInbox(long farmId, long userId) {
    return queries.select(INBOX + " ORDER BY e.recorded_at DESC, e.id DESC", this::reminder, farmId, userId);
  }

  Optional<Reminder> markRead(long farmId, long userId, long reminderId) {
    queries.execute("""
      UPDATE inspection_visit_work_event SET read_at = clock_timestamp()
      WHERE farm_id = ? AND assignee_id = ? AND action = 'REMIND' AND id = ? AND read_at IS NULL
      """, farmId, userId, reminderId);
    return queries.select(INBOX + " AND e.id = ?", this::reminder, farmId, userId, reminderId).stream().findFirst();
  }

  private Reminder reminder(JpaSql.Row row) {
    return new Reminder(row.longValue("id"), row.longValue("inspection_id"), row.longValue("focus_id"),
      row.date("due_date"), row.text("problem_code"), row.longValue("block_id"), row.text("reason"), row.instant("recorded_at"),
      row.longValue("recorded_by_user_id"), row.text("author_name"), row.instant("read_at"), row.booleanValue("active"));
  }
}
