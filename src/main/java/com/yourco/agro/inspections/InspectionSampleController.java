package com.yourco.agro.inspections;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import static com.yourco.agro.inspections.InspectionSampleDtos.*;

@RestController
@RequestMapping("/api/v1/inspections/{id}/focus/samples")
public class InspectionSampleController {
  private final InspectionSampleService samples;

  InspectionSampleController(InspectionSampleService samples) {
    this.samples = samples;
  }

  @GetMapping
  @Operation(summary = "Consultar las muestras y su custodia desde cualquier visita del foco")
  public List<Sample> listSamples(@PathVariable @Positive long id) {
    return samples.listSamples(id);
  }

  @GetMapping("/{sampleId}")
  public Sample getSample(@PathVariable @Positive long id, @PathVariable @Positive long sampleId) {
    return samples.getSample(id, sampleId);
  }

  @PostMapping
  @Operation(summary = "Registrar una muestra con una referencia única en el foco",
    description = "La toma conserva la visita de origen, el recolector y el autor autenticado. La versión inicial es cero.")
  public ResponseEntity<Sample> collectSample(@PathVariable @Positive long id, @Valid @RequestBody CollectSample request) {
    var sample = samples.collectSample(id, request);
    return ResponseEntity.created(URI.create(sampleUrl(id, sample.id()))).body(sample);
  }

  @PostMapping("/{sampleId}/custody-events")
  @Operation(summary = "Registrar el traspaso, despacho o recepción de una muestra",
    description = "La recepción requiere despacho. Toda entrega sigue a la toma y al evento anterior. "
      + "El remitente es el custodio vigente. Repetir el mismo UUID y contenido conserva la entrega original.")
  public ResponseEntity<Sample> recordEvent(@PathVariable @Positive long id, @PathVariable @Positive long sampleId,
    @Valid @RequestBody RecordCustodyEvent request) {
    var sample = samples.recordEvent(id, sampleId, request);
    return ResponseEntity.created(URI.create(sampleUrl(id, sampleId) + "/custody-events/" + (request.version() + 1))).body(sample);
  }

  @GetMapping("/{sampleId}/custody-events/{version}")
  public CustodyEvent getEvent(@PathVariable @Positive long id, @PathVariable @Positive long sampleId,
    @PathVariable @Positive long version) {
    return samples.getEvent(id, sampleId, version);
  }

  private String sampleUrl(long inspectionId, long sampleId) {
    return "/api/v1/inspections/" + inspectionId + "/focus/samples/" + sampleId;
  }
}
