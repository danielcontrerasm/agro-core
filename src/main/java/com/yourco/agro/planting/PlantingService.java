package com.yourco.agro.planting;

import com.yourco.agro.auth.FarmAccess;
import com.yourco.agro.auth.FarmMembershipRepository;
import com.yourco.agro.catalog.CropCatalogService;
import com.yourco.agro.events.entity.EventType;
import com.yourco.agro.events.entity.FieldEvent;
import com.yourco.agro.farm.FarmBusinessDate;
import com.yourco.agro.tasks.TaskDtos;
import com.yourco.agro.tasks.TaskService;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.data.domain.Limit;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

import static com.yourco.agro.planting.PlantingDtos.*;

@Service
public class PlantingService {
  // Marks the stage row written with the cycle, so its history does not show the creation twice.
  static final String CYCLE_CREATED_NOTE = "Ciclo creado";
  private static final String NOT_FOUND = "Registro no encontrado";

  private final FarmAccess access;
  private final CropCatalogService catalog;
  private final PlantingCalendarService calendars;
  private final TaskService tasks;
  private final CropCycleRepository cycles;
  private final CropCycleSiteAssessmentRepository assessments;
  private final CropCycleStageHistoryRepository stages;
  private final PlantingMaterialLotRepository materialLots;
  private final PlantingPlanRepository plans;
  private final PlantingExecutionRepository executions;
  private final PlantingEstablishmentCheckRepository checks;
  private final ResowingRepository resowings;
  private final PlantingTaskRepository farmTasks;
  private final PlantingSiteRepository sites;
  private final PlantingRowRepository rows;
  private final PlantingFieldEventRepository fieldEvents;
  private final FarmMembershipRepository memberships;

  public PlantingService(FarmAccess access, CropCatalogService catalog, PlantingCalendarService calendars,
                         TaskService tasks, CropCycleRepository cycles, CropCycleSiteAssessmentRepository assessments,
                         CropCycleStageHistoryRepository stages, PlantingMaterialLotRepository materialLots,
                         PlantingPlanRepository plans, PlantingExecutionRepository executions,
                         PlantingEstablishmentCheckRepository checks, ResowingRepository resowings,
                         PlantingTaskRepository farmTasks, PlantingSiteRepository sites, PlantingRowRepository rows,
                         PlantingFieldEventRepository fieldEvents, FarmMembershipRepository memberships) {
    this.access = access;
    this.catalog = catalog;
    this.calendars = calendars;
    this.tasks = tasks;
    this.cycles = cycles;
    this.assessments = assessments;
    this.stages = stages;
    this.materialLots = materialLots;
    this.plans = plans;
    this.executions = executions;
    this.checks = checks;
    this.resowings = resowings;
    this.farmTasks = farmTasks;
    this.sites = sites;
    this.rows = rows;
    this.fieldEvents = fieldEvents;
    this.memberships = memberships;
  }

  private ResponseStatusException bad(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, message); }
  private ResponseStatusException conflict(String message) { return new ResponseStatusException(HttpStatus.CONFLICT, message); }
  private ResponseStatusException notFound() { return new ResponseStatusException(HttpStatus.NOT_FOUND, NOT_FOUND); }

  private CropCycle cycle(long id, boolean manage, boolean lock) {
    // Authorize from a scalar read so the entity is first loaded, current, under its lock.
    long blockId = cycles.findBlockId(id).orElseThrow(this::notFound);
    long farmId = access.blockFarm(blockId);
    if (manage) access.requireAgronomic(farmId); else access.require(farmId, false);
    if (lock) {
      return cycles.lockCycle(id).orElseThrow();
    }
    return cycles.findById(id).orElseThrow(this::notFound);
  }

  private PlantingPlan plan(long id, boolean manage, boolean lock) {
    var scope = plans.findScope(id).orElseThrow(this::notFound);
    long farmId = access.blockFarm(scope.blockId());
    if (manage) access.requireAgronomic(farmId); else access.require(farmId, false);
    if (lock) {
      // Closing a cycle releases its plans' reservations. Acquire locks in the same order.
      cycles.lockCycleId(scope.cycleId());
      return plans.lockPlan(id).orElseThrow();
    }
    return plans.findById(id).orElseThrow(this::notFound);
  }

  private CropCycle requireCycle(long id) {
    return cycles.findById(id).orElseThrow(this::notFound);
  }

  private PlantingMaterialLotRepository.MaterialBalance requireBalance(long materialLotId) {
    return materialLots.findBalance(materialLotId).orElseThrow(() -> new EmptyResultDataAccessException(1)).toBalance();
  }

  private Map<String, Object> presentCycle(CropCycle source) {
    return presentCycles(List.of(source)).get(0);
  }

  private List<Map<String, Object>> presentCycles(List<CropCycle> sources) {
    var ids = sources.stream().map(CropCycle::getId).toList();
    var totals = plans.summarizeCycles(ids).stream()
      .collect(Collectors.toMap(PlantingPlanRepository.CycleTotals::cycleId, Function.identity()));
    var assessmentByCycle = assessments.findByCycleIdIn(ids).stream()
      .collect(Collectors.toMap(CropCycleSiteAssessment::getCycleId, Function.identity()));
    var stagesByCycle = stages.findByCycleIdInOrderByObservedOnDescIdDesc(ids).stream()
      .collect(Collectors.groupingBy(CropCycleStageHistory::getCycleId));
    var checksByCycle = checks.findByCycleIdInOrderByCheckedOnDescIdDesc(ids).stream()
      .collect(Collectors.groupingBy(PlantingEstablishmentCheck::getCycleId));
    var plansByCycle = plans.findByCycleIdInOrderByIdDesc(ids).stream()
      .collect(Collectors.groupingBy(PlantingPlan::getCycleId));
    return sources.stream().map(source -> {
      Long id = source.getId();
      return presentCycle(source, totals.get(id), assessmentByCycle.get(id), stagesByCycle.getOrDefault(id, List.of()),
        checksByCycle.getOrDefault(id, List.of()), plansByCycle.getOrDefault(id, List.of()));
    }).toList();
  }

  // The stage history and the checks come newest first.
  private Map<String, Object> presentCycle(CropCycle source, PlantingPlanRepository.CycleTotals totals,
                                           CropCycleSiteAssessment assessment, List<CropCycleStageHistory> stageHistory,
                                           List<PlantingEstablishmentCheck> establishmentChecks,
                                           List<PlantingPlan> cyclePlans) {
    var result = new LinkedHashMap<String, Object>();
    result.put("id", source.getId());
    result.put("blockId", source.getBlockId());
    result.put("rowId", source.getRowId());
    result.put("cropId", source.getCropCatalogId());
    result.put("varietyId", source.getVarietyId());
    result.put("code", source.getCode());
    result.put("crop", source.getCrop());
    result.put("variety", source.getVariety());
    result.put("status", source.getStatus());
    result.put("currentStage", source.getCurrentStage());
    result.put("plannedPlantingFrom", source.getPlannedPlantingFrom());
    result.put("plannedPlantingTo", source.getPlannedPlantingTo());
    result.put("plantedOn", source.getPlantedOn());
    result.put("expectedHarvestOn", source.getExpectedHarvestOn());
    result.put("closedOn", source.getClosedOn());
    result.put("notes", source.getNotes());
    result.put("version", source.getVersion());
    result.put("summary", summarizeCycle(totals, establishmentChecks.stream().findFirst().orElse(null)));
    result.put("siteAssessment", assessment == null ? null : assessmentColumns(assessment));
    result.put("stageHistory", stageHistory.stream().map(this::presentStage).toList());
    result.put("establishmentChecks", establishmentChecks.stream().map(this::presentCheck).toList());
    result.put("plans", cyclePlans.stream().map(this::presentCyclePlan).toList());
    return result;
  }

  // Keys keep the lowercase SQL aliases that clients of the cycle list already read.
  private Map<String, Object> presentStage(CropCycleStageHistory source) {
    var result = new LinkedHashMap<String, Object>();
    result.put("id", source.getId());
    result.put("stage", source.getStage());
    result.put("observedon", source.getObservedOn());
    result.put("notes", source.getNotes());
    result.put("createdby", source.getCreatedBy());
    return result;
  }

  private Map<String, Object> presentCyclePlan(PlantingPlan source) {
    var result = new LinkedHashMap<String, Object>();
    result.put("id", source.getId());
    result.put("materiallotid", source.getMaterialLotId());
    result.put("plannedareaha", source.getPlannedAreaHa());
    result.put("plantingsystem", source.getPlantingSystem());
    result.put("targetdensityha", source.getTargetDensityHa());
    result.put("targetplants", source.getTargetPlants());
    result.put("windowfrom", source.getWindowFrom());
    result.put("windowto", source.getWindowTo());
    result.put("responsibleid", source.getResponsibleId());
    result.put("status", source.getStatus());
    result.put("taskid", source.getTaskId());
    result.put("version", source.getVersion());
    return result;
  }

  private Map<String, Object> presentCheck(PlantingEstablishmentCheck source) {
    var check = new LinkedHashMap<String, Object>();
    check.put("id", source.getId());
    check.put("rowId", source.getRowId());
    check.put("checkedOn", source.getCheckedOn());
    check.put("plantsChecked", source.getPlantsChecked());
    check.put("survivingPlants", source.getSurvivingPlants());
    check.put("deadPlants", source.getDeadPlants());
    check.put("replacedPlants", source.getReplacedPlants());
    check.put("createdBy", source.getCreatedBy());
    check.put("uniformity", source.getUniformity());
    check.put("causes", source.getCauses());
    check.put("notes", source.getNotes());
    // Older clients read these fields by their lowercase SQL aliases.
    for (String key : List.of("checkedOn", "plantsChecked", "survivingPlants", "deadPlants", "replacedPlants", "createdBy")) {
      check.put(key.toLowerCase(Locale.ROOT), check.get(key));
    }
    return check;
  }

  private CycleSummary summarizeCycle(PlantingPlanRepository.CycleTotals totals, PlantingEstablishmentCheck latestCheck) {
    BigDecimal planned = totals == null ? BigDecimal.ZERO : Objects.requireNonNullElse(totals.plannedAreaHa(), BigDecimal.ZERO);
    BigDecimal executed = totals == null ? BigDecimal.ZERO : Objects.requireNonNullElse(totals.executedAreaHa(), BigDecimal.ZERO);
    long target = totals == null ? 0 : Objects.requireNonNullElse(totals.targetPlants(), 0L);
    long planted = totals == null ? 0 : Objects.requireNonNullElse(totals.plantsPlanted(), 0L);
    long rejected = totals == null ? 0 : Objects.requireNonNullElse(totals.plantsRejected(), 0L);
    return new CycleSummary(planned, executed, planned.subtract(executed), target, planted, rejected, target - planted,
      totals == null ? null : totals.firstExecutionOn(), totals == null ? null : totals.lastExecutionOn(),
      latestCheck == null ? null : latestCheck.getCheckedOn(),
      latestCheck == null ? null : latestCheck.getPlantsChecked(),
      latestCheck == null ? null : latestCheck.getSurvivingPlants());
  }

  private Map<String, Object> presentMaterial(PlantingMaterialLot source,
                                              PlantingMaterialLotRepository.MaterialBalance balance) {
    var result = new LinkedHashMap<String, Object>();
    result.put("id", source.getId());
    result.put("farmId", source.getFarmId());
    result.put("cycleId", source.getCycleId());
    result.put("cropId", source.getCropCatalogId());
    result.put("varietyId", source.getVarietyId());
    result.put("materialType", source.getMaterialType());
    result.put("crop", source.getCrop());
    result.put("variety", source.getVariety());
    result.put("supplier", source.getSupplier());
    result.put("sourceReference", source.getSourceReference());
    result.put("certificationReference", source.getCertificationReference());
    result.put("quantityReceived", source.getQuantityReceived());
    result.put("quantityAccepted", source.getQuantityAccepted());
    result.put("quantityRejected", source.getQuantityRejected());
    result.put("quantityReserved", balance.reserved());
    result.put("quantityConsumed", balance.consumed());
    result.put("quantityRemaining", balance.remaining());
    result.put("quantityAvailable", balance.available());
    result.put("healthInspection", source.getHealthInspection());
    result.put("status", source.getStatus());
    result.put("version", source.getVersion());
    result.put("decisionReason", source.getDecisionReason());
    return result;
  }

  private Map<String, Object> presentMaterial(PlantingMaterialLot source) {
    return presentMaterial(source, requireBalance(source.getId()));
  }

  private Map<String, Object> presentPlan(PlantingPlan source, Long quantityConsumed) {
    var result = new LinkedHashMap<String, Object>();
    result.put("id", source.getId());
    result.put("cycleId", source.getCycleId());
    result.put("materialLotId", source.getMaterialLotId());
    result.put("plannedAreaHa", source.getPlannedAreaHa());
    result.put("plantingSystem", source.getPlantingSystem());
    result.put("rowSpacingM", source.getRowSpacingM());
    result.put("plantSpacingM", source.getPlantSpacingM());
    result.put("targetDensityHa", source.getTargetDensityHa());
    result.put("targetPlants", source.getTargetPlants());
    result.put("quantityReserved", source.getReservedPlants());
    result.put("quantityConsumed", quantityConsumed);
    result.put("windowFrom", source.getWindowFrom());
    result.put("windowTo", source.getWindowTo());
    result.put("responsibleId", source.getResponsibleId());
    result.put("technicalBasis", source.getTechnicalBasis());
    result.put("status", source.getStatus());
    result.put("taskId", source.getTaskId());
    result.put("version", source.getVersion());
    return result;
  }

  private Map<String, Object> presentExecution(PlantingExecution source, Long cycleId) {
    var result = new LinkedHashMap<String, Object>();
    result.put("id", source.getId());
    result.put("planId", source.getPlanId());
    result.put("eventId", source.getEventId());
    result.put("cycleId", cycleId);
    result.put("executedOn", source.getExecutedOn());
    result.put("areaHa", source.getAreaHa());
    result.put("plantsPlanted", source.getPlantsPlanted());
    result.put("plantsRejected", source.getPlantsRejected());
    result.put("locationDetails", source.getLocationDetails());
    result.put("operatorNotes", source.getOperatorNotes());
    return result;
  }

  // The next three keep the full row, keyed by column name, that these endpoints have always returned.
  private Map<String, Object> assessmentColumns(CropCycleSiteAssessment source) {
    var columns = new LinkedHashMap<String, Object>();
    columns.put("id", source.getId());
    columns.put("cycle_id", source.getCycleId());
    columns.put("previous_use", source.getPreviousUse());
    columns.put("neighboring_uses", source.getNeighboringUses());
    columns.put("soil_analysis_id", source.getSoilAnalysisId());
    columns.put("slope", source.getSlope());
    columns.put("drainage", source.getDrainage());
    columns.put("flooding_risk", source.getFloodingRisk());
    columns.put("wind_risk", source.getWindRisk());
    columns.put("contamination_risk", source.getContaminationRisk());
    columns.put("phytosanitary_risk", source.getPhytosanitaryRisk());
    columns.put("environmental_restrictions", source.getEnvironmentalRestrictions());
    columns.put("evidence_notes", source.getEvidenceNotes());
    columns.put("status", source.getStatus());
    columns.put("version", source.getVersion());
    columns.put("created_by", source.getCreatedBy());
    columns.put("approved_by", source.getApprovedBy());
    columns.put("approved_at", source.getApprovedAt());
    columns.put("decision_reason", source.getDecisionReason());
    columns.put("created_at", source.getCreatedAt());
    return columns;
  }

  private Map<String, Object> planColumns(PlantingPlan source) {
    var columns = new LinkedHashMap<String, Object>();
    columns.put("id", source.getId());
    columns.put("cycle_id", source.getCycleId());
    columns.put("material_lot_id", source.getMaterialLotId());
    columns.put("planned_area_ha", source.getPlannedAreaHa());
    columns.put("planting_system", source.getPlantingSystem());
    columns.put("row_spacing_m", source.getRowSpacingM());
    columns.put("plant_spacing_m", source.getPlantSpacingM());
    columns.put("target_density_ha", source.getTargetDensityHa());
    columns.put("target_plants", source.getTargetPlants());
    columns.put("window_from", source.getWindowFrom());
    columns.put("window_to", source.getWindowTo());
    columns.put("responsible_id", source.getResponsibleId());
    columns.put("technical_basis", source.getTechnicalBasis());
    columns.put("status", source.getStatus());
    columns.put("version", source.getVersion());
    columns.put("task_id", source.getTaskId());
    columns.put("created_by", source.getCreatedBy());
    columns.put("approved_by", source.getApprovedBy());
    columns.put("approved_at", source.getApprovedAt());
    columns.put("decision_reason", source.getDecisionReason());
    columns.put("canceled_by", source.getCanceledBy());
    columns.put("canceled_at", source.getCanceledAt());
    columns.put("created_at", source.getCreatedAt());
    columns.put("reserved_plants", source.getReservedPlants());
    return columns;
  }

  private Map<String, Object> checkColumns(PlantingEstablishmentCheck source) {
    var columns = new LinkedHashMap<String, Object>();
    columns.put("id", source.getId());
    columns.put("cycle_id", source.getCycleId());
    columns.put("checked_on", source.getCheckedOn());
    columns.put("plants_checked", source.getPlantsChecked());
    columns.put("surviving_plants", source.getSurvivingPlants());
    columns.put("dead_plants", source.getDeadPlants());
    columns.put("replaced_plants", source.getReplacedPlants());
    columns.put("uniformity", source.getUniformity());
    columns.put("causes", source.getCauses());
    columns.put("notes", source.getNotes());
    columns.put("created_by", source.getCreatedBy());
    columns.put("created_at", source.getCreatedAt());
    columns.put("row_id", source.getRowId());
    return columns;
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Map<String, Object> list(long farmId) {
    access.require(farmId, false);
    var cycleViews = presentCycles(cycles.findFarmCycles(farmId));
    var materials = materialLots.findFarmLots(farmId).stream()
      .map(entry -> presentMaterial(entry.lot(), entry.balance())).toList();
    var planViews = plans.findFarmPlans(farmId).stream()
      .map(entry -> presentPlan(entry.plan(), entry.quantityConsumed())).toList();
    var executionViews = executions.findFarmExecutions(farmId).stream()
      .map(entry -> presentExecution(entry.execution(), entry.cycleId())).toList();
    var resowingViews = resowings.findFarmResowings(farmId).stream().map(ResowingRepository.ResowingView::toResowing).toList();
    return Map.of("cycles", cycleViews, "materialLots", materials, "plans", planViews, "executions", executionViews,
      "resowings", resowingViews);
  }

  @Transactional
  public Map<String, Object> createCycle(CycleRequest request) {
    long farmId = access.blockFarm(request.blockId());
    access.require(farmId, false);
    if (request.plannedPlantingTo().isBefore(request.plannedPlantingFrom())) throw bad("La ventana de siembra es inválida");
    if (request.expectedHarvestOn() != null && request.expectedHarvestOn().isBefore(request.plannedPlantingFrom())) {
      throw bad("La fecha estimada de cosecha debe ser igual o posterior al inicio de la siembra");
    }
    if (request.rowId() != null && access.rowFarm(request.rowId()) != farmId) throw bad("La hilera no pertenece a la finca");
    if (request.rowId() != null && !rows.isRowInBlock(request.rowId(), request.blockId())) throw bad("La hilera no pertenece al bloque");
    var selection = catalog.resolve(farmId, request.cropId(), request.varietyId());
    Long cropId = selection == null ? null : selection.cropId();
    Long varietyId = selection == null ? null : selection.varietyId();
    String crop = selection == null ? request.crop().trim() : selection.crop();
    String variety = selection == null ? request.variety() : selection.variety();
    calendars.validateCycleWindow(farmId, cropId, varietyId, request.plannedPlantingFrom(), request.plannedPlantingTo());
    var cycle = new CropCycle();
    cycle.setBlockId(request.blockId());
    cycle.setRowId(request.rowId());
    cycle.setCropCatalogId(cropId);
    cycle.setVarietyId(varietyId);
    cycle.setCode(request.code().trim());
    cycle.setCrop(crop);
    cycle.setVariety(variety);
    cycle.setPlannedPlantingFrom(request.plannedPlantingFrom());
    cycle.setPlannedPlantingTo(request.plannedPlantingTo());
    cycle.setExpectedHarvestOn(request.expectedHarvestOn());
    cycle.setNotes(request.notes());
    cycle.setCreatedBy(access.userId());
    long id = cycles.insertAndReload(cycle).getId();
    recordStage(id, Stage.PLANNED, request.plannedPlantingFrom(), CYCLE_CREATED_NOTE);
    return presentCycle(cycle(id, false, false));
  }

  @Transactional
  public Map<String, Object> createSiteAssessment(long cycleId, SiteAssessmentRequest request) {
    var cycle = cycle(cycleId, false, true);
    requireOpenCycle(cycle);
    if (assessments.existsByCycleId(cycleId)) throw conflict("El ciclo ya tiene evaluación de lote");
    if (request.soilAnalysisId() != null) {
      long analysisBlockId = sites.findSoilAnalysisBlockId(request.soilAnalysisId()).orElseThrow(this::notFound);
      if (analysisBlockId != cycle.getBlockId()) throw bad("El análisis de suelo debe pertenecer al mismo bloque");
    }
    var assessment = new CropCycleSiteAssessment();
    assessment.setCycleId(cycleId);
    assessment.setPreviousUse(request.previousUse());
    assessment.setNeighboringUses(request.neighboringUses());
    assessment.setSoilAnalysisId(request.soilAnalysisId());
    assessment.setSlope(request.slope());
    assessment.setDrainage(request.drainage());
    assessment.setFloodingRisk(request.floodingRisk());
    assessment.setWindRisk(request.windRisk());
    assessment.setContaminationRisk(request.contaminationRisk());
    assessment.setPhytosanitaryRisk(request.phytosanitaryRisk());
    assessment.setEnvironmentalRestrictions(request.environmentalRestrictions());
    assessment.setEvidenceNotes(request.evidenceNotes());
    assessment.setCreatedBy(access.userId());
    return assessmentColumns(assessments.insertAndReload(assessment));
  }

  @Transactional
  public Map<String, Object> decideSite(long cycleId, Decision request, boolean approve) {
    var cycle = cycle(cycleId, true, true);
    requireOpenCycle(cycle);
    var assessment = assessments.lockByCycleId(cycleId).orElseThrow(() -> new EmptyResultDataAccessException(1));
    if (!assessment.getVersion().equals(request.version()) || !"DRAFT".equals(assessment.getStatus())) throw conflict("La evaluación cambió o ya fue decidida");
    assessments.decide(assessment.getId(), approve ? "APPROVED" : "REJECTED", access.userId(), request.reason());
    return presentCycle(cycle(cycleId, false, false));
  }

  @Transactional
  public Map<String, Object> createMaterialLot(MaterialLotRequest request) {
    access.require(request.farmId(), false);
    var selection = request.cycleId() == null
      ? catalog.resolve(request.farmId(), request.cropId(), request.varietyId())
      : catalog.resolveForOpenCycle(request.farmId(), request.cropId(), request.varietyId());
    var material = PlantingMaterial.fromReceipt(request, selection);
    if (!material.hasKnownVariety()) {
      throw bad("Indica la variedad real del lote de material");
    }
    if (request.cycleId() != null) {
      long blockId = cycles.findBlockId(request.cycleId()).orElseThrow(this::notFound);
      long farmId = access.blockFarm(blockId);
      if (farmId != request.farmId()) {
        throw bad("El ciclo no pertenece a la finca");
      }
      var cycle = cycles.lockCycle(request.cycleId()).orElseThrow();
      requireOpenCycle(cycle);
      if (!material.matchesCycle(cycle)) {
        throw bad("El cultivo y la variedad del lote deben corresponder al ciclo");
      }
    }
    var lot = new PlantingMaterialLot();
    lot.setFarmId(request.farmId());
    lot.setCycleId(request.cycleId());
    lot.setCropCatalogId(material.cropId());
    lot.setVarietyId(material.varietyId());
    lot.setMaterialType(request.materialType().name());
    lot.setCrop(material.crop());
    lot.setVariety(material.variety());
    lot.setSupplier(request.supplier().trim());
    lot.setSourceReference(request.sourceReference().trim());
    lot.setCertificationReference(request.certificationReference());
    lot.setQuantityReceived(request.quantityReceived());
    lot.setHealthInspection(request.healthInspection().trim());
    lot.setCreatedBy(access.userId());
    return presentMaterial(materialLots.insertAndReload(lot));
  }

  @Transactional
  public Map<String, Object> decideMaterial(long id, MaterialDecision request) {
    var current = materialLots.findScope(id).orElseThrow(this::notFound);
    access.requireAgronomic(current.farmId());
    if (current.cycleId() != null) {
      requireOpenCycle(cycle(current.cycleId(), true, true));
    }
    var material = materialLots.lockLot(id).orElseThrow();
    if (!material.getVersion().equals(request.version()) || !"RECEIVED".equals(material.getStatus())) throw conflict("El lote vegetal cambió o ya fue decidido");
    BigDecimal accepted = request.quantityAccepted() == null ? BigDecimal.ZERO : request.quantityAccepted();
    BigDecimal rejected = request.quantityRejected() == null ? BigDecimal.ZERO : request.quantityRejected();
    if (accepted.add(rejected).compareTo(material.getQuantityReceived()) > 0) throw bad("La cantidad aceptada y rechazada supera la recibida");
    if (request.status() == MaterialStatus.ACCEPTED && accepted.signum() == 0) throw bad("Un lote aceptado debe tener cantidad aceptada");
    materialLots.decide(id, request.status().name(), accepted, rejected, access.userId(), request.reason());
    return presentMaterial(materialLots.findById(id).orElseThrow(this::notFound));
  }

  @Transactional
  public Map<String, Object> createPlan(PlanRequest request) {
    var cycle = cycle(request.cycleId(), true, true);
    if (Set.of("CLOSED", "CANCELED").contains(cycle.getStatus())) throw bad("No se puede planear un ciclo cerrado o cancelado");
    if (request.windowTo().isBefore(request.windowFrom())) throw bad("La ventana del plan es inválida");
    if (!isSiteApproved(request.cycleId())) throw bad("Aprueba primero la evaluación del lote");
    var material = materialLots.findById(request.materialLotId()).orElseThrow(this::notFound);
    long farmId = access.blockFarm(cycle.getBlockId());
    if (!PlantingMaterial.canUseLot(material, farmId, cycle)) {
      throw bad("El lote vegetal debe estar aceptado, pertenecer a la finca y ser compatible con el ciclo");
    }
    if (memberships.findRole(farmId, request.responsibleId()).isEmpty()) {
      throw bad("El responsable debe pertenecer a la finca");
    }
    Double blockArea = sites.findAreaHa(cycle.getBlockId()).orElse(null);
    if (blockArea != null && request.plannedAreaHa().compareTo(BigDecimal.valueOf(blockArea)) > 0) throw bad("El área planificada supera el bloque");
    var plan = new PlantingPlan();
    plan.setCycleId(request.cycleId());
    plan.setMaterialLotId(request.materialLotId());
    plan.setPlannedAreaHa(request.plannedAreaHa());
    plan.setPlantingSystem(request.plantingSystem().trim());
    plan.setRowSpacingM(request.rowSpacingM());
    plan.setPlantSpacingM(request.plantSpacingM());
    plan.setTargetDensityHa(request.targetDensityHa());
    plan.setTargetPlants(request.targetPlants());
    plan.setWindowFrom(request.windowFrom());
    plan.setWindowTo(request.windowTo());
    plan.setResponsibleId(request.responsibleId());
    plan.setTechnicalBasis(request.technicalBasis().trim());
    plan.setCreatedBy(access.userId());
    return planColumns(plans.insertAndReload(plan));
  }

  private boolean isSiteApproved(long cycleId) {
    return assessments.findStatus(cycleId).filter("APPROVED"::equals).isPresent();
  }

  @Transactional
  public Map<String, Object> decidePlan(long id, Decision request, boolean approve) {
    var current = plan(id, true, true);
    if (!current.getVersion().equals(request.version()) || !"DRAFT".equals(current.getStatus())) throw conflict("El plan cambió o ya fue decidido");
    if (approve) {
      var cycle = requireCycle(current.getCycleId());
      if (!isSiteApproved(current.getCycleId())) throw bad("Aprueba la evaluación del lote antes del plan");
      requireOpenCycle(cycle);
      long materialLotId = current.getMaterialLotId();
      var lot = materialLots.lockLot(materialLotId).orElseThrow();
      if (!PlantingMaterial.canUseLot(lot, access.blockFarm(cycle.getBlockId()), cycle)) {
        throw conflict("El lote de material no está aceptado o no es compatible con el ciclo");
      }
      var balance = requireBalance(materialLotId);
      if (balance.available().compareTo(BigDecimal.valueOf(current.getTargetPlants())) < 0) {
        throw conflict("El saldo libre del lote es insuficiente para reservar las plantas del plan");
      }
      plans.approve(id, access.userId(), request.reason());
      cycles.markPlanned(cycle.getId());
    } else {
      plans.cancel(id, access.userId(), request.reason());
    }
    return planColumns(plan(id, false, false));
  }

  @Transactional
  public Map<String, Object> createTask(long id) {
    var current = plan(id, true, true);
    if (!"APPROVED".equals(current.getStatus())) throw bad("Aprueba el plan antes de generar tareas");
    if (current.getTaskId() == null) {
      var cycle = requireCycle(current.getCycleId());
      requireOpenCycle(cycle);
      var task = tasks.create(new TaskDtos.CreateRequest(access.blockFarm(cycle.getBlockId()), null, cycle.getBlockId(), current.getResponsibleId(), "Siembra " + cycle.getCode(), TaskDtos.Activity.planting, current.getWindowFrom(), LocalTime.of(7, 0), TaskDtos.Priority.Media, "Ejecutar plan de siembra #" + id + ". Registrar plantas sembradas, rechazadas, ubicación y evidencias."));
      plans.linkTask(id, Long.valueOf(task.id()));
    }
    return planColumns(plan(id, false, false));
  }

  @Transactional
  public ExecutionReceipt execute(long id, ExecutionRequest request) {
    var current = plan(id, false, true);
    var cycle = requireCycle(current.getCycleId());
    if (!"APPROVED".equals(current.getStatus()) || current.getTaskId() == null) {
      throw bad("Se requiere un plan aprobado con tarea");
    }
    long taskId = current.getTaskId();
    var task = farmTasks.lockAssignment(taskId).orElseThrow(() -> new EmptyResultDataAccessException(1));
    long farmId = access.blockFarm(cycle.getBlockId());
    if (task.assigneeId() != access.userId().longValue()) {
      access.requireAgronomic(farmId);
    }
    if (request.requestId() != null) {
      var previous = executions.findExecution(id, request.requestId());
      if (previous.isPresent()) {
        if (!previous.get().matches(request)) {
          throw conflict("El requestId ya se usó para otra ejecución de este plan");
        }
        return previous.get().receipt();
      }
    }
    requireOpenCycle(cycle);
    if (!Set.of("pending", "progress").contains(task.status())) {
      throw bad("La tarea debe estar pendiente o en progreso");
    }
    if (request.executedOn().isBefore(current.getWindowFrom()) || request.executedOn().isAfter(current.getWindowTo())) {
      throw bad("La ejecución está fuera de la ventana del plan");
    }
    var progress = plans.findProgress(id).orElseThrow(() -> new EmptyResultDataAccessException(1));
    if (progress.areaHa().add(request.areaHa()).compareTo(current.getPlannedAreaHa()) > 0
      || progress.plantsPlanted() + request.plantsPlanted() > current.getTargetPlants()) {
      throw bad("La ejecución acumulada supera el plan");
    }
    long lotId = current.getMaterialLotId();
    var lot = materialLots.lockLot(lotId).orElseThrow();
    if (!PlantingMaterial.canUseLot(lot, farmId, cycle)) {
      throw conflict("El lote de material no está aceptado o no es compatible con el ciclo");
    }
    var balance = requireBalance(lotId);
    BigDecimal availableForPlan = balance.available().add(BigDecimal.valueOf(current.getReservedPlants()));
    long materialUsed = (long) request.plantsPlanted() + request.plantsRejected();
    if (availableForPlan.compareTo(BigDecimal.valueOf(materialUsed)) < 0) {
      throw conflict("El lote no tiene saldo suficiente para las plantas sembradas y rechazadas");
    }
    return recordExecution(current, cycle, taskId, request);
  }

  private ExecutionReceipt recordExecution(PlantingPlan plan, CropCycle cycle, long taskId, ExecutionRequest request) {
    long planId = plan.getId();
    var event = new FieldEvent();
    event.setEventType(EventType.HANDLING_EVENT);
    // The workday starts at local midnight of the server, as the event timestamp always has.
    event.setOccurredAt(request.executedOn().atStartOfDay(ZoneId.systemDefault()).toInstant());
    event.setCreatedByUserId(access.userId());
    event.setBlock(sites.getReferenceById(cycle.getBlockId()));
    event.setRow(cycle.getRowId() == null ? null : rows.getReferenceById(cycle.getRowId()));
    event.setNotes("Siembra · plan #" + planId + " · " + request.plantsPlanted() + " plantas");
    long eventId = fieldEvents.saveAndFlush(event).getId();

    var execution = new PlantingExecution();
    execution.setPlanId(planId);
    execution.setEventId(eventId);
    execution.setMaterialLotId(plan.getMaterialLotId());
    execution.setRequestId(request.requestId());
    execution.setExecutedOn(request.executedOn());
    execution.setAreaHa(request.areaHa());
    execution.setPlantsPlanted(request.plantsPlanted());
    execution.setPlantsRejected(request.plantsRejected());
    execution.setLocationDetails(request.locationDetails());
    execution.setOperatorNotes(request.operatorNotes());
    execution.setCreatedBy(access.userId());
    long executionId = executions.saveAndFlush(execution).getId();

    plans.consumeReservation(planId, (long) request.plantsPlanted() + request.plantsRejected());
    cycles.recordPlanting(cycle.getId(), request.executedOn());
    farmTasks.startPendingTask(taskId);
    return new ExecutionReceipt(executionId, planId, eventId, request.executedOn(), request.areaHa().setScale(6), request.plantsPlanted());
  }

  private void requireOpenCycle(CropCycle cycle) {
    if (Set.of("CLOSED", "CANCELED").contains(cycle.getStatus())) {
      throw conflict("El ciclo de siembra está cerrado o cancelado");
    }
  }

  @Transactional
  public Map<String, Object> establishmentCheck(long cycleId, EstablishmentCheckRequest request) {
    var cycle = cycle(cycleId, false, true);
    requireOpenCycle(cycle);
    Long cycleRowId = cycle.getRowId();
    Long rowId = request.rowId() != null ? request.rowId() : cycleRowId;
    if (rowId != null && (!rows.isRowInBlock(rowId, cycle.getBlockId())
      || (cycleRowId != null && !cycleRowId.equals(rowId)))) {
      throw bad("El surco del control debe pertenecer al bloque y coincidir con el surco del ciclo");
    }
    if (cycle.getPlantedOn() != null && request.checkedOn().isBefore(cycle.getPlantedOn())) {
      throw bad("La fecha del control debe ser igual o posterior a la primera jornada de siembra");
    }
    if ((long) request.survivingPlants() + request.deadPlants() > request.plantsChecked()) {
      throw bad("Supervivientes y muertas no pueden superar el conteo");
    }
    var check = new PlantingEstablishmentCheck();
    check.setCycleId(cycleId);
    check.setRowId(rowId);
    check.setCheckedOn(request.checkedOn());
    check.setPlantsChecked(request.plantsChecked());
    check.setSurvivingPlants(request.survivingPlants());
    check.setDeadPlants(request.deadPlants());
    check.setReplacedPlants(request.replacedPlants());
    check.setUniformity(request.uniformity());
    check.setCauses(request.causes());
    check.setNotes(request.notes());
    check.setCreatedBy(access.userId());
    var result = checkColumns(checks.insertAndReload(check));
    result.put("rowId", rowId);
    return result;
  }

  @Transactional
  public Map<String, Object> observeStage(long cycleId, StageRequest request) {
    boolean isClosure = request.stage() == Stage.CLOSED;
    var cycle = cycle(cycleId, isClosure, true);
    if (isClosure) {
      // The caller's role may have changed while waiting for the cycle lock.
      access.requireAgronomic(access.blockFarm(cycle.getBlockId()));
    }
    if ("CLOSED".equals(cycle.getStatus())) {
      LocalDate closedOn = cycle.getClosedOn();
      if (isClosure && request.observedOn().equals(closedOn) && matchesClosure(cycleId, request)) {
        return presentCycle(cycle);
      }
      if (closedOn != null && request.observedOn().isBefore(closedOn)) {
        recordStage(cycleId, request.stage(), request.observedOn(), request.notes());
        return presentCycle(cycle);
      }
    }
    requireOpenCycle(cycle);
    recordStage(cycleId, request.stage(), request.observedOn(), request.notes());
    LocalDate plantedOn = cycle.getPlantedOn();
    boolean precedesPlanting = plantedOn != null && request.observedOn().isBefore(plantedOn);
    boolean closesBeforeExecution = isClosure && stages.hasLaterFieldWork(cycleId, request.observedOn());
    if (!precedesPlanting && !closesBeforeExecution && !stages.hasLaterObservation(cycleId, request.observedOn(), FarmBusinessDate.today())) {
      String status = switch (request.stage()) {
        case CLOSED -> "CLOSED";
        case PLANNED -> "PLANNED";
        default -> "ACTIVE";
      };
      LocalDate closedOn = isClosure ? request.observedOn() : null;
      cycles.updateObservedStage(cycleId, request.stage().name(), status, closedOn);
      if (isClosure) {
        plans.releaseCycleReservations(cycleId);
        farmTasks.closePlanTasks(cycleId);
        farmTasks.closePreparationTask(cycleId);
        farmTasks.blockScheduledResowingTasks(cycleId);
        resowings.cancelScheduled(cycleId);
      }
    }
    return presentCycle(cycle(cycleId, false, false));
  }

  private boolean matchesClosure(long cycleId, StageRequest request) {
    // Older cycles can have ambiguous closures. Only replay a uniquely identified decision.
    var closures = stages.findClosures(cycleId, request.observedOn(), Limit.of(2));
    if (closures.size() != 1) {
      return false;
    }
    var closure = closures.get(0);
    return closure.createdBy().equals(access.userId()) && Objects.equals(closure.notes(), request.notes());
  }

  private void recordStage(long cycleId, Stage stage, LocalDate observedOn, String notes) {
    var history = new CropCycleStageHistory();
    history.setCycleId(cycleId);
    history.setStage(stage.name());
    history.setObservedOn(observedOn);
    history.setNotes(notes);
    history.setCreatedBy(access.userId());
    stages.saveAndFlush(history);
  }
}
