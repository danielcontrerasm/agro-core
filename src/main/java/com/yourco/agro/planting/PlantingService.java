package com.yourco.agro.planting;

import com.yourco.agro.auth.FarmAccess;
import com.yourco.agro.catalog.CropCatalogService;
import com.yourco.agro.persistence.JpaSql;
import com.yourco.agro.tasks.TaskDtos;
import com.yourco.agro.tasks.TaskService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.*;

import static com.yourco.agro.planting.PlantingDtos.*;

@Service
public class PlantingService {
  private final JpaSql queries;
  private final FarmAccess access;
  private final CropCatalogService catalog;
  private final PlantingCalendarService calendars;
  private final TaskService tasks;
  private final PlantingExecutionRepository executionRepository;
  private final ResowingRepository resowings;

  public PlantingService(JpaSql queries, FarmAccess access, CropCatalogService catalog,
                         PlantingCalendarService calendars, TaskService tasks,
                         PlantingExecutionRepository executionRepository, ResowingRepository resowings) {
    this.queries = queries;
    this.access = access;
    this.catalog = catalog;
    this.calendars = calendars;
    this.tasks = tasks;
    this.executionRepository = executionRepository;
    this.resowings = resowings;
  }

  private ResponseStatusException bad(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, message); }
  private ResponseStatusException conflict(String message) { return new ResponseStatusException(HttpStatus.CONFLICT, message); }


  private Map<String, Object> row(String table, long id) {
    var rows = queries.rows("SELECT * FROM " + table + " WHERE id=?", id);
    if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Registro no encontrado");
    return rows.get(0);
  }

  private long number(Map<String, Object> values, String key) { return ((Number) values.get(key)).longValue(); }

  private Map<String, Object> cycle(long id, boolean manage, boolean lock) {
    var cycle = row("crop_cycle", id);
    long farmId = access.blockFarm(number(cycle, "block_id"));
    if (manage) access.requireAgronomic(farmId); else access.require(farmId, false);
    if (lock) {
      return executionRepository.lockCycleDetails(id);
    }
    return cycle;
  }

  private Map<String, Object> plan(long id, boolean manage, boolean lock) {
    var plan = row("planting_plan", id);
    var cycle = row("crop_cycle", number(plan, "cycle_id"));
    long farmId = access.blockFarm(number(cycle, "block_id"));
    if (manage) access.requireAgronomic(farmId); else access.require(farmId, false);
    if (lock) {
      // Closing a cycle releases its plans' reservations. Acquire locks in the same order.
      executionRepository.lockCycle(number(cycle, "id"));
      return queries.row("SELECT * FROM planting_plan WHERE id=? FOR UPDATE", id);
    }
    return plan;
  }

  private Map<String, Object> presentCycle(Map<String, Object> source) {
    var result = new LinkedHashMap<String, Object>();
    result.put("id", source.get("id"));
    result.put("blockId", source.get("block_id"));
    result.put("rowId", source.get("row_id"));
    result.put("cropId", source.get("crop_catalog_id"));
    result.put("varietyId", source.get("variety_id"));
    result.put("code", source.get("code"));
    result.put("crop", source.get("crop"));
    result.put("variety", source.get("variety"));
    result.put("status", source.get("status"));
    result.put("currentStage", source.get("current_stage"));
    result.put("plannedPlantingFrom", source.get("planned_planting_from"));
    result.put("plannedPlantingTo", source.get("planned_planting_to"));
    result.put("plantedOn", source.get("planted_on"));
    result.put("expectedHarvestOn", source.get("expected_harvest_on"));
    result.put("closedOn", source.get("closed_on"));
    result.put("notes", source.get("notes"));
    result.put("version", source.get("version"));
    result.put("summary", executionRepository.summarizeCycle(number(source, "id")));
    result.put("siteAssessment", queries.rows("SELECT * FROM crop_cycle_site_assessment WHERE cycle_id=?", source.get("id"))
      .stream().findFirst().orElse(null));
    result.put("stageHistory", queries.rows("SELECT id,stage,observed_on AS \"observedOn\",notes,created_by AS \"createdBy\" FROM crop_cycle_stage_history WHERE cycle_id=? ORDER BY observed_on DESC,id DESC", source.get("id")));
    result.put("establishmentChecks", resowings.listChecks(number(source, "id")));
    result.put("plans", queries.rows("SELECT id,material_lot_id AS \"materialLotId\",planned_area_ha AS \"plannedAreaHa\",planting_system AS \"plantingSystem\",target_density_ha AS \"targetDensityHa\",target_plants AS \"targetPlants\",window_from AS \"windowFrom\",window_to AS \"windowTo\",responsible_id AS \"responsibleId\",status,task_id AS \"taskId\",version FROM planting_plan WHERE cycle_id=? ORDER BY id DESC", source.get("id")));
    return result;
  }

  private Map<String, Object> presentMaterial(Map<String, Object> source) {
    var result = new LinkedHashMap<String, Object>();
    result.put("id", source.get("id"));
    result.put("farmId", source.get("farm_id"));
    result.put("cycleId", source.get("cycle_id"));
    result.put("cropId", source.get("crop_catalog_id"));
    result.put("varietyId", source.get("variety_id"));
    result.put("materialType", source.get("material_type"));
    result.put("crop", source.get("crop"));
    result.put("variety", source.get("variety"));
    result.put("supplier", source.get("supplier"));
    result.put("sourceReference", source.get("source_reference"));
    result.put("certificationReference", source.get("certification_reference"));
    result.put("quantityReceived", source.get("quantity_received"));
    result.put("quantityAccepted", source.get("quantity_accepted"));
    result.put("quantityRejected", source.get("quantity_rejected"));
    var balance = source.containsKey("quantity_reserved")
      ? new PlantingExecutionRepository.MaterialBalance(
          Optional.ofNullable((BigDecimal) source.get("quantity_accepted")).orElse(BigDecimal.ZERO),
          number(source, "quantity_reserved"), number(source, "quantity_consumed"))
      : executionRepository.getMaterialBalance(number(source, "id"));
    result.put("quantityReserved", balance.reserved());
    result.put("quantityConsumed", balance.consumed());
    result.put("quantityRemaining", balance.remaining());
    result.put("quantityAvailable", balance.available());
    result.put("healthInspection", source.get("health_inspection"));
    result.put("status", source.get("status"));
    result.put("version", source.get("version"));
    result.put("decisionReason", source.get("decision_reason"));
    return result;
  }

  private Map<String, Object> presentPlan(Map<String, Object> source) {
    var result = new LinkedHashMap<String, Object>();
    result.put("id", source.get("id"));
    result.put("cycleId", source.get("cycle_id"));
    result.put("materialLotId", source.get("material_lot_id"));
    result.put("plannedAreaHa", source.get("planned_area_ha"));
    result.put("plantingSystem", source.get("planting_system"));
    result.put("rowSpacingM", source.get("row_spacing_m"));
    result.put("plantSpacingM", source.get("plant_spacing_m"));
    result.put("targetDensityHa", source.get("target_density_ha"));
    result.put("targetPlants", source.get("target_plants"));
    result.put("quantityReserved", source.get("reserved_plants"));
    result.put("quantityConsumed", source.get("quantity_consumed"));
    result.put("windowFrom", source.get("window_from"));
    result.put("windowTo", source.get("window_to"));
    result.put("responsibleId", source.get("responsible_id"));
    result.put("technicalBasis", source.get("technical_basis"));
    result.put("status", source.get("status"));
    result.put("taskId", source.get("task_id"));
    result.put("version", source.get("version"));
    return result;
  }

  private Map<String, Object> presentExecution(Map<String, Object> source) {
    var result = new LinkedHashMap<String, Object>();
    result.put("id", source.get("id"));
    result.put("planId", source.get("plan_id"));
    result.put("eventId", source.get("event_id"));
    result.put("cycleId", source.get("cycle_id"));
    result.put("executedOn", source.get("executed_on"));
    result.put("areaHa", source.get("area_ha"));
    result.put("plantsPlanted", source.get("plants_planted"));
    result.put("plantsRejected", source.get("plants_rejected"));
    result.put("locationDetails", source.get("location_details"));
    result.put("operatorNotes", source.get("operator_notes"));
    return result;
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Map<String, Object> list(long farmId) {
    access.require(farmId, false);
    var cycles = queries.rows("SELECT c.* FROM crop_cycle c JOIN block b ON b.id=c.block_id JOIN field f ON f.id=b.field_id WHERE f.farm_id=? ORDER BY c.id DESC", farmId)
      .stream().map(this::presentCycle).toList();
    var materials = executionRepository.listMaterials(farmId).stream().map(this::presentMaterial).toList();
    var plans = executionRepository.listPlans(farmId).stream().map(this::presentPlan).toList();
    var executions = queries.rows("SELECT e.*,p.cycle_id FROM planting_execution e JOIN planting_plan p ON p.id=e.plan_id JOIN crop_cycle c ON c.id=p.cycle_id JOIN block b ON b.id=c.block_id JOIN field f ON f.id=b.field_id WHERE f.farm_id=? ORDER BY e.executed_on DESC,e.id DESC", farmId)
      .stream().map(this::presentExecution).toList();
    return Map.of("cycles", cycles, "materialLots", materials, "plans", plans, "executions", executions,
      "resowings", resowings.list(farmId));
  }

  @Transactional
  public Map<String, Object> createCycle(CycleRequest request) {
    long farmId = access.blockFarm(request.blockId());
    access.require(farmId, false);
    if (request.plannedPlantingTo().isBefore(request.plannedPlantingFrom())) throw bad("La ventana de siembra es inválida");
    if (request.rowId() != null && access.rowFarm(request.rowId()) != farmId) throw bad("La hilera no pertenece a la finca");
    if (request.rowId() != null && !resowings.isRowInBlock(request.rowId(), request.blockId())) throw bad("La hilera no pertenece al bloque");
    var selection = catalog.resolve(farmId, request.cropId(), request.varietyId());
    Long cropId = selection == null ? null : selection.cropId();
    Long varietyId = selection == null ? null : selection.varietyId();
    String crop = selection == null ? request.crop().trim() : selection.crop();
    String variety = selection == null ? request.variety() : selection.variety();
    calendars.validateCycleWindow(farmId, cropId, varietyId, request.plannedPlantingFrom(), request.plannedPlantingTo());
    long id = queries.insert("INSERT INTO crop_cycle(block_id,row_id,crop_catalog_id,variety_id,code,crop,variety,planned_planting_from,planned_planting_to,expected_harvest_on,notes,created_by) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)", request.blockId(), request.rowId(), cropId, varietyId, request.code().trim(), crop, variety, request.plannedPlantingFrom(), request.plannedPlantingTo(), request.expectedHarvestOn(), request.notes(), access.userId());
    queries.execute("INSERT INTO crop_cycle_stage_history(cycle_id,stage,observed_on,notes,created_by) VALUES (?,?,?,?,?)", id, Stage.PLANNED.name(), request.plannedPlantingFrom(), "Ciclo creado", access.userId());
    return presentCycle(cycle(id, false, false));
  }

  @Transactional
  public Map<String, Object> createSiteAssessment(long cycleId, SiteAssessmentRequest request) {
    var cycle = cycle(cycleId, false, true);
    requireOpenCycle(cycle);
    if (queries.value("SELECT COUNT(*) FROM crop_cycle_site_assessment WHERE cycle_id=?", Integer.class, cycleId) > 0) throw conflict("El ciclo ya tiene evaluación de lote");
    if (request.soilAnalysisId() != null) {
      var analysis = row("soil_analysis", request.soilAnalysisId());
      if (number(analysis, "block_id") != number(cycle, "block_id")) throw bad("El análisis de suelo debe pertenecer al mismo bloque");
    }
    long id = queries.insert("INSERT INTO crop_cycle_site_assessment(cycle_id,previous_use,neighboring_uses,soil_analysis_id,slope,drainage,flooding_risk,wind_risk,contamination_risk,phytosanitary_risk,environmental_restrictions,evidence_notes,created_by) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)", cycleId, request.previousUse(), request.neighboringUses(), request.soilAnalysisId(), request.slope(), request.drainage(), request.floodingRisk(), request.windRisk(), request.contaminationRisk(), request.phytosanitaryRisk(), request.environmentalRestrictions(), request.evidenceNotes(), access.userId());
    return row("crop_cycle_site_assessment", id);
  }

  @Transactional
  public Map<String, Object> decideSite(long cycleId, Decision request, boolean approve) {
    var cycle = cycle(cycleId, true, true);
    requireOpenCycle(cycle);
    var assessment = queries.row("SELECT * FROM crop_cycle_site_assessment WHERE cycle_id=? FOR UPDATE", cycleId);
    if (number(assessment, "version") != request.version() || !"DRAFT".equals(assessment.get("status"))) throw conflict("La evaluación cambió o ya fue decidida");
    queries.execute("UPDATE crop_cycle_site_assessment SET status=?,version=version+1,approved_by=?,approved_at=CURRENT_TIMESTAMP,decision_reason=? WHERE id=?", approve ? "APPROVED" : "REJECTED", access.userId(), request.reason(), assessment.get("id"));
    return presentCycle(cycle(cycleId, false, false));
  }

  @Transactional
  public Map<String, Object> createMaterialLot(MaterialLotRequest request) {
    access.require(request.farmId(), false);
    var selection = catalog.resolve(request.farmId(), request.cropId(), request.varietyId());
    var material = PlantingMaterial.fromReceipt(request, selection);
    if (!material.hasKnownVariety()) {
      throw bad("Indica la variedad real del lote de material");
    }
    if (request.cycleId() != null) {
      var target = row("crop_cycle", request.cycleId());
      long farmId = access.blockFarm(number(target, "block_id"));
      if (farmId != request.farmId()) {
        throw bad("El ciclo no pertenece a la finca");
      }
      var cycle = executionRepository.lockCycleDetails(request.cycleId());
      requireOpenCycle(cycle);
      if (!material.matchesCycle(cycle)) {
        throw bad("El cultivo y la variedad del lote deben corresponder al ciclo");
      }
    }
    long id = queries.insert("INSERT INTO planting_material_lot(farm_id,cycle_id,crop_catalog_id,variety_id,material_type,crop,variety,supplier,source_reference,certification_reference,quantity_received,health_inspection,created_by) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)",
      request.farmId(), request.cycleId(), material.cropId(), material.varietyId(), request.materialType().name(),
      material.crop(), material.variety(), request.supplier().trim(), request.sourceReference().trim(),
      request.certificationReference(), request.quantityReceived(), request.healthInspection().trim(), access.userId());
    return presentMaterial(row("planting_material_lot", id));
  }

  @Transactional
  public Map<String, Object> decideMaterial(long id, MaterialDecision request) {
    var current = row("planting_material_lot", id);
    access.requireAgronomic(number(current, "farm_id"));
    if (current.get("cycle_id") != null) {
      requireOpenCycle(cycle(number(current, "cycle_id"), true, true));
    }
    var material = executionRepository.lockMaterialLot(id);
    if (number(material, "version") != request.version() || !"RECEIVED".equals(material.get("status"))) throw conflict("El lote vegetal cambió o ya fue decidido");
    BigDecimal accepted = request.quantityAccepted() == null ? BigDecimal.ZERO : request.quantityAccepted();
    BigDecimal rejected = request.quantityRejected() == null ? BigDecimal.ZERO : request.quantityRejected();
    if (accepted.add(rejected).compareTo((BigDecimal) material.get("quantity_received")) > 0) throw bad("La cantidad aceptada y rechazada supera la recibida");
    if (request.status() == MaterialStatus.ACCEPTED && accepted.signum() == 0) throw bad("Un lote aceptado debe tener cantidad aceptada");
    queries.execute("UPDATE planting_material_lot SET status=?,quantity_accepted=?,quantity_rejected=?,version=version+1,decided_by=?,decided_at=CURRENT_TIMESTAMP,decision_reason=? WHERE id=?", request.status().name(), accepted, rejected, access.userId(), request.reason(), id);
    return presentMaterial(row("planting_material_lot", id));
  }

  @Transactional
  public Map<String, Object> createPlan(PlanRequest request) {
    var cycle = cycle(request.cycleId(), true, true);
    if (Set.of("CLOSED", "CANCELED").contains(cycle.get("status"))) throw bad("No se puede planear un ciclo cerrado o cancelado");
    if (request.windowTo().isBefore(request.windowFrom())) throw bad("La ventana del plan es inválida");
    var assessment = queries.rows("SELECT status FROM crop_cycle_site_assessment WHERE cycle_id=?", request.cycleId());
    if (assessment.isEmpty() || !"APPROVED".equals(assessment.get(0).get("status"))) throw bad("Aprueba primero la evaluación del lote");
    var material = row("planting_material_lot", request.materialLotId());
    long farmId = access.blockFarm(number(cycle, "block_id"));
    if (!PlantingMaterial.canUseLot(material, farmId, cycle)) {
      throw bad("El lote vegetal debe estar aceptado, pertenecer a la finca y ser compatible con el ciclo");
    }
    if (queries.value("SELECT COUNT(*) FROM farm_membership WHERE farm_id=? AND user_id=?", Integer.class, farmId, request.responsibleId()) != 1) {
      throw bad("El responsable debe pertenecer a la finca");
    }
    Double blockArea = queries.value("SELECT area_ha FROM block WHERE id=?", Double.class, number(cycle, "block_id"));
    if (blockArea != null && request.plannedAreaHa().compareTo(BigDecimal.valueOf(blockArea)) > 0) throw bad("El área planificada supera el bloque");
    long id = queries.insert("INSERT INTO planting_plan(cycle_id,material_lot_id,planned_area_ha,planting_system,row_spacing_m,plant_spacing_m,target_density_ha,target_plants,window_from,window_to,responsible_id,technical_basis,created_by) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)", request.cycleId(), request.materialLotId(), request.plannedAreaHa(), request.plantingSystem().trim(), request.rowSpacingM(), request.plantSpacingM(), request.targetDensityHa(), request.targetPlants(), request.windowFrom(), request.windowTo(), request.responsibleId(), request.technicalBasis().trim(), access.userId());
    return row("planting_plan", id);
  }

  @Transactional
  public Map<String, Object> decidePlan(long id, Decision request, boolean approve) {
    var current = plan(id, true, true);
    if (number(current, "version") != request.version() || !"DRAFT".equals(current.get("status"))) throw conflict("El plan cambió o ya fue decidido");
    if (approve) {
      var cycle = row("crop_cycle", number(current, "cycle_id"));
      var assessment = queries.rows("SELECT status FROM crop_cycle_site_assessment WHERE cycle_id=?", current.get("cycle_id"));
      if (assessment.isEmpty() || !"APPROVED".equals(assessment.get(0).get("status"))) throw bad("Aprueba la evaluación del lote antes del plan");
      requireOpenCycle(cycle);
      long materialLotId = number(current, "material_lot_id");
      var lot = executionRepository.lockMaterialLot(materialLotId);
      if (!PlantingMaterial.canUseLot(lot, access.blockFarm(number(cycle, "block_id")), cycle)) {
        throw conflict("El lote de material no está aceptado o no es compatible con el ciclo");
      }
      var balance = executionRepository.getMaterialBalance(materialLotId);
      if (balance.available().compareTo(BigDecimal.valueOf(number(current, "target_plants"))) < 0) {
        throw conflict("El saldo libre del lote es insuficiente para reservar las plantas del plan");
      }
      executionRepository.approvePlan(id, access.userId(), request.reason());
      queries.execute("UPDATE crop_cycle SET status='PLANNED',version=version+1 WHERE id=? AND status='DRAFT'", cycle.get("id"));
    } else {
      queries.execute("UPDATE planting_plan SET status='CANCELED',version=version+1,canceled_by=?,canceled_at=CURRENT_TIMESTAMP,decision_reason=? WHERE id=?", access.userId(), request.reason(), id);
    }
    return plan(id, false, false);
  }

  @Transactional
  public Map<String, Object> createTask(long id) {
    var current = plan(id, true, true);
    if (!"APPROVED".equals(current.get("status"))) throw bad("Aprueba el plan antes de generar tareas");
    if (current.get("task_id") == null) {
      var cycle = row("crop_cycle", number(current, "cycle_id"));
      requireOpenCycle(cycle);
      var task = tasks.create(new TaskDtos.CreateRequest(access.blockFarm(number(cycle, "block_id")), null, number(cycle, "block_id"), number(current, "responsible_id"), "Siembra " + cycle.get("code"), TaskDtos.Activity.planting, JpaSql.convert(current.get("window_from"), LocalDate.class), LocalTime.of(7, 0), TaskDtos.Priority.Media, "Ejecutar plan de siembra #" + id + ". Registrar plantas sembradas, rechazadas, ubicación y evidencias."));
      queries.execute("UPDATE planting_plan SET task_id=?,version=version+1 WHERE id=?", Long.valueOf(task.id()), id);
    }
    return plan(id, false, false);
  }

  @Transactional
  public ExecutionReceipt execute(long id, ExecutionRequest request) {
    var current = plan(id, false, true);
    var cycle = row("crop_cycle", number(current, "cycle_id"));
    if (!"APPROVED".equals(current.get("status")) || current.get("task_id") == null) {
      throw bad("Se requiere un plan aprobado con tarea");
    }
    long taskId = number(current, "task_id");
    var task = queries.row("SELECT assignee_id,status FROM farm_task WHERE id=? FOR UPDATE", taskId);
    long farmId = access.blockFarm(number(cycle, "block_id"));
    if (number(task, "assignee_id") != access.userId()) {
      access.requireAgronomic(farmId);
    }
    if (request.requestId() != null) {
      var previous = executionRepository.findExecution(id, request.requestId());
      if (previous.isPresent()) {
        if (!previous.get().matches(request)) {
          throw conflict("El requestId ya se usó para otra ejecución de este plan");
        }
        return previous.get().receipt();
      }
    }
    requireOpenCycle(cycle);
    if (!Set.of("pending", "progress").contains(task.get("status"))) {
      throw bad("La tarea debe estar pendiente o en progreso");
    }
    if (request.executedOn().isBefore(JpaSql.convert(current.get("window_from"), LocalDate.class))
      || request.executedOn().isAfter(JpaSql.convert(current.get("window_to"), LocalDate.class))) {
      throw bad("La ejecución está fuera de la ventana del plan");
    }
    var progress = executionRepository.getPlanProgress(id);
    if (progress.areaHa().add(request.areaHa()).compareTo((BigDecimal) current.get("planned_area_ha")) > 0
      || progress.plantsPlanted() + request.plantsPlanted() > number(current, "target_plants")) {
      throw bad("La ejecución acumulada supera el plan");
    }
    long lotId = number(current, "material_lot_id");
    var lot = executionRepository.lockMaterialLot(lotId);
    if (!PlantingMaterial.canUseLot(lot, farmId, cycle)) {
      throw conflict("El lote de material no está aceptado o no es compatible con el ciclo");
    }
    var balance = executionRepository.getMaterialBalance(lotId);
    BigDecimal availableForPlan = balance.available().add(BigDecimal.valueOf(number(current, "reserved_plants")));
    long materialUsed = (long) request.plantsPlanted() + request.plantsRejected();
    if (availableForPlan.compareTo(BigDecimal.valueOf(materialUsed)) < 0) {
      throw conflict("El lote no tiene saldo suficiente para las plantas sembradas y rechazadas");
    }
    return executionRepository.recordExecution(id, lotId, number(cycle, "id"), number(cycle, "block_id"),
      JpaSql.convert(cycle.get("row_id"), Long.class), taskId, access.userId(), request);
  }

  private void requireOpenCycle(Map<String, Object> cycle) {
    if (Set.of("CLOSED", "CANCELED").contains(cycle.get("status"))) {
      throw conflict("El ciclo de siembra está cerrado o cancelado");
    }
  }

  @Transactional
  public Map<String, Object> establishmentCheck(long cycleId, EstablishmentCheckRequest request) {
    var cycle = cycle(cycleId, false, true);
    requireOpenCycle(cycle);
    Long cycleRowId = JpaSql.convert(cycle.get("row_id"), Long.class);
    Long rowId = request.rowId() != null ? request.rowId() : cycleRowId;
    if (rowId != null && (!resowings.isRowInBlock(rowId, number(cycle, "block_id"))
      || (cycleRowId != null && !cycleRowId.equals(rowId)))) {
      throw bad("El surco del control debe pertenecer al bloque y coincidir con el surco del ciclo");
    }
    if ((long) request.survivingPlants() + request.deadPlants() > request.plantsChecked()) {
      throw bad("Supervivientes y muertas no pueden superar el conteo");
    }
    long id = resowings.saveCheck(cycleId, rowId, request, access.userId());
    var result = new LinkedHashMap<>(row("planting_establishment_check", id));
    result.put("rowId", rowId);
    return result;
  }

  @Transactional
  public Map<String, Object> observeStage(long cycleId, StageRequest request) {
    boolean isClosure = request.stage() == Stage.CLOSED;
    var cycle = cycle(cycleId, isClosure, true);
    if (isClosure) {
      // The caller's role may have changed while waiting for the cycle lock.
      access.requireAgronomic(access.blockFarm(number(cycle, "block_id")));
    }
    if ("CLOSED".equals(cycle.get("status"))) {
      LocalDate closedOn = JpaSql.convert(cycle.get("closed_on"), LocalDate.class);
      if (isClosure && request.observedOn().equals(closedOn)
        && executionRepository.matchesClosure(cycleId, request, access.userId())) {
        return presentCycle(cycle);
      }
      if (closedOn != null && request.observedOn().isBefore(closedOn)) {
        executionRepository.recordStage(cycleId, request, access.userId());
        return presentCycle(cycle);
      }
    }
    requireOpenCycle(cycle);
    executionRepository.recordStage(cycleId, request, access.userId());
    LocalDate plantedOn = JpaSql.convert(cycle.get("planted_on"), LocalDate.class);
    boolean precedesPlanting = plantedOn != null && request.observedOn().isBefore(plantedOn);
    boolean closesBeforeExecution = isClosure
      && executionRepository.hasLaterExecution(cycleId, request.observedOn());
    if (!precedesPlanting && !closesBeforeExecution && !executionRepository.hasLaterObservation(cycleId, request.observedOn())) {
      String status = switch (request.stage()) {
        case CLOSED -> "CLOSED";
        case PLANNED -> "PLANNED";
        default -> "ACTIVE";
      };
      executionRepository.updateObservedStage(cycleId, request, status);
      if (isClosure) {
        executionRepository.releaseCycleReservations(cycleId);
        executionRepository.closePlanTasks(cycleId);
        resowings.cancelScheduled(cycleId);
      }
    }
    return presentCycle(cycle(cycleId, false, false));
  }
}
