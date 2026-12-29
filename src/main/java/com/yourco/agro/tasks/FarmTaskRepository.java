package com.yourco.agro.tasks;

import com.yourco.agro.persistence.JpaSql;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Repository;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Repository
class FarmTaskRepository {
  private final JpaSql queries;

  FarmTaskRepository(JpaSql queries) {
    this.queries = queries;
  }

  private static final String TASK_FROM = " FROM farm_task t JOIN app_user u ON u.id = t.assignee_id ";
  private static final String WITH_PLANTING = """
    SELECT t.id, t.farm_id, t.field_id, t.block_id, t.assignee_id, u.name AS assignee,
           t.title, t.activity, t.scheduled_date, t.scheduled_time, t.priority, t.status,
           t.instructions, t.notes, t.version, t.inspection_id, t.followup_inspection_id,
           t.inspection_work_active, t.fertilization_canceled, mortality.cycle_id AS resowing_cycle_id,
           r.check_id AS resowing_check_id, r.status AS resowing_status,
           c.status IN ('CLOSED', 'CANCELED') AS planting_closed,
           CASE WHEN p.id IS NOT NULL THEN EXISTS (
             SELECT 1 FROM planting_execution e WHERE e.plan_id = p.id
           ) END AS planting_has_execution
    """ + TASK_FROM + """
    LEFT JOIN planting_resowing r ON r.task_id = t.id
    LEFT JOIN planting_establishment_check mortality ON mortality.id = r.check_id
    LEFT JOIN planting_plan p ON p.task_id = t.id
    LEFT JOIN crop_cycle c ON c.id = p.cycle_id
    """;

  List<TaskDtos.Assignee> listAssignees(long farmId) {
    return queries.select("""
      SELECT u.id, u.name FROM farm_membership m JOIN app_user u ON u.id = m.user_id
      WHERE m.farm_id = ? ORDER BY u.name, u.id
      """, row -> new TaskDtos.Assignee(row.longValue("id"), row.text("name")), farmId);
  }

  List<TaskDtos.Task> listVisibleTasks(long userId, Long farmId) {
    // An OR here made PostgreSQL underestimate manager results and probe each planting table per task.
    String query = WITH_PLANTING + """
      JOIN farm_membership m ON m.farm_id = t.farm_id AND m.user_id = ?
      WHERE CASE WHEN m.role IN ('ADMIN', 'SUPERVISOR', 'AGRONOMIST') THEN TRUE
                 ELSE t.assignee_id = m.user_id END
      """;
    String order = " ORDER BY t.scheduled_date, t.scheduled_time, t.id";
    if (farmId == null) {
      return queries.select(query + order, this::readTask, userId);
    }
    return queries.select(query + " AND t.farm_id = ?" + order, this::readTask, userId, farmId);
  }

  TaskDtos.Task requireTask(long taskId) {
    return queries.select(WITH_PLANTING + " WHERE t.id = ?", this::readTask, taskId).stream().findFirst()
      .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Tarea no encontrada."));
  }

  TaskDtos.Task readCreatedTask(long taskId) {
    // At this point the originating workflow has not yet linked the new task.
    return queries.selectOne("SELECT t.*, u.name AS assignee" + TASK_FROM + "WHERE t.id = ?", this::readTask, taskId);
  }

  private TaskDtos.Task readTask(JpaSql.Row row) {
    return new TaskDtos.Task(row.text("id"), row.longValue("farm_id"), row.value("field_id", Long.class),
      row.value("block_id", Long.class), row.longValue("assignee_id"), row.text("assignee"),
      row.text("title"), TaskDtos.Activity.valueOf(row.text("activity")),
      row.date("scheduled_date"), row.time("scheduled_time"), TaskDtos.Priority.valueOf(row.text("priority")),
      TaskDtos.Status.valueOf(row.text("status")), row.text("instructions"), row.text("notes"), row.longValue("version"),
      row.value("resowing_cycle_id", Long.class), row.value("resowing_check_id", Long.class), row.text("resowing_status"),
      row.value("inspection_id", Long.class), row.value("followup_inspection_id", Long.class),
      row.value("inspection_work_active", Boolean.class),
      row.booleanValue("fertilization_canceled") ? Boolean.TRUE : null,
      row.value("planting_closed", Boolean.class), row.value("planting_has_execution", Boolean.class));
  }
}
