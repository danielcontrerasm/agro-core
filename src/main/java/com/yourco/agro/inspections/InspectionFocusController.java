package com.yourco.agro.inspections;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;

import static com.yourco.agro.inspections.InspectionFocusDtos.*;

@RestController
@RequestMapping("/api/v1")
public class InspectionFocusController {
  private final InspectionFocusService service;

  InspectionFocusController(InspectionFocusService service) {
    this.service = service;
  }

  @GetMapping("/inspections/{id}/focus")
  @Operation(summary = "Consultar las delimitaciones del foco compartido por una inspección y sus seguimientos")
  public FocusHistory getHistory(@PathVariable @Positive long id) {
    return service.getHistory(id);
  }

  @GetMapping("/inspections/{id}/focus/evolution")
  @Operation(summary = "Comparar las visitas del foco con sus muestras e intervenciones realizadas",
    description = "Disponible desde cualquier visita del foco. Se ordenan por fecha de inspección y por ID " +
      "en caso de empate. Las visitas anuladas conservan su fecha de anulación. La incidencia corresponde " +
      "al porcentaje de plantas afectadas entre las inspeccionadas. Las fechas y horas son instantes ISO 8601.")
  public FocusEvolution getEvolution(@PathVariable @Positive long id) {
    return service.getEvolution(id);
  }

  @GetMapping("/inspection-focuses")
  @Operation(summary = "Consultar la última delimitación de cada foco georreferenciado en la finca")
  public List<FocusRevision> listLatest(@RequestParam @Positive long farmId) {
    return service.listLatest(farmId);
  }

  @GetMapping("/inspections/{id}/focus/revisions/{revisionId}")
  public FocusRevision getRevision(@PathVariable @Positive long id, @PathVariable @Positive long revisionId) {
    return service.getRevision(id, revisionId);
  }

  @PostMapping("/inspections/{id}/focus/revisions")
  @Operation(summary = "Registrar una nueva delimitación del foco",
    description = "El bloque admite puntos o polígonos interiores, incluido su borde. Si hay surco, el punto debe "
      + "estar en su línea (tolerancia de redondeo 2 cm) o el polígono debe intersectarla. Cada solicitud se identifica "
      + "por un UUID único por foco. Al repetirla con el mismo contenido se recupera la misma delimitación.")
  public ResponseEntity<FocusRevision> recordRevision(@PathVariable @Positive long id,
    @Valid @RequestBody RecordRevision request) {
    var revision = service.recordRevision(id, request);
    var location = URI.create("/api/v1/inspections/" + id + "/focus/revisions/" + revision.id());
    return ResponseEntity.created(location).body(revision);
  }
}
