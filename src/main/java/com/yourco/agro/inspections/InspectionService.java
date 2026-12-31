package com.yourco.agro.inspections;

import com.yourco.agro.auth.FarmAccess;
import com.yourco.agro.farm.FarmBusinessDate;
import com.yourco.agro.finances.FinanceDtos.Category;
import com.yourco.agro.finances.FinanceService;
import com.yourco.agro.inspections.PhytosanitaryInspectionRepository.HealthVisit;
import com.yourco.agro.inventory.InventoryDtos.ApplicationConsumption;
import com.yourco.agro.inventory.InventoryService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class InspectionService {
  private static final Instant EARLIEST_VISIT = FarmBusinessDate.startOf(LocalDate.of(1, 1, 1));

  private final PhytosanitaryInspectionRepository inspections;
  private final PhytosanitaryProblemRepository problems;
  private final InspectionTreatmentRepository treatments;
  private final InspectionEvidenceRepository evidence;
  private final FarmAccess access;
  private final ApplicationEventPublisher events;
  private final InspectionReviewRepository reviews;
  private final InventoryService inventory;
  private final FinanceService finance;

  public InspectionService(PhytosanitaryInspectionRepository inspections, PhytosanitaryProblemRepository problems,
                           InspectionTreatmentRepository treatments, InspectionEvidenceRepository evidence,
                           FarmAccess access, ApplicationEventPublisher events, InventoryService inventory,
                           FinanceService finance, InspectionReviewRepository reviews) {
    this.inspections = inspections;
    this.problems = problems;
    this.treatments = treatments;
    this.evidence = evidence;
    this.access = access;
    this.events = events;
    this.inventory = inventory;
    this.reviews = reviews;
    this.finance = finance;
  }

  record Recorded(InspectionDtos.Inspection inspection) {}
  record VisitChanged(long inspectionId) {}
  record ProblemChanged(String code) {}

  public List<InspectionDtos.Problem> problems(Long farmId, boolean includeInactive) {
    if (farmId == null) throw badRequest("La finca es obligatoria");
    access.require(farmId, false);
    var catalog = includeInactive
      ? problems.findAllByOrderByActiveDescNameAscCodeAsc()
      : problems.findByActiveTrueOrderByNameAscCodeAsc();
    return catalog.stream().map(InspectionService::problem).toList();
  }

  @Transactional
  public InspectionDtos.Problem createProblem(InspectionDtos.CreateProblemRequest request) {
    access.requireAgronomic(request.farmId());
    String code = normalizeCode(request.code());
    String category = normalizeCategory(request.category());
    if (problems.existsById(code)) {
      throw conflict("Ya existe una plaga o enfermedad con ese código");
    }
    var problem = new PhytosanitaryProblem();
    problem.setCode(code);
    problem.setName(request.name().trim());
    problem.setCategory(category);
    problem.setActive(true);
    problems.saveAndFlush(problem);
    return problem(code);
  }

  @Transactional
  public InspectionDtos.Problem updateProblem(String code, InspectionDtos.UpdateProblemRequest request) {
    access.requireAgronomic(request.farmId());
    String normalized = normalizeCode(code);
    String category = normalizeCategory(request.category());
    if (!problems.existsById(normalized)) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Problema sanitario no encontrado");
    }
    problems.update(normalized, request.name().trim(), category, request.active());
    events.publishEvent(new ProblemChanged(normalized));
    return problem(normalized);
  }

  @Transactional
  public InspectionDtos.Problem deactivateProblem(String code, long farmId) {
    access.requireAgronomic(farmId);
    String normalized = normalizeCode(code);
    if (problems.deactivate(normalized) == 0) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Problema sanitario no encontrado");
    }
    events.publishEvent(new ProblemChanged(normalized));
    return problem(normalized);
  }

  private InspectionDtos.Problem problem(String code) {
    return problems.findById(code).map(InspectionService::problem)
      .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Problema sanitario no encontrado"));
  }

  private static InspectionDtos.Problem problem(PhytosanitaryProblem problem) {
    return new InspectionDtos.Problem(problem.getCode(), problem.getName(), problem.getCategory(),
      Boolean.TRUE.equals(problem.getActive()));
  }

  @Transactional
  public InspectionDtos.Inspection create(InspectionDtos.CreateRequest request) {
    access.require(access.blockFarm(request.blockId()), false);
    String problemCode = normalizeCode(request.problemCode());
    if (request.rowId() != null) {
      access.require(access.rowFarm(request.rowId()), false);
      if (!request.blockId().equals(inspections.findRowBlockId(request.rowId()).orElse(null))) {
        throw badRequest("El surco debe pertenecer al bloque seleccionado");
      }
    }
    if (request.inspectedAt().isBefore(EARLIEST_VISIT) || request.nextVisit().getYear() > 9999) {
      throw badRequest("Las fechas de la inspección y de la próxima visita deben estar entre los años 1 y 9999");
    }
    if (request.affectedPlants() > request.inspectedPlants()) throw badRequest("Las plantas afectadas no pueden superar las inspeccionadas");
    if (request.affectedAreaHa() == null || request.affectedAreaHa() < 0) throw badRequest("El área afectada no puede ser negativa");
    if (request.affectedPlants() == 0 && request.affectedAreaHa() != 0) throw badRequest("Sin plantas afectadas el área afectada debe ser cero");
    var blockArea = inspections.findBlockAreaHa(request.blockId()).orElse(null);
    if (blockArea != null && request.affectedAreaHa() > blockArea) throw badRequest("El área afectada no puede superar el área del bloque");
    if (request.affectedPlants() == 0 && request.severityPercent() != 0) throw badRequest("Sin plantas afectadas la severidad debe ser cero");
    if (request.nextVisit().isBefore(FarmBusinessDate.from(request.inspectedAt()))) throw badRequest("La próxima visita no puede ser anterior a la inspección");
    if (!problems.existsByCodeAndActiveTrue(problemCode)) throw badRequest("Problema sanitario desconocido o inactivo");
    if (request.parentInspectionId() != null) {
      var parent = writable(request.parentInspectionId());
      if (!parent.blockId().equals(request.blockId()) || !Objects.equals(parent.rowId(), request.rowId())
        || !parent.problemCode().equals(problemCode) || request.inspectedAt().isBefore(parent.inspectedAt())) {
        throw badRequest("El seguimiento debe corresponder al mismo problema y ubicación, con fecha posterior");
      }
    }
    var recorded = new PhytosanitaryInspection();
    recorded.setBlockId(request.blockId());
    recorded.setRowId(request.rowId());
    recorded.setProblemCode(problemCode);
    recorded.setInspectedAt(request.inspectedAt());
    recorded.setInspectedPlants(request.inspectedPlants());
    recorded.setAffectedPlants(request.affectedPlants());
    recorded.setAffectedAreaHa(request.affectedAreaHa());
    recorded.setSymptoms(request.symptoms());
    recorded.setSeverityPercent(request.severityPercent());
    recorded.setSeverityMethod(request.severityMethod());
    recorded.setNextVisit(request.nextVisit());
    recorded.setCreatedByUserId(access.userId());
    recorded.setParentInspectionId(request.parentInspectionId());
    long id = inspections.saveAndFlush(recorded).getId();
    var inspection = get(id);
    events.publishEvent(new Recorded(inspection));
    return inspection;
  }

  public InspectionDtos.Inspection get(Long id) {
    var inspection = inspections.findView(id).map(PhytosanitaryInspectionRepository.InspectionView::toInspection)
      .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Inspección no encontrada"));
    access.require(inspection.farmId(), false);
    return inspection;
  }

  public List<InspectionDtos.Inspection> list(Long farmId, Long blockId, String problemCode, Instant from, Instant to) {
    if (farmId != null) access.require(farmId, false);
    if (blockId != null) access.require(access.blockFarm(blockId), false);
    if (from != null && to != null && from.isAfter(to)) throw badRequest("El rango de fechas no es válido");
    var farmIds = farmId == null ? access.farmIds() : List.of(farmId);
    return farmIds.stream()
      .flatMap(id -> inspections.findFarmViews(id, blockId, problemCode, from, to).stream())
      .map(PhytosanitaryInspectionRepository.InspectionView::toInspection)
      .sorted(Comparator.comparing(InspectionDtos.Inspection::inspectedAt).reversed()).toList();
  }

  @Transactional
  public InspectionDtos.Inspection review(Long id, InspectionDtos.ReviewRequest request) {
    var inspection = writable(id);
    access.requireAgronomic(inspection.farmId());
    if (inspection.affectedPlants() == 0 && request.assessmentStatus() == InspectionDtos.AssessmentStatus.CONFIRMED) throw badRequest("No se puede confirmar una afectación sin plantas afectadas");
    if (!reviews.updateAssessment(id, request, access.userId(), Instant.now())) {
      throw conflict("La inspección cambió; actualiza antes de revisar");
    }
    reviews.appendCurrentAssessment(id);
    events.publishEvent(new VisitChanged(id));
    return get(id);
  }

  @Transactional(readOnly = true)
  public List<InspectionDtos.Review> findReviewHistory(long inspectionId) {
    get(inspectionId);
    return reviews.findHistory(inspectionId);
  }

  /** The health status of each block. The caller must have checked access to the blocks. */
  public Map<Long, String> healthStatuses(Collection<Long> blockIds, LocalDate today) {
    var visitsByBlock = inspections.findHealthVisits(blockIds).stream().collect(Collectors.groupingBy(HealthVisit::blockId));
    var statuses = new HashMap<Long, String>();
    for (Long blockId : blockIds) {
      statuses.put(blockId, healthStatus(visitsByBlock.getOrDefault(blockId, List.of()), today));
    }
    return statuses;
  }

  private static String healthStatus(List<HealthVisit> visits, LocalDate today) {
    var focusByInspection = new HashMap<Long, Long>();
    var latestByFocus = new HashMap<Long, HealthVisit>();
    // Visits come oldest first. A follow-up is recorded at or after its parent, and for equal instants
    // the later insert has the higher ID.
    for (var visit : visits) {
      Long focusId = focusByInspection.getOrDefault(visit.parentInspectionId(), visit.id());
      focusByInspection.put(visit.id(), focusId);
      if (visit.canceledAt() == null) {
        latestByFocus.put(focusId, visit);
      }
    }
    Instant cutoff = FarmBusinessDate.startOf(today.minusDays(30));
    boolean hasRecentInspection = false;
    boolean hasStaleFinding = false;
    for (var visit : latestByFocus.values()) {
      boolean isRecent = !visit.inspectedAt().isBefore(cutoff) && !visit.nextVisit().isBefore(today);
      boolean hasFinding = !Boolean.TRUE.equals(visit.resolved()) && visit.affectedPlants() > 0
        && !InspectionDtos.AssessmentStatus.DISCARDED.name().equals(visit.assessmentStatus());
      if (isRecent && hasFinding) {
        return "ACTIVE_FINDINGS";
      }
      hasRecentInspection |= isRecent;
      hasStaleFinding |= !isRecent && hasFinding;
    }
    return hasRecentInspection && !hasStaleFinding ? "NO_ACTIVE_FINDINGS" : "NO_RECENT_INSPECTION";
  }

  private static ResponseStatusException badRequest(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, message); }

  private ResponseStatusException conflict(String message) { return new ResponseStatusException(HttpStatus.CONFLICT, message); }

  static String normalizeCode(String value) {
    String normalized = value.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "_");
    if (normalized.isBlank() || normalized.length() > 40) throw badRequest("El código no es válido");
    return normalized;
  }

  private String normalizeCategory(String value) {
    String normalized = value.trim().toUpperCase(Locale.ROOT);
    if (!Set.of("DISEASE", "PEST").contains(normalized)) throw badRequest("La categoría debe ser DISEASE o PEST");
    return normalized;
  }

  InspectionDtos.Inspection lockedInspection(Long id) {
    get(id);
    inspections.lockInspection(id);
    return get(id);
  }

  void requireWritable(InspectionDtos.Inspection inspection) {
    if (inspection.canceledAt() != null) throw new ResponseStatusException(HttpStatus.CONFLICT, "La inspección está anulada");
  }

  InspectionDtos.Inspection writable(Long id) {
    var inspection = lockedInspection(id);
    requireWritable(inspection);
    return inspection;
  }

  @Transactional
  public InspectionDtos.Inspection cancel(Long id, InspectionDtos.CancelRequest request) {
    var inspection = writable(id);
    access.requireAgronomic(inspection.farmId());
    int changed = inspections.cancel(id, request.version(), Instant.now(), access.userId(), request.reason().trim());
    if (changed == 0) throw new ResponseStatusException(HttpStatus.CONFLICT, "La inspección cambió; actualiza antes de anular");
    events.publishEvent(new VisitChanged(id));
    return get(id);
  }

  public List<InspectionDtos.Treatment> treatments(Long id) {
    get(id);
    return treatments.findViews(id).stream().map(InspectionTreatmentRepository.TreatmentView::toTreatment).toList();
  }

  @Transactional
  public InspectionDtos.Treatment addTreatment(Long id, InspectionDtos.TreatmentRequest request) {
    var inspection = lockedInspection(id);
    var previous = replayedTreatment(id, request, null);
    return previous != null ? previous : createTreatment(inspection, request, null, null);
  }

  InspectionDtos.Treatment replayedTreatment(long inspectionId, InspectionDtos.TreatmentRequest request, Long followupId) {
    if (request.operationId() == null) return null;
    var result = treatments.findOperationView(inspectionId, request.operationId());
    if (result.isEmpty()) return null;
    var view = result.get();
    var saved = view.toTreatment();
    if (!Objects.equals(view.followupId(), followupId) || saved.createdByUserId() != access.userId().longValue()
        || !saved.occurredAt().equals(request.occurredAt().truncatedTo(ChronoUnit.MICROS))
        || !saved.description().equals(request.description().strip()) || !Objects.equals(saved.inventoryLotId(), request.inventoryLotId())
        || !sameQuantity(saved.quantity(), request.quantity()) || hasText(request.product()) || hasText(request.unit())) {
      throw conflict("El identificador de operación ya corresponde a otro tratamiento");
    }
    return saved;
  }

  InspectionDtos.Treatment createTreatment(InspectionDtos.Inspection inspection, InspectionDtos.TreatmentRequest request,
                                          Long followupId, Long expectedProductId) {
    requireWritable(inspection);
    Instant occurredAt = request.occurredAt().truncatedTo(ChronoUnit.MICROS);
    if (request.occurredAt().isBefore(inspection.inspectedAt())) throw badRequest("El tratamiento no puede ser anterior a la inspección");
    if (request.inventoryLotId() == null && (hasText(request.product()) || hasText(request.unit()) || request.quantity() != null)) {
      throw badRequest("Selecciona un lote de inventario para registrar un producto aplicado");
    }
    if (hasText(request.product()) || hasText(request.unit())) throw badRequest("El producto y la unidad se obtienen del lote de inventario");
    LocalDate appliedOn = FarmBusinessDate.from(occurredAt);
    ApplicationConsumption consumption = null;
    if (request.inventoryLotId() != null) {
      if (request.quantity() == null || request.operationId() == null) throw badRequest("Indica la cantidad aplicada y el identificador de operación");
      String reference = "Tratamiento de inspección #" + inspection.id();
      if (followupId != null) reference += " · Orden #" + followupId;
      consumption = inventory.consumeForApplication(inspection.farmId(), request.inventoryLotId(), request.operationId(),
        request.quantity(), expectedProductId, appliedOn, reference);
      if (consumption.costCop() == null) throw badRequest("Registra el costo unitario del lote antes de aplicar el producto");
    }
    var treatment = new InspectionTreatment();
    treatment.setInspectionId(inspection.id());
    treatment.setOccurredAt(occurredAt);
    treatment.setDescription(request.description().strip());
    treatment.setProduct(consumption == null ? null : consumption.productName());
    treatment.setQuantity(request.quantity() == null ? null : request.quantity().doubleValue());
    treatment.setUnit(consumption == null ? null : consumption.unit());
    treatment.setCreatedByUserId(access.userId());
    treatment.setOperationId(request.operationId());
    long treatmentId = treatments.saveAndFlush(treatment).getId();
    if (consumption != null) {
      long expenseId = finance.recordApplicationExpense(inspection.farmId(), inspection.blockId(), request.operationId(), appliedOn,
        Category.PHYTOSANITARY, consumption.costCop(), "Tratamiento #" + treatmentId + " · " + consumption.productName(),
        "PHYTOSANITARY_TREATMENT", treatmentId);
      treatments.linkApplication(treatmentId, request.inventoryLotId(), consumption.lotCode(), consumption.movementId(),
        expenseId);
    }
    return treatments.findView(treatmentId).orElseThrow().toTreatment();
  }

  static BigDecimal treatmentQuantity(BigDecimal inventoryQuantity, Double recordedQuantity) {
    if (inventoryQuantity != null) return inventoryQuantity;
    // The recorded quantity is DOUBLE PRECISION; its decimal text keeps the value the API has always returned.
    return recordedQuantity == null ? null : new BigDecimal(recordedQuantity.toString());
  }

  private static boolean sameQuantity(BigDecimal saved, BigDecimal request) {
    return saved == null ? request == null : request != null && saved.compareTo(request) == 0;
  }

  private static boolean hasText(String value) {
    return value != null && !value.isBlank();
  }

  public List<InspectionDtos.Evidence> evidence(Long id) {
    get(id);
    return evidence.findViews(id).stream().map(InspectionEvidenceRepository.EvidenceView::toEvidence).toList();
  }

  @Transactional
  public InspectionDtos.Evidence addEvidence(Long id, InspectionDtos.EvidenceRequest request) {
    writable(id);
    if (request.treatmentId() != null && treatments(id).stream().noneMatch(treatment -> treatment.id().equals(request.treatmentId()))) {
      throw badRequest("El tratamiento debe pertenecer a esta inspección");
    }
    var attachment = new InspectionEvidence();
    attachment.setInspectionId(id);
    attachment.setTreatmentId(request.treatmentId());
    attachment.setKind(request.kind().name());
    attachment.setS3Key(request.s3Key().trim());
    attachment.setContentType(request.contentType());
    attachment.setCreatedByUserId(access.userId());
    long evidenceId = evidence.saveAndFlush(attachment).getId();
    return evidence(id).stream().filter(item -> item.id().equals(evidenceId)).findFirst().orElseThrow();
  }

}
