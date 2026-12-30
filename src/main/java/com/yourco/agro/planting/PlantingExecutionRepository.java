package com.yourco.agro.planting;

import com.yourco.agro.persistence.JpaSql;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import static com.yourco.agro.planting.PlantingDtos.*;

@Repository
class PlantingExecutionRepository {
  private final JpaSql queries;

  PlantingExecutionRepository(JpaSql queries) {
    this.queries = queries;
  }

  record MaterialBalance(BigDecimal accepted, long reserved, long consumed) {
    BigDecimal remaining() {
      return accepted.subtract(BigDecimal.valueOf(consumed));
    }

    BigDecimal available() {
      return remaining().subtract(BigDecimal.valueOf(reserved)).max(BigDecimal.ZERO);
    }
  }

  record RecordedExecution(ExecutionReceipt receipt, int plantsRejected, String locationDetails, String operatorNotes) {
    boolean matches(ExecutionRequest request) {
      return receipt.executedOn().equals(request.executedOn())
        && receipt.areaHa().compareTo(request.areaHa()) == 0
        && receipt.plantsPlanted() == request.plantsPlanted()
        && plantsRejected == request.plantsRejected()
        && Objects.equals(locationDetails, request.locationDetails())
        && Objects.equals(operatorNotes, request.operatorNotes());
    }
  }

  void lockCycle(long cycleId) {
    queries.value("SELECT id FROM crop_cycle WHERE id = ? FOR UPDATE", Long.class, cycleId);
  }

  Map<String, Object> lockCycleDetails(long cycleId) {
    return queries.row("SELECT * FROM crop_cycle WHERE id = ? FOR UPDATE", cycleId);
  }

  Map<String, Object> lockMaterialLot(long materialLotId) {
    return queries.row("SELECT * FROM planting_material_lot WHERE id = ? FOR UPDATE", materialLotId);
  }

  MaterialBalance getMaterialBalance(long materialLotId) {
    return queries.selectOne("""
      SELECT quantity_accepted, quantity_consumed, quantity_reserved
      FROM planting_material_balance WHERE material_lot_id = ?
      """, row -> new MaterialBalance(row.value("quantity_accepted", BigDecimal.class),
        row.longValue("quantity_reserved"), row.longValue("quantity_consumed")), materialLotId);
  }

  List<Map<String, Object>> listMaterials(long farmId) {
    return queries.rows("""
      SELECT lot.*, balance.quantity_reserved, balance.quantity_consumed
      FROM planting_material_lot lot JOIN planting_material_balance balance ON balance.material_lot_id = lot.id
      WHERE lot.farm_id = ? ORDER BY lot.id DESC
      """, farmId);
  }

  List<Map<String, Object>> listPlans(long farmId) {
    return queries.rows("""
      SELECT p.*, progress.plants_planted + progress.plants_rejected AS quantity_consumed
      FROM planting_plan p JOIN planting_plan_progress progress ON progress.plan_id = p.id
      JOIN crop_cycle c ON c.id = p.cycle_id JOIN block b ON b.id = c.block_id
      JOIN field f ON f.id = b.field_id WHERE f.farm_id = ? ORDER BY p.id DESC
      """, farmId);
  }

  void approvePlan(long planId, long approvedBy, String reason) {
    queries.execute("""
      UPDATE planting_plan SET status = 'APPROVED', reserved_plants = target_plants, version = version + 1,
        approved_by = ?, approved_at = CURRENT_TIMESTAMP, decision_reason = ? WHERE id = ?
      """, approvedBy, reason, planId);
  }

  boolean matchesClosure(long cycleId, StageRequest request, long userId) {
    // Older cycles can have ambiguous closures. Only replay a uniquely identified decision.
    var matches = queries.select("""
      SELECT created_by, notes FROM crop_cycle_stage_history
      WHERE cycle_id = ? AND stage = 'CLOSED' AND observed_on = ? LIMIT 2
      """, row -> row.longValue("created_by") == userId && Objects.equals(row.text("notes"), request.notes()),
      cycleId, request.observedOn());
    return matches.size() == 1 && matches.get(0);
  }

  void recordStage(long cycleId, StageRequest request, long userId) {
    queries.insert("""
      INSERT INTO crop_cycle_stage_history(cycle_id, stage, observed_on, notes, created_by)
      VALUES (?, ?, ?, ?, ?)
      """, cycleId, request.stage().name(), request.observedOn(), request.notes(), userId);
  }

  boolean hasLaterObservation(long cycleId, LocalDate observedOn) {
    return Boolean.TRUE.equals(queries.value("""
      SELECT EXISTS (
        SELECT 1 FROM crop_cycle_stage_history stage
        WHERE stage.cycle_id = ? AND stage.observed_on > ?
          AND (stage.stage <> 'CLOSED' OR NOT EXISTS (
            SELECT 1 FROM planting_cycle_field_dates field_date
            WHERE field_date.cycle_id = stage.cycle_id AND field_date.executed_on > stage.observed_on
          ))
      )
      """, Boolean.class, cycleId, observedOn));
  }

  boolean hasLaterExecution(long cycleId, LocalDate observedOn) {
    return Boolean.TRUE.equals(queries.value("""
      SELECT EXISTS (
        SELECT 1 FROM planting_cycle_field_dates WHERE cycle_id = ? AND executed_on > ?
      )
      """, Boolean.class, cycleId, observedOn));
  }

  void updateObservedStage(long cycleId, StageRequest request, String status) {
    LocalDate closedOn = request.stage() == Stage.CLOSED ? request.observedOn() : null;
    queries.execute("""
      UPDATE crop_cycle SET current_stage = ?, status = ?, closed_on = ?, version = version + 1 WHERE id = ?
      """, request.stage().name(), status, closedOn, cycleId);
  }

  void releaseCycleReservations(long cycleId) {
    queries.execute("UPDATE planting_plan SET reserved_plants = 0 WHERE cycle_id = ? AND reserved_plants > 0", cycleId);
  }

  void closePlanTasks(long cycleId) {
    // Invalidate even unchanged reviews and blocks so a simultaneous PATCH cannot restart work.
    queries.execute("""
      UPDATE farm_task t SET
        status = CASE WHEN t.status = 'review' AND plan.has_execution THEN 'review' ELSE 'blocked' END,
        notes = CASE WHEN t.status = 'review' AND plan.has_execution THEN t.notes
          ELSE COALESCE(NULLIF(t.notes, ''), 'Siembra bloqueada por cierre del ciclo.') END,
        version = t.version + 1, updated_at = CURRENT_TIMESTAMP
      FROM (
        SELECT p.task_id, EXISTS (SELECT 1 FROM planting_execution e WHERE e.plan_id = p.id) AS has_execution
        FROM planting_plan p WHERE p.cycle_id = ?
      ) plan
      WHERE plan.task_id = t.id AND t.status <> 'completed'
      """, cycleId);
  }

  Optional<RecordedExecution> findExecution(long planId, UUID requestId) {
    return queries.select("""
      SELECT id, plan_id, event_id, executed_on, area_ha, plants_planted, plants_rejected, location_details, operator_notes
      FROM planting_execution WHERE plan_id = ? AND request_id = ?
      """, row -> new RecordedExecution(new ExecutionReceipt(row.longValue("id"), row.longValue("plan_id"),
        row.longValue("event_id"), row.date("executed_on"), row.value("area_ha", BigDecimal.class),
        row.intValue("plants_planted")), row.intValue("plants_rejected"), row.text("location_details"),
        row.text("operator_notes")), planId, requestId).stream().findFirst();
  }

  record PlanProgress(BigDecimal areaHa, long plantsPlanted) {}

  PlanProgress getPlanProgress(long planId) {
    return queries.selectOne("SELECT executed_area_ha, plants_planted FROM planting_plan_progress WHERE plan_id = ?",
      row -> new PlanProgress(row.value("executed_area_ha", BigDecimal.class), row.longValue("plants_planted")), planId);
  }

  ExecutionReceipt recordExecution(long planId, long materialLotId, long cycleId, long blockId, Long rowId, long taskId,
                                   long userId, ExecutionRequest request) {
    long eventId = queries.insert("""
      INSERT INTO field_event(event_type, occurred_at, created_by_user_id, block_id, row_id, notes)
      VALUES ('HANDLING_EVENT', ?, ?, ?, ?, ?)
      """, Timestamp.valueOf(request.executedOn().atStartOfDay()), userId, blockId, rowId,
      "Siembra · plan #" + planId + " · " + request.plantsPlanted() + " plantas");
    long executionId = queries.insert("""
      INSERT INTO planting_execution(plan_id, event_id, material_lot_id, request_id, executed_on, area_ha,
        plants_planted, plants_rejected, location_details, operator_notes, created_by)
      VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
      """, planId, eventId, materialLotId, request.requestId(), request.executedOn(), request.areaHa(),
      request.plantsPlanted(), request.plantsRejected(), request.locationDetails(), request.operatorNotes(), userId);
    queries.execute("""
      UPDATE planting_plan SET reserved_plants = GREATEST(0, reserved_plants - ?) WHERE id = ?
      """, (long) request.plantsPlanted() + request.plantsRejected(), planId);
    queries.execute("""
      UPDATE crop_cycle SET status = CASE WHEN status IN ('DRAFT', 'PLANNED') THEN 'ESTABLISHING' ELSE status END,
        current_stage = CASE WHEN current_stage = 'PLANNED' THEN 'ESTABLISHMENT' ELSE current_stage END,
        planted_on = LEAST(COALESCE(planted_on, CAST(? AS date)), CAST(? AS date)), version = version + 1
      WHERE id = ?
      """, request.executedOn(), request.executedOn(), cycleId);
    queries.execute("""
      UPDATE farm_task SET status = 'progress', version = version + 1, updated_at = CURRENT_TIMESTAMP
      WHERE id = ? AND status = 'pending'
      """, taskId);
    return new ExecutionReceipt(executionId, planId, eventId, request.executedOn(), request.areaHa().setScale(6), request.plantsPlanted());
  }

  CycleSummary summarizeCycle(long cycleId) {
    return queries.selectOne("""
      SELECT totals.*, sample.checked_on, sample.plants_checked, sample.surviving_plants
      FROM (
        SELECT COALESCE(SUM(CASE WHEN status = 'APPROVED' THEN planned_area_ha END), 0) AS planned_area,
          COALESCE(SUM(CASE WHEN status = 'APPROVED' THEN target_plants END), 0) AS target,
          COALESCE(SUM(executed_area_ha), 0) AS executed_area, COALESCE(SUM(plants_planted), 0) AS planted,
          COALESCE(SUM(plants_rejected), 0) AS rejected, MIN(first_execution_on) AS first_on, MAX(last_execution_on) AS last_on
        FROM planting_plan_progress WHERE cycle_id = ?
      ) totals LEFT JOIN (
        SELECT checked_on, plants_checked, surviving_plants FROM planting_establishment_check
        WHERE cycle_id = ? ORDER BY checked_on DESC, id DESC LIMIT 1
      ) sample ON TRUE
      """, row -> {
        BigDecimal planned = row.value("planned_area", BigDecimal.class);
        BigDecimal executed = row.value("executed_area", BigDecimal.class);
        long target = row.longValue("target");
        long planted = row.longValue("planted");
        return new CycleSummary(planned, executed, planned.subtract(executed), target, planted,
          row.longValue("rejected"), target - planted, row.date("first_on"), row.date("last_on"),
          row.date("checked_on"), row.value("plants_checked", Integer.class), row.value("surviving_plants", Integer.class));
      }, cycleId, cycleId);
  }
}
