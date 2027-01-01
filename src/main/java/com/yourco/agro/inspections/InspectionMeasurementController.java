package com.yourco.agro.inspections;

import com.yourco.agro.inspections.InspectionMeasurementDtos.Measurement;
import com.yourco.agro.inspections.InspectionMeasurementDtos.RecordMeasurement;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/inspections/{id}/measurements")
public class InspectionMeasurementController {
  private final InspectionMeasurementService service;

  InspectionMeasurementController(InspectionMeasurementService service) {
    this.service = service;
  }

  @GetMapping
  @Operation(summary = "Consultar las mediciones de hojas, trampas y área de una visita")
  public List<Measurement> list(@PathVariable long id) {
    return service.list(id);
  }

  @GetMapping("/{measurementId}")
  public Measurement get(@PathVariable long id, @PathVariable long measurementId) {
    return service.get(id, measurementId);
  }

  @PostMapping
  @Operation(summary = "Registrar una medición con su unidad y método",
    description = "Repetir la misma medición conserva la original. Otra medición con la misma unidad y método devuelve 409.")
  public ResponseEntity<Measurement> record(@PathVariable long id, @Valid @RequestBody RecordMeasurement request) {
    var measurement = service.record(id, request);
    return ResponseEntity.created(URI.create("/api/v1/inspections/" + id + "/measurements/" + measurement.id()))
      .body(measurement);
  }
}
