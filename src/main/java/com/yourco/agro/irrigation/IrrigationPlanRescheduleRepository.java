package com.yourco.agro.irrigation;

import com.yourco.agro.irrigation.IrrigationDtos.PlanReschedule;
import com.yourco.agro.irrigation.IrrigationDtos.ReschedulePlan;
import com.yourco.agro.persistence.JpaSql;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

@Repository
public class IrrigationPlanRescheduleRepository {
  private static final String HISTORY = """
    SELECT h.id, h.plan_id, h.previous_scheduled_on, CAST(h.previous_scheduled_time AS VARCHAR) AS previous_time,
      h.scheduled_on, CAST(h.scheduled_time AS VARCHAR) AS new_time, h.reason, h.changed_by,
      u.name AS changed_by_name, h.changed_at
    FROM irrigation_plan_reschedule h JOIN app_user u ON u.id = h.changed_by
    """;

  private final JpaSql queries;

  public IrrigationPlanRescheduleRepository(JpaSql queries) {
    this.queries = queries;
  }

  boolean hasExecution(long planId) {
    return Boolean.TRUE.equals(queries.value("SELECT EXISTS (SELECT 1 FROM irrigation_execution WHERE plan_id=?)",
      Boolean.class, planId));
  }

  boolean rescheduleOpenTask(long taskId, ReschedulePlan request) {
    return queries.execute("""
      UPDATE farm_task SET scheduled_date = ?, scheduled_time = CAST(? AS TIME(6)),
        version = version + 1, updated_at = CURRENT_TIMESTAMP
      WHERE id = ? AND status IN ('pending', 'progress', 'blocked')
      """, request.scheduledOn(), request.scheduledTime().toString(), taskId) == 1;
  }

  void updatePlan(long planId, String details) {
    // occurrence_on identifies the generated turn when the recurring schedule runs again.
    queries.execute("UPDATE irrigation_plan SET details = ?, version = version + 1 WHERE id = ?", details, planId);
  }

  PlanReschedule recordChange(long planId, LocalDate previousDate, LocalTime previousTime,
                              ReschedulePlan request, long changedBy) {
    long id = queries.insert("""
      INSERT INTO irrigation_plan_reschedule(plan_id, previous_scheduled_on, previous_scheduled_time,
        scheduled_on, scheduled_time, reason, changed_by)
      VALUES (?, ?, CAST(? AS TIME(6)), ?, CAST(? AS TIME(6)), ?, ?)
      """, planId, previousDate, previousTime.toString(), request.scheduledOn(), request.scheduledTime().toString(),
      request.reason().strip(), changedBy);
    return queries.selectOne(HISTORY + " WHERE h.id = ?", IrrigationPlanRescheduleRepository::readChange, id);
  }

  List<PlanReschedule> listChanges(long planId) {
    return queries.select(HISTORY + " WHERE h.plan_id = ? ORDER BY h.id DESC",
      IrrigationPlanRescheduleRepository::readChange, planId);
  }

  private static PlanReschedule readChange(JpaSql.Row row) {
    return new PlanReschedule(row.longValue("id"), row.longValue("plan_id"), row.date("previous_scheduled_on"),
      LocalTime.parse(row.text("previous_time")), row.date("scheduled_on"), LocalTime.parse(row.text("new_time")),
      row.text("reason"), row.longValue("changed_by"), row.text("changed_by_name"), row.instant("changed_at"));
  }
}
