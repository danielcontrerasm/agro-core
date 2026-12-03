package com.yourco.agro.inspections;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import static com.yourco.agro.inspections.InspectionNoticeDtos.*;

@RestController
@RequestMapping("/api/v1/inspections/{id}/focus/notices")
public class InspectionNoticeController {
  private final InspectionNoticeService notices;

  InspectionNoticeController(InspectionNoticeService notices) {
    this.notices = notices;
  }

  @GetMapping
  @Operation(summary = "Consultar los expedientes de aviso y su historial desde cualquier visita del foco")
  public List<Notice> listNotices(@PathVariable @Positive long id) {
    return notices.listNotices(id);
  }

  @GetMapping("/evidence-options")
  @Operation(summary = "Consultar fotos, referencias de evidencia y resultados de laboratorio seleccionables en el foco")
  public List<Evidence> listEvidence(@PathVariable @Positive long id) {
    return notices.listEvidence(id);
  }

  @GetMapping("/{noticeId}")
  public Notice getNotice(@PathVariable @Positive long id, @PathVariable @Positive long noticeId) {
    return notices.getNotice(id, noticeId);
  }

  @PostMapping
  @Operation(summary = "Preparar un borrador de aviso formal desde una sospecha vigente",
    description = "Cualquier integrante de la finca puede abrir el expediente. La visita y la última delimitación "
      + "disponible identifican la ubicación inicial. Un UUID idéntico con los mismos datos recupera el aviso original.")
  public ResponseEntity<Notice> createNotice(@PathVariable @Positive long id, @Valid @RequestBody CreateNotice request) {
    var notice = notices.createNotice(id, request);
    return ResponseEntity.created(URI.create(noticeUrl(id, notice.id()))).body(notice);
  }

  @PostMapping("/{noticeId}/events")
  @Operation(summary = "Evaluar, autorizar o registrar la tramitación de un aviso",
    description = "Los roles agronómicos evalúan con motivo. Administración o supervisión autoriza y registra "
      + "el envío externo y su acuse. SEND exige canal, ACKNOWLEDGE exige radicado. El radicado también se puede "
      + "registrar directamente en SEND. El servidor conserva el actor y la fecha de registro por actuación. "
      + "La versión debe ser la última consultada. Un UUID permite reintentar la misma actuación.")
  public ResponseEntity<Notice> recordEvent(@PathVariable @Positive long id, @PathVariable @Positive long noticeId,
    @Valid @RequestBody RecordNoticeEvent request) {
    var notice = notices.recordEvent(id, noticeId, request);
    return ResponseEntity.created(URI.create(noticeUrl(id, noticeId) + "/events/" + (request.version() + 1))).body(notice);
  }

  @GetMapping("/{noticeId}/events/{version}")
  public NoticeEvent getEvent(@PathVariable @Positive long id, @PathVariable @Positive long noticeId,
    @PathVariable @Positive long version) {
    return notices.getEvent(id, noticeId, version);
  }

  private String noticeUrl(long inspectionId, long noticeId) {
    return "/api/v1/inspections/" + inspectionId + "/focus/notices/" + noticeId;
  }
}
