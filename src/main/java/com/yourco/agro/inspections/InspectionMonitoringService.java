package com.yourco.agro.inspections;

import com.yourco.agro.auth.FarmAccess;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;

import static com.yourco.agro.inspections.InspectionMonitoringDtos.*;

@Service
public class InspectionMonitoringService {
  private final PhytosanitaryMonitoringPlanRepository plans;
  private final PhytosanitaryMonitoringAlertRepository alerts;
  private final PhytosanitaryProblemRepository problems;
  private final FarmAccess access;

  public InspectionMonitoringService(PhytosanitaryMonitoringPlanRepository plans,
                                     PhytosanitaryMonitoringAlertRepository alerts,
                                     PhytosanitaryProblemRepository problems, FarmAccess access) {
    this.plans = plans;
    this.alerts = alerts;
    this.problems = problems;
    this.access = access;
  }

  public List<Plan> plans(long farmId) {
    access.require(farmId, false);
    var today = LocalDate.now(ZoneOffset.UTC);
    return plans.findFarmViews(farmId).stream().map(view -> plan(view, today)).toList();
  }

  @Transactional
  public Plan createPlan(CreatePlanRequest request) {
    access.requireAgronomic(request.farmId());
    Long actualFarm = access.blockFarm(request.blockId());
    access.requireAgronomic(actualFarm);
    if (!Objects.equals(request.farmId(), actualFarm)) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El bloque debe pertenecer a la finca seleccionada");
    }
    String problem = InspectionService.normalizeCode(request.problemCode());
    requireActiveProblem(problem);
    checkRange(request.startDate(), request.incidenceThresholdPercent());
    var plan = new PhytosanitaryMonitoringPlan();
    plan.setBlockId(request.blockId());
    plan.setProblemCode(problem);
    plan.setStartDate(request.startDate());
    plan.setIntervalDays(request.intervalDays());
    plan.setIncidenceThresholdPercent(request.incidenceThresholdPercent());
    long id;
    try {
      id = plans.saveAndFlush(plan).getId();
    } catch (DataIntegrityViolationException exception) {
      if (exception.getCause() instanceof ConstraintViolationException constraint && "23505".equals(constraint.getSQLState())) {
        throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe un plan para este bloque y problema");
      }
      throw exception;
    }
    return findPlan(id);
  }

  @Transactional
  public Plan updatePlan(long id, UpdatePlanRequest request) {
    var plan = findPlan(id);
    access.requireAgronomic(plan.farmId());
    checkRange(request.startDate(), request.incidenceThresholdPercent());
    int changed = plans.updateSchedule(id, request.version(), request.startDate(), request.intervalDays(),
      request.incidenceThresholdPercent());
    requirePlanChanged(changed);
    return findPlan(id);
  }

  @Transactional
  public Plan setPlanActive(long id, SetPlanActiveRequest request) {
    var plan = findPlan(id);
    access.requireAgronomic(plan.farmId());
    if (request.active()) requireActiveProblem(plan.problemCode());
    int changed = plans.updateActive(id, request.version(), request.active());
    requirePlanChanged(changed);
    return findPlan(id);
  }

  public List<Alert> alerts(long farmId) {
    access.require(farmId, false);
    return alerts.findFarmAlerts(farmId).stream().map(PhytosanitaryMonitoringAlertRepository.AlertView::toAlert).toList();
  }

  @Transactional
  public Alert reviewAlert(long id, ReviewAlertRequest request) {
    var alert = findAlert(id);
    access.requireAgronomic(alert.farmId());
    int changed = alerts.review(id, request.version(), request.reviewNotes().trim(), Instant.now(), access.userId());
    if (changed == 0) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, "La alerta ya fue revisada o su versión cambió");
    }
    return findAlert(id);
  }

  @EventListener
  void recordThresholdAlert(InspectionService.Recorded event) {
    var inspection = event.inspection();
    alerts.recordThresholdAlerts(inspection.id(), inspection.incidencePercent(), inspection.blockId(),
      inspection.problemCode(), inspection.inspectedAt().atZone(ZoneOffset.UTC).toLocalDate());
  }

  private Plan findPlan(long id) {
    var today = LocalDate.now(ZoneOffset.UTC);
    return plans.findView(id).map(view -> plan(view, today))
      .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Plan de monitoreo no encontrado"));
  }

  private Alert findAlert(long id) {
    return alerts.findAlert(id).map(PhytosanitaryMonitoringAlertRepository.AlertView::toAlert)
      .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Alerta de monitoreo no encontrada"));
  }

  private void requireActiveProblem(String code) {
    if (!problems.existsByCodeAndActiveTrue(code)) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Problema sanitario desconocido o inactivo");
    }
  }

  private static void checkRange(LocalDate start, Double threshold) {
    if (start.getYear() < 1 || start.getYear() > 9999 || (threshold != null && !Double.isFinite(threshold))) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La fecha de inicio o el umbral no son válidos");
    }
  }

  private static void requirePlanChanged(int changed) {
    if (changed == 0) throw new ResponseStatusException(HttpStatus.CONFLICT, "El plan cambió; actualiza antes de editar");
  }

  private static Plan plan(PhytosanitaryMonitoringPlanRepository.PlanView view, LocalDate today) {
    var start = view.startDate();
    int interval = view.intervalDays();
    var inspectedAt = view.lastInspectedAt();
    var lastInspectionDate = inspectedAt == null ? null : inspectedAt.atZone(ZoneOffset.UTC).toLocalDate();
    if (lastInspectionDate != null && lastInspectionDate.isBefore(start)) lastInspectionDate = null;
    var lastInspectionId = lastInspectionDate == null ? null : view.lastInspectionId();
    boolean active = Boolean.TRUE.equals(view.active());
    LocalDate nextDue = null;
    if (active && Boolean.TRUE.equals(view.problemActive())) {
      long completedWindows = lastInspectionDate == null ? 0 : ChronoUnit.DAYS.between(start, lastInspectionDate) / interval + 1;
      nextDue = start.plusDays(completedWindows * interval);
    }
    return new Plan(view.id(), view.farmId(), view.blockId(), view.problemCode(), start, interval,
      view.incidenceThresholdPercent(), active, view.version(), nextDue, lastInspectionId, lastInspectionDate,
      nextDue != null && nextDue.isBefore(today));
  }
}
