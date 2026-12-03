package com.yourco.agro.planting;

import com.yourco.agro.persistence.JpaSql;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static com.yourco.agro.planting.ResowingDtos.*;

@Repository
class ResowingRepository {
  private final JpaSql queries;

  ResowingRepository(JpaSql queries) {
    this.queries = queries;
  }

  record MortalityCheck(long id, long cycleId, long blockId, long farmId, Long rowId, String rowCode,
                        LocalDate checkedOn, int deadPlants, int replacedPlants) {}

  Optional<MortalityCheck> findMortalityCheck(long checkId) {
    return queries.select("""
      SELECT s.id, s.cycle_id, c.block_id, f.farm_id, r.id AS row_id, r.row_code, s.checked_on, s.dead_plants, s.replaced_plants
      FROM planting_establishment_check s JOIN crop_cycle c ON c.id = s.cycle_id
      JOIN block b ON b.id = c.block_id JOIN field f ON f.id = b.field_id
      LEFT JOIN row_line r ON r.id = s.row_id AND r.block_id = b.id
      WHERE s.id = ?
      """, row -> new MortalityCheck(row.longValue("id"), row.longValue("cycle_id"), row.longValue("block_id"),
      row.longValue("farm_id"), row.value("row_id", Long.class), row.text("row_code"), row.date("checked_on"),
      row.intValue("dead_plants"), row.intValue("replaced_plants")), checkId).stream().findFirst();
  }

  boolean isRowInBlock(long rowId, long blockId) {
    return !queries.values("SELECT id FROM row_line WHERE id = ? AND block_id = ?", Long.class, rowId, blockId).isEmpty();
  }

  long saveCheck(long cycleId, Long rowId, PlantingDtos.EstablishmentCheckRequest request, long userId) {
    return queries.insert("""
      INSERT INTO planting_establishment_check(cycle_id, row_id, checked_on, plants_checked, surviving_plants,
        dead_plants, replaced_plants, uniformity, causes, notes, created_by) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
      """, cycleId, rowId, request.checkedOn(), request.plantsChecked(), request.survivingPlants(), request.deadPlants(),
      request.replacedPlants(), request.uniformity(), request.causes(), request.notes(), userId);
  }

  List<Map<String, Object>> listChecks(long cycleId) {
    return queries.select("""
      SELECT id, row_id, checked_on, plants_checked, surviving_plants, dead_plants, replaced_plants,
        uniformity, causes, notes, created_by FROM planting_establishment_check
      WHERE cycle_id = ? ORDER BY checked_on DESC, id DESC
      """, row -> {
        var check = new LinkedHashMap<String, Object>();
        check.put("id", row.longValue("id"));
        check.put("rowId", row.value("row_id", Long.class));
        check.put("checkedOn", row.date("checked_on"));
        check.put("plantsChecked", row.intValue("plants_checked"));
        check.put("survivingPlants", row.intValue("surviving_plants"));
        check.put("deadPlants", row.intValue("dead_plants"));
        check.put("replacedPlants", row.intValue("replaced_plants"));
        check.put("createdBy", row.longValue("created_by"));
        check.put("uniformity", row.text("uniformity"));
        check.put("causes", row.text("causes"));
        check.put("notes", row.text("notes"));
        // Older clients received the lowercase SQL aliases from JpaSql.
        for (String key : List.of("checkedOn", "plantsChecked", "survivingPlants", "deadPlants", "replacedPlants", "createdBy")) {
          check.put(key.toLowerCase(java.util.Locale.ROOT), check.get(key));
        }
        return check;
      }, cycleId);
  }

  private static final String SELECT_RESOWING = """
    SELECT r.id, s.cycle_id, r.check_id, s.row_id, r.material_lot_id, r.task_id, t.assignee_id,
      t.scheduled_date, r.planned_plants, r.status, r.executed_on, r.replanted_plants, r.verified_on, r.established_plants
    FROM planting_resowing r JOIN planting_establishment_check s ON s.id = r.check_id
    JOIN farm_task t ON t.id = r.task_id
    """;

  List<Resowing> list(long farmId) {
    return queries.select(SELECT_RESOWING + "WHERE t.farm_id = ? ORDER BY t.scheduled_date DESC, r.id DESC",
      this::mapResowing, farmId);
  }

  Optional<Resowing> findByCheck(long checkId) {
    return queries.select(SELECT_RESOWING + "WHERE r.check_id = ?", this::mapResowing, checkId).stream().findFirst();
  }

  Optional<Long> findCheckId(long resowingId) {
    return queries.values("SELECT check_id FROM planting_resowing WHERE id = ?", Long.class, resowingId).stream().findFirst();
  }

  Resowing get(long resowingId) {
    return queries.selectOne(SELECT_RESOWING + "WHERE r.id = ?", this::mapResowing, resowingId);
  }

  private Resowing mapResowing(JpaSql.Row row) {
    return new Resowing(row.longValue("id"), row.longValue("cycle_id"), row.longValue("check_id"), row.longValue("row_id"),
      row.longValue("material_lot_id"), row.longValue("task_id"), row.longValue("assignee_id"), row.date("scheduled_date"),
      row.intValue("planned_plants"), Status.valueOf(row.text("status")), row.date("executed_on"),
      row.value("replanted_plants", Integer.class), row.date("verified_on"), row.value("established_plants", Integer.class));
  }

  String lockCycleStatus(long cycleId) {
    return queries.value("SELECT status FROM crop_cycle WHERE id = ? FOR UPDATE", String.class, cycleId);
  }

  boolean lockCompatibleMaterialLot(long lotId, long farmId, long cycleId) {
    return !queries.values("""
      SELECT lot.id FROM planting_material_lot lot CROSS JOIN crop_cycle cycle
      WHERE lot.id = ? AND lot.farm_id = ? AND cycle.id = ? AND lot.status = 'ACCEPTED'
        AND (lot.cycle_id IS NULL OR lot.cycle_id = cycle.id)
        AND CASE WHEN lot.crop_catalog_id IS NOT NULL AND cycle.crop_catalog_id IS NOT NULL
          THEN lot.crop_catalog_id = cycle.crop_catalog_id ELSE lower(trim(lot.crop)) = lower(trim(cycle.crop)) END
        AND CASE WHEN cycle.variety_id IS NULL AND NULLIF(trim(cycle.variety), '') IS NULL THEN TRUE
          WHEN lot.variety_id IS NOT NULL AND cycle.variety_id IS NOT NULL THEN lot.variety_id = cycle.variety_id
          ELSE lower(trim(lot.variety)) = lower(trim(cycle.variety)) END
      FOR UPDATE OF lot
      """, Long.class, lotId, farmId, cycleId).isEmpty();
  }

  long create(long checkId, long taskId, ScheduleRequest request, long userId) {
    return queries.insert("""
      INSERT INTO planting_resowing(check_id, task_id, material_lot_id, planned_plants, status, created_by)
      VALUES (?, ?, ?, ?, 'SCHEDULED', ?)
      """, checkId, taskId, request.materialLotId(), request.plannedPlants(), userId);
  }

  String lockTaskStatus(long taskId) {
    return queries.value("SELECT status FROM farm_task WHERE id = ? FOR UPDATE", String.class, taskId);
  }

  void recordExecution(Resowing resowing, ExecutionRequest request, long userId) {
    queries.execute("""
      UPDATE planting_resowing SET status = 'EXECUTED', executed_on = ?, replanted_plants = ?, executed_by = ? WHERE id = ?
      """, request.executedOn(), request.replantedPlants(), userId, resowing.id());
    updateTaskStatus(resowing.taskId(), "review");
  }

  void recordVerification(Resowing resowing, VerificationRequest request, long userId) {
    queries.execute("""
      UPDATE planting_resowing SET status = 'VERIFIED', verified_on = ?, established_plants = ?, verified_by = ? WHERE id = ?
      """, request.verifiedOn(), request.establishedPlants(), userId, resowing.id());
    updateTaskStatus(resowing.taskId(), "completed");
  }

  private void updateTaskStatus(long taskId, String status) {
    queries.execute("UPDATE farm_task SET status = ?, version = version + 1, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
      status, taskId);
  }

  void cancelScheduled(long cycleId) {
    queries.execute("""
      UPDATE farm_task SET status = 'blocked', notes = 'Resiembra cancelada por cierre del ciclo.',
        version = version + 1, updated_at = CURRENT_TIMESTAMP
      WHERE id IN (SELECT r.task_id FROM planting_resowing r JOIN planting_establishment_check s ON s.id = r.check_id
        WHERE s.cycle_id = ? AND r.status = 'SCHEDULED')
      """, cycleId);
    queries.execute("""
      UPDATE planting_resowing SET status = 'CANCELED'
      WHERE status = 'SCHEDULED' AND check_id IN (SELECT id FROM planting_establishment_check WHERE cycle_id = ?)
      """, cycleId);
  }
}
