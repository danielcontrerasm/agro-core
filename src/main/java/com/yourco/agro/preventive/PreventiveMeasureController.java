package com.yourco.agro.preventive;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

import static com.yourco.agro.preventive.PreventiveMeasureDtos.*;

@RestController
@RequestMapping("/api/v1")
public class PreventiveMeasureController {
  private final PreventiveMeasureService service;

  public PreventiveMeasureController(PreventiveMeasureService service) { this.service = service; }

  @GetMapping("/preventive-measures")
  public List<Template> templates(@RequestParam long farmId) { return service.templates(farmId); }

  @PostMapping("/preventive-measures")
  @ResponseStatus(HttpStatus.CREATED)
  public Template createTemplate(@Valid @RequestBody CreateTemplate request) { return service.createTemplate(request); }

  @PutMapping("/preventive-measures/{id}")
  @Operation(summary = "Editar una medida preventiva activa", description = "Las asignaciones ya creadas conservan el "
    + "nombre, la categoría y las instrucciones con que se asignaron. Una versión vencida o una medida inactiva devuelve 409.")
  public Template updateTemplate(@PathVariable long id, @Valid @RequestBody UpdateTemplate request) {
    return service.updateTemplate(id, request);
  }

  @DeleteMapping("/preventive-measures/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void deactivateTemplate(@PathVariable long id) { service.deactivateTemplate(id); }

  @GetMapping("/preventive-assignments")
  public List<Assignment> assignments(@RequestParam long farmId,
                                      @RequestParam(required = false) AssignmentStatus status) {
    return service.assignments(farmId, status);
  }

  @PostMapping("/preventive-assignments")
  @ResponseStatus(HttpStatus.CREATED)
  public Assignment createAssignment(@Valid @RequestBody CreateAssignment request) {
    return service.createAssignment(request);
  }

  @PatchMapping("/preventive-assignments/{id}")
  public Assignment updateAssignment(@PathVariable long id, @Valid @RequestBody UpdateAssignment request) {
    return service.updateAssignment(id, request);
  }

  @PutMapping("/preventive-assignments/{id}/assignee")
  @Operation(summary = "Cambiar el responsable de una asignación preventiva", description = "Requiere un rol agronómico "
    + "y una asignación sin completar. Una versión vencida devuelve 409.")
  public Assignment changeAssignee(@PathVariable long id, @Valid @RequestBody ChangeAssignee request) {
    return service.changeAssignee(id, request);
  }

  @GetMapping("/preventive-assignments/{id}/assignee-changes")
  public List<AssigneeChange> assigneeChanges(@PathVariable long id) { return service.assigneeChanges(id); }

  @GetMapping("/preventive-assignments/{id}/evidence")
  public List<Evidence> evidence(@PathVariable long id) { return service.evidence(id); }

  @PostMapping("/preventive-assignments/{id}/evidence")
  public Evidence addEvidence(@PathVariable long id, @Valid @RequestBody EvidenceRequest request) {
    return service.addEvidence(id, request);
  }
}
