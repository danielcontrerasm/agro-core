package com.yourco.agro.inspections;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import static com.yourco.agro.inspections.InspectionVisitWorkDtos.*;

@RestController
@RequestMapping("/api/v1")
public class InspectionVisitWorkController {
  private static final String WORK = "/inspections/{id}/visit-work";
  private static final String INBOX = "/farms/{farmId}/inspection-visit-reminders";
  private final InspectionVisitWorkService service;

  InspectionVisitWorkController(InspectionVisitWorkService service) {
    this.service = service;
  }

  @GetMapping(WORK)
  @Operation(summary = "Consultar vencimiento efectivo, tarea, seguimiento e historial de gestión de una visita")
  public VisitWork getWork(@PathVariable @Positive long id) {
    return service.getWork(id);
  }

  @GetMapping(WORK + "/assignees")
  public List<Assignee> getAssignees(@PathVariable @Positive long id) {
    return service.findAssignees(id);
  }

  @PostMapping(WORK + "/events")
  @Operation(summary = "Asignar o reprogramar la tarea de visita, o entregar un recordatorio en el buzón personal",
    description = "La fecha efectiva corresponde a la programación vigente y se compara con el día en Colombia. "
      + "ASSIGN y REMIND requieren una visita vencida. RESCHEDULE admite fechas futuras y exige motivo.")
  public ResponseEntity<VisitWork> recordEvent(@PathVariable @Positive long id, @Valid @RequestBody RecordEvent request) {
    var result = service.recordEvent(id, request);
    return ResponseEntity.created(URI.create("/api/v1/inspections/" + id + "/visit-work/events/" + (request.version() + 1))).body(result);
  }

  @GetMapping(WORK + "/events/{version}")
  public Event getEvent(@PathVariable @Positive long id, @PathVariable @Positive long version) {
    return service.getEvent(id, version);
  }

  @GetMapping(INBOX)
  @Operation(summary = "Consultar los recordatorios personales de la finca, incluidos los leídos y archivados")
  public List<Reminder> listInbox(@PathVariable @Positive long farmId) {
    return service.listInbox(farmId);
  }

  @PostMapping(INBOX + "/{reminderId}/read")
  @Operation(summary = "Registrar la primera lectura de un recordatorio por su destinatario")
  public Reminder markRead(@PathVariable @Positive long farmId, @PathVariable @Positive long reminderId) {
    return service.markRead(farmId, reminderId);
  }
}
