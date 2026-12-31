package com.yourco.agro.planting;

import com.yourco.agro.auth.FarmAccess;
import com.yourco.agro.farm.FarmBusinessDate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.text.NumberFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.yourco.agro.planting.CycleTimelineDtos.*;

/** Gathers what the records of a cycle already state about its changes and decisions. It stores nothing. */
@Service
public class CycleTimelineService {
  private static final DateTimeFormatter DATE_LABEL = DateTimeFormatter.ofPattern("dd/MM/yyyy");

  private final FarmAccess access;
  private final CropCycleRepository cycles;
  private final CropCycleSiteAssessmentRepository assessments;
  private final CropCycleStageHistoryRepository stages;
  private final PlantingMaterialLotRepository materialLots;
  private final PlantingPlanRepository plans;
  private final PlantingExecutionRepository executions;
  private final PlantingEstablishmentCheckRepository checks;
  private final ResowingRepository resowings;
  private final PlantingTaskRepository farmTasks;
  private final PreparationTaskRepository preparations;

  CycleTimelineService(FarmAccess access, CropCycleRepository cycles, CropCycleSiteAssessmentRepository assessments,
                       CropCycleStageHistoryRepository stages, PlantingMaterialLotRepository materialLots,
                       PlantingPlanRepository plans, PlantingExecutionRepository executions,
                       PlantingEstablishmentCheckRepository checks, ResowingRepository resowings,
                       PlantingTaskRepository farmTasks, PreparationTaskRepository preparations) {
    this.access = access;
    this.cycles = cycles;
    this.assessments = assessments;
    this.stages = stages;
    this.materialLots = materialLots;
    this.plans = plans;
    this.executions = executions;
    this.checks = checks;
    this.resowings = resowings;
    this.farmTasks = farmTasks;
    this.preparations = preparations;
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public List<TimelineEntry> findTimeline(long cycleId) {
    long blockId = cycles.findBlockId(cycleId).orElseThrow(this::notFound);
    access.require(access.blockFarm(blockId), false);
    var cycle = cycles.findById(cycleId).orElseThrow(this::notFound);
    var cyclePlans = plans.findByCycleIdInOrderByIdDesc(List.of(cycleId));
    var cycleResowings = resowings.findCycleResowings(cycleId);

    var records = new ArrayList<TimelineRecord>();
    records.add(new TimelineRecord(EntryType.CYCLE_CREATED, cycle.getId(), null, cycle.getCreatedAt(), cycle.getCreatedBy(),
      null, "Ventana prevista: " + date(cycle.getPlannedPlantingFrom()) + " a " + date(cycle.getPlannedPlantingTo()), cycle.getNotes(),
      cycle.getCreatedAt()));
    assessments.findByCycleId(cycleId).ifPresent(assessment -> addAssessment(records, assessment));
    addMaterial(records, cycleId, cyclePlans, cycleResowings);
    addPlans(records, cyclePlans);
    addTasks(records, cycleId, cyclePlans);
    addFieldWork(records, cycleId);
    cycleResowings.forEach(resowing -> addResowing(records, resowing));

    var names = farmTasks.findPersonNames(records.stream().map(TimelineRecord::actorId).filter(Objects::nonNull).distinct().toList())
      .stream().collect(Collectors.toMap(PlantingTaskRepository.PersonName::userId, PlantingTaskRepository.PersonName::name));
    records.sort(Comparator.comparing(TimelineRecord::position));
    Collections.reverse(records);
    return records.stream().map(entry -> entry.toEntry(names.get(entry.actorId()))).toList();
  }

  private void addAssessment(List<TimelineRecord> records, CropCycleSiteAssessment source) {
    records.add(new TimelineRecord(EntryType.SITE_ASSESSED, source.getId(), null, source.getCreatedAt(), source.getCreatedBy(),
      null, "Uso anterior: " + source.getPreviousUse() + " · Drenaje: " + source.getDrainage()
      + " · Inundación: " + source.getFloodingRisk(), source.getEvidenceNotes(), source.getCreatedAt()));
    if (!"DRAFT".equals(source.getStatus())) {
      var type = "APPROVED".equals(source.getStatus()) ? EntryType.SITE_APPROVED : EntryType.SITE_REJECTED;
      records.add(new TimelineRecord(type, source.getId(), null, source.getApprovedAt(), source.getApprovedBy(),
        null, null, source.getDecisionReason(), decisionPosition(source.getApprovedAt(), source.getCreatedAt())));
    }
  }

  // A cycle also uses farm lots that were received without naming it.
  private void addMaterial(List<TimelineRecord> records, long cycleId, List<PlantingPlan> cyclePlans,
                           List<PlantingResowing> cycleResowings) {
    var usedLotIds = Stream.concat(cyclePlans.stream().map(PlantingPlan::getMaterialLotId),
      cycleResowings.stream().map(PlantingResowing::getMaterialLotId)).collect(Collectors.toSet());
    for (var lot : materialLots.findCycleLots(cycleId, usedLotIds)) {
      String label = "Lote #" + lot.getId() + " · " + lot.getSupplier() + " · ";
      records.add(new TimelineRecord(EntryType.MATERIAL_RECEIVED, lot.getId(), null, lot.getCreatedAt(), lot.getCreatedBy(),
        null, label + "Recibido: " + number(lot.getQuantityReceived()), lot.getHealthInspection(), lot.getCreatedAt()));
      if (!"RECEIVED".equals(lot.getStatus())) {
        var type = "ACCEPTED".equals(lot.getStatus()) ? EntryType.MATERIAL_ACCEPTED : EntryType.MATERIAL_REJECTED;
        records.add(new TimelineRecord(type, lot.getId(), null, lot.getDecidedAt(), lot.getDecidedBy(), null,
          label + "Aceptado: " + number(lot.getQuantityAccepted()) + " · Rechazado: " + number(lot.getQuantityRejected()),
          lot.getDecisionReason(), decisionPosition(lot.getDecidedAt(), lot.getCreatedAt())));
      }
    }
  }

  private void addPlans(List<TimelineRecord> records, List<PlantingPlan> cyclePlans) {
    for (var plan : cyclePlans) {
      String label = "Plan #" + plan.getId();
      records.add(new TimelineRecord(EntryType.PLAN_CREATED, plan.getId(), null, plan.getCreatedAt(), plan.getCreatedBy(), null,
        label + " · " + number(plan.getPlannedAreaHa()) + " ha · " + number(plan.getTargetPlants()) + " plantas · Ventana: "
          + date(plan.getWindowFrom()) + " a " + date(plan.getWindowTo()), plan.getTechnicalBasis(), plan.getCreatedAt()));
      if ("APPROVED".equals(plan.getStatus())) {
        records.add(new TimelineRecord(EntryType.PLAN_APPROVED, plan.getId(), null, plan.getApprovedAt(), plan.getApprovedBy(),
          null, label, plan.getDecisionReason(), decisionPosition(plan.getApprovedAt(), plan.getCreatedAt())));
      } else if ("CANCELED".equals(plan.getStatus())) {
        records.add(new TimelineRecord(EntryType.PLAN_CANCELED, plan.getId(), null, plan.getCanceledAt(), plan.getCanceledBy(),
          null, label, plan.getDecisionReason(), decisionPosition(plan.getCanceledAt(), plan.getCreatedAt())));
      }
    }
  }

  private void addTasks(List<TimelineRecord> records, long cycleId, List<PlantingPlan> cyclePlans) {
    var taskIds = Stream.concat(cyclePlans.stream().map(PlantingPlan::getTaskId).filter(Objects::nonNull),
      preparations.findTaskId(cycleId).stream()).toList();
    for (var task : farmTasks.findByIdIn(taskIds)) {
      records.add(new TimelineRecord(EntryType.TASK_CREATED, task.getId(), null, task.getCreatedAt(), task.getCreatedByUserId(),
        null, "Tarea #" + task.getId() + " · " + task.getTitle() + " · Programada: " + date(task.getScheduledDate()), null,
        task.getCreatedAt()));
    }
  }

  private void addFieldWork(List<TimelineRecord> records, long cycleId) {
    for (var execution : executions.findCycleExecutions(cycleId)) {
      records.add(new TimelineRecord(EntryType.PLANTING_EXECUTED, execution.getId(), execution.getExecutedOn(),
        execution.getCreatedAt(), execution.getCreatedBy(), null, "Plan #" + execution.getPlanId() + " · "
        + number(execution.getAreaHa()) + " ha · Sembradas: " + number(execution.getPlantsPlanted()) + " · Rechazadas: "
        + number(execution.getPlantsRejected()), execution.getOperatorNotes(), execution.getCreatedAt()));
    }
    for (var check : checks.findByCycleIdInOrderByCheckedOnDescIdDesc(List.of(cycleId))) {
      records.add(new TimelineRecord(EntryType.ESTABLISHMENT_CHECKED, check.getId(), check.getCheckedOn(),
        check.getCreatedAt(), check.getCreatedBy(), null, "Revisadas: " + number(check.getPlantsChecked()) + " · Vivas: "
        + number(check.getSurvivingPlants()) + " · Muertas: " + number(check.getDeadPlants()), check.getNotes(),
        check.getCreatedAt()));
    }
    for (var stage : stages.findByCycleIdInOrderByObservedOnDescIdDesc(List.of(cycleId))) {
      if (stage.getStage().equals("PLANNED") && PlantingService.CYCLE_CREATED_NOTE.equals(stage.getNotes())) {
        continue;
      }
      records.add(new TimelineRecord(EntryType.STAGE_OBSERVED, stage.getId(), stage.getObservedOn(), stage.getCreatedAt(),
        stage.getCreatedBy(), PlantingDtos.Stage.valueOf(stage.getStage()), null, stage.getNotes(), stage.getCreatedAt()));
    }
  }

  // Executing and verifying a resowing keep a field date but not the moment they were saved.
  // They are placed at the end of that date, never before the step they follow.
  private void addResowing(List<TimelineRecord> records, PlantingResowing source) {
    String label = "Resiembra #" + source.getId() + " · ";
    Instant scheduledAt = source.getCreatedAt();
    records.add(new TimelineRecord(EntryType.RESOWING_SCHEDULED, source.getId(), null, scheduledAt, source.getCreatedBy(), null,
      label + "Previstas: " + number(source.getPlannedPlants()) + " plantas del lote #" + source.getMaterialLotId(), null,
      scheduledAt));
    if ("CANCELED".equals(source.getStatus())) {
      records.add(new TimelineRecord(EntryType.RESOWING_CANCELED, source.getId(), null, null, null, null,
        label + "Cancelada por el cierre del ciclo", null, scheduledAt));
    }
    if (source.getExecutedOn() != null) {
      Instant executedAt = latest(scheduledAt, endOf(source.getExecutedOn()));
      records.add(new TimelineRecord(EntryType.RESOWING_EXECUTED, source.getId(), source.getExecutedOn(), null,
        source.getExecutedBy(), null, label + "Resembradas: " + number(source.getReplantedPlants()), null, executedAt));
      if (source.getVerifiedOn() != null) {
        records.add(new TimelineRecord(EntryType.RESOWING_VERIFIED, source.getId(), source.getVerifiedOn(), null,
          source.getVerifiedBy(), null, label + "Prendidas: " + number(source.getEstablishedPlants()), null,
          latest(executedAt, endOf(source.getVerifiedOn()))));
      }
    }
  }

  // Creation is stamped by the application and decisions by the database, whose clocks can differ slightly.
  private static Instant decisionPosition(Instant decidedAt, Instant createdAt) {
    return decidedAt == null ? createdAt : latest(createdAt, decidedAt);
  }

  private static Instant latest(Instant first, Instant second) {
    return first.isAfter(second) ? first : second;
  }

  private static Instant endOf(LocalDate date) {
    return FarmBusinessDate.startOf(date.plusDays(1)).minusMillis(1);
  }

  private static String date(LocalDate value) {
    return value == null ? "sin fecha" : value.format(DATE_LABEL);
  }

  private static String number(Number value) {
    var format = NumberFormat.getInstance(Locale.forLanguageTag("es-CO"));
    format.setMaximumFractionDigits(6);
    return format.format(value == null ? 0 : value);
  }

  private ResponseStatusException notFound() {
    return new ResponseStatusException(HttpStatus.NOT_FOUND, "Registro no encontrado");
  }

  /** The position orders the entry. It is internal because it can be an estimate. */
  private record TimelineRecord(EntryType type, Long recordId, LocalDate occurredOn, Instant recordedAt, Long actorId,
                                PlantingDtos.Stage stage, String detail, String notes, Instant position) {
    TimelineEntry toEntry(String actorName) {
      return new TimelineEntry(type, recordId, occurredOn, recordedAt, actorId, actorName, stage, detail, notes);
    }
  }
}
