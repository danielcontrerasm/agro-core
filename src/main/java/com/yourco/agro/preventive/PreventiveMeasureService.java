package com.yourco.agro.preventive;

import com.yourco.agro.auth.FarmAccess;
import com.yourco.agro.auth.FarmMembershipRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

import static com.yourco.agro.preventive.PreventiveMeasureDtos.*;

@Service
public class PreventiveMeasureService {
  private final PreventiveMeasureTemplateRepository templates;
  private final PreventiveMeasureAssignmentRepository assignments;
  private final PreventiveMeasureEvidenceRepository evidence;
  private final PreventiveMeasureAssigneeChangeRepository assigneeChanges;
  private final FarmMembershipRepository memberships;
  private final FarmAccess access;

  public PreventiveMeasureService(PreventiveMeasureTemplateRepository templates,
                                  PreventiveMeasureAssignmentRepository assignments,
                                  PreventiveMeasureEvidenceRepository evidence,
                                  PreventiveMeasureAssigneeChangeRepository assigneeChanges,
                                  FarmMembershipRepository memberships, FarmAccess access) {
    this.templates = templates;
    this.assignments = assignments;
    this.evidence = evidence;
    this.assigneeChanges = assigneeChanges;
    this.memberships = memberships;
    this.access = access;
  }

  public List<Template> templates(long farmId) {
    access.require(farmId, false);
    return templates.findFarmTemplates(farmId).stream().map(this::mapTemplate).toList();
  }

  @Transactional
  public Template createTemplate(CreateTemplate request) {
    access.requireAgronomic(request.farmId());
    String code = normalize(request.code());
    if (templates.countFarmCode(request.farmId(), code) > 0) {
      throw conflict("Ya existe una medida preventiva con ese código en la finca");
    }
    var template = new PreventiveMeasureTemplate();
    template.setFarmId(request.farmId());
    template.setCode(code);
    template.setName(request.name().trim());
    template.setCategory(request.category().name());
    template.setInstructions(request.instructions().trim());
    template.setCreatedByUserId(access.userId());
    // Leaves both timestamps to the database defaults, as the original insert did.
    template.setCreatedAt(null);
    template.setUpdatedAt(null);
    long id = templates.saveAndFlush(template).getId();
    return getTemplate(request.farmId(), id);
  }

  @Transactional
  public Template updateTemplate(long id, UpdateTemplate request) {
    var template = requireTemplate(id);
    access.requireAgronomic(template.getFarmId());
    if (!Boolean.TRUE.equals(template.getActive())) throw conflict("La medida preventiva está inactiva");
    // The work already assigned keeps the text it was assigned with.
    assignments.keepTemplateText(id, template.getName(), template.getCategory(), template.getInstructions());
    int changed = templates.updateContent(id, request.version(), request.name().trim(), request.category().name(),
      request.instructions().trim());
    if (changed == 0) throw conflict("La medida preventiva cambió; actualiza antes de guardarla");
    return getTemplate(template.getFarmId(), id);
  }

  @Transactional
  public void deactivateTemplate(long id) {
    var template = requireTemplate(id);
    access.requireAgronomic(template.getFarmId());
    templates.deactivate(id);
  }

  public List<Assignment> assignments(long farmId, AssignmentStatus status) {
    access.require(farmId, false);
    var rows = status == null
      ? assignments.findFarmAssignments(farmId)
      : assignments.findFarmAssignmentsByStatus(farmId, status.name());
    return mapAssignments(rows);
  }

  @Transactional
  public Assignment createAssignment(CreateAssignment request) {
    long farmId = access.blockFarm(request.blockId());
    access.require(farmId, false);
    if (request.assignedToUserId() != null && !request.assignedToUserId().equals(access.userId())) {
      // Only an agronomic role assigns work to another member. A worker schedules it in their own name.
      access.requireAgronomic(farmId);
    }
    var template = requireTemplate(request.templateId());
    long templateFarmId = template.getFarmId();
    if (templateFarmId != farmId) throw badRequest("La medida preventiva no pertenece a la finca del bloque");
    if (!Boolean.TRUE.equals(template.getActive())) throw badRequest("La medida preventiva está inactiva");
    validateAssignee(farmId, request.assignedToUserId());
    var assignment = new PreventiveMeasureAssignment();
    assignment.setTemplateId(request.templateId());
    assignment.setTemplateName(template.getName());
    assignment.setTemplateCategory(template.getCategory());
    assignment.setTemplateInstructions(template.getInstructions());
    assignment.setBlockId(request.blockId());
    assignment.setScheduledFor(request.scheduledFor());
    assignment.setAssignedToUserId(request.assignedToUserId());
    assignment.setCreatedByUserId(access.userId());
    // Leaves both timestamps to the database defaults, as the original insert did.
    assignment.setCreatedAt(null);
    assignment.setUpdatedAt(null);
    long id = assignments.saveAndFlush(assignment).getId();
    return getAssignment(id);
  }

  @Transactional
  public Assignment updateAssignment(long id, UpdateAssignment request) {
    var assignment = getAssignment(id);
    if (assignment.status() == AssignmentStatus.COMPLETED && request.status() != AssignmentStatus.COMPLETED) {
      throw conflict("Una medida completada no puede volver a un estado pendiente");
    }
    String notes = request.completionNotes() == null ? null : request.completionNotes().trim();
    if (request.status() == AssignmentStatus.COMPLETED && (notes == null || notes.isBlank())) {
      throw badRequest("Describe la evidencia o el resultado antes de marcar la medida como completada");
    }
    Instant completedAt = request.status() == AssignmentStatus.COMPLETED
      ? (assignment.completedAt() == null ? Instant.now() : assignment.completedAt()) : null;
    Long completedBy = request.status() == AssignmentStatus.COMPLETED
      ? (assignment.completedByUserId() == null ? access.userId() : assignment.completedByUserId()) : null;
    int changed = assignments.updateStatus(id, request.version(), request.status().name(), notes, completedAt,
      completedBy);
    if (changed == 0) throw conflict("La asignación cambió; actualiza antes de guardarla");
    return getAssignment(id);
  }

  @Transactional
  public Assignment changeAssignee(long id, ChangeAssignee request) {
    var assignment = getAssignment(id);
    access.requireAgronomic(assignment.farmId());
    if (assignment.status() == AssignmentStatus.COMPLETED) {
      throw conflict("Una medida completada conserva a su responsable");
    }
    if (request.version() != assignment.version()) throw conflict("La asignación cambió; actualiza antes de guardarla");
    if (request.assignedToUserId().equals(assignment.assignedToUserId())) {
      throw badRequest("Selecciona un responsable distinto del actual");
    }
    validateAssignee(assignment.farmId(), request.assignedToUserId());
    if (assignments.updateAssignee(id, request.version(), request.assignedToUserId()) == 0) {
      throw conflict("La asignación cambió; actualiza antes de guardarla");
    }
    assigneeChanges.save(new PreventiveMeasureAssigneeChange(id, assignment.assignedToUserId(),
      request.assignedToUserId(), access.userId()));
    return getAssignment(id);
  }

  @Transactional(readOnly = true)
  public List<AssigneeChange> assigneeChanges(long assignmentId) {
    getAssignment(assignmentId);
    return assigneeChanges.findChanges(assignmentId);
  }

  public List<Evidence> evidence(long assignmentId) {
    return getAssignment(assignmentId).evidence();
  }

  @Transactional
  public Evidence addEvidence(long assignmentId, EvidenceRequest request) {
    getAssignment(assignmentId);
    var item = new PreventiveMeasureEvidence();
    item.setAssignmentId(assignmentId);
    item.setKind(request.kind().name());
    item.setS3Key(request.s3Key().trim());
    item.setContentType(request.contentType());
    item.setCreatedByUserId(access.userId());
    // Leaves created_at to the database default, as the original insert did.
    item.setCreatedAt(null);
    long id = evidence.saveAndFlush(item).getId();
    return evidence(assignmentId).stream().filter(saved -> saved.id().equals(id)).findFirst().orElseThrow();
  }

  private Assignment getAssignment(long id) {
    return mapAssignments(assignments.findAssignment(id)).stream().findFirst().map(assignment -> {
        access.require(assignment.farmId(), false);
        return assignment;
      }).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Asignación preventiva no encontrada"));
  }

  private Template getTemplate(long farmId, long id) {
    return templates(farmId).stream().filter(item -> item.id().equals(id)).findFirst().orElseThrow();
  }

  private PreventiveMeasureTemplate requireTemplate(long id) {
    return templates.findById(id)
      .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Medida preventiva no encontrada"));
  }

  private void validateAssignee(long farmId, Long userId) {
    if (userId == null) return;
    if (memberships.findRole(farmId, userId).isEmpty()) throw badRequest("El responsable no pertenece a la finca");
  }

  private Template mapTemplate(PreventiveMeasureTemplateRepository.TemplateView row) {
    return new Template(row.id(), row.farmId(), row.code(), row.name(), Category.valueOf(row.category()),
      row.instructions(), Boolean.TRUE.equals(row.active()), row.createdByUserId(), row.creatorName(),
      row.createdAt(), row.version());
  }

  private List<Assignment> mapAssignments(List<PreventiveMeasureAssignmentRepository.AssignmentView> rows) {
    var ids = rows.stream().map(PreventiveMeasureAssignmentRepository.AssignmentView::id).toList();
    var evidenceByAssignment = evidence.findEvidence(ids).stream().map(this::mapEvidence)
      .collect(Collectors.groupingBy(Evidence::assignmentId));
    return rows.stream().map(row -> mapAssignment(row, evidenceByAssignment.getOrDefault(row.id(), List.of()))).toList();
  }

  private Assignment mapAssignment(PreventiveMeasureAssignmentRepository.AssignmentView row, List<Evidence> items) {
    return new Assignment(row.id(), row.farmId(), row.templateId(), row.templateCode(), row.templateName(),
      Category.valueOf(row.category()), row.instructions(), row.blockId(), row.blockCode(), row.scheduledFor(),
      row.assignedToUserId(), row.assignedToName(), AssignmentStatus.valueOf(row.status()),
      row.completionNotes(), row.completedAt(), row.completedByUserId(), row.completedByName(),
      row.createdByUserId(), row.creatorName(), row.createdAt(), row.updatedAt(), row.version(), items);
  }

  private Evidence mapEvidence(PreventiveMeasureEvidenceRepository.EvidenceView row) {
    return new Evidence(row.id(), row.assignmentId(), EvidenceKind.valueOf(row.kind()), row.s3Key(),
      row.contentType(), row.createdByUserId(), row.authorName(), row.createdAt());
  }

  private String normalize(String value) { return value.trim().toLowerCase(Locale.ROOT); }
  private ResponseStatusException badRequest(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, message); }
  private ResponseStatusException conflict(String message) { return new ResponseStatusException(HttpStatus.CONFLICT, message); }
}
