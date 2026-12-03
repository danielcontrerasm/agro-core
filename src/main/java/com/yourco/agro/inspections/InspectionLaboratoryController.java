package com.yourco.agro.inspections;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static com.yourco.agro.inspections.InspectionLaboratoryDtos.*;

@RestController
@RequestMapping("/api/v1/inspections/{id}")
public class InspectionLaboratoryController {
  private final InspectionLaboratoryService service;

  public InspectionLaboratoryController(InspectionLaboratoryService service) {
    this.service = service;
  }

  @GetMapping("/laboratory-results")
  public List<LaboratoryResult> list(@PathVariable long id) {
    return service.list(id);
  }

  @GetMapping("/laboratory-results/{resultId}")
  public LaboratoryResult get(@PathVariable long id, @PathVariable long resultId) {
    return service.get(id, resultId);
  }

  @PostMapping("/laboratory-results")
  public ResponseEntity<LaboratoryResult> record(@PathVariable long id, @Valid @RequestBody RecordResult request) {
    return created(service.record(id, request));
  }

  @GetMapping("/focus/samples/{sampleId}/laboratory-results")
  @Operation(summary = "Consultar los resultados y los informes de una muestra desde cualquier visita de su foco")
  public List<LaboratoryResult> listForSample(@PathVariable long id, @PathVariable long sampleId) {
    return service.listForSample(id, sampleId);
  }

  @PostMapping("/focus/samples/{sampleId}/laboratory-results")
  @Operation(summary = "Registrar el resultado de una muestra recibida",
    description = "Referencia y fecha de toma proceden de la muestra. Las fechas del resultado y de recepción se comparan en hora de Colombia.")
  public ResponseEntity<LaboratoryResult> recordForSample(@PathVariable long id, @PathVariable long sampleId,
    @Valid @RequestBody RecordSampleResult request) {
    return created(service.recordForSample(id, sampleId, request));
  }

  @PutMapping("/laboratory-results/{resultId}/sample")
  @Operation(summary = "Vincular un resultado previo a una muestra recibida del mismo foco y conservar el vínculo")
  public LaboratoryResult linkSample(@PathVariable long id, @PathVariable long resultId, @Valid @RequestBody LinkSample request) {
    return service.linkSample(id, resultId, request.sampleId());
  }

  @PostMapping(path = "/laboratory-results/{resultId}/report", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @Operation(summary = "Adjuntar el informe PDF (hasta 10 MiB). Repetir el mismo archivo conserva el informe original.")
  public ResponseEntity<LaboratoryResult> upload(@PathVariable long id, @PathVariable long resultId,
    @RequestParam MultipartFile file) throws IOException {
    try (var stream = file.getInputStream()) {
      var result = service.uploadReport(id, resultId, file.getOriginalFilename(), file.getContentType(), file.getSize(), stream);
      return ResponseEntity.created(URI.create(resultPath(result) + "/report")).body(result);
    }
  }

  @GetMapping(path = "/laboratory-results/{resultId}/report", produces = MediaType.APPLICATION_PDF_VALUE)
  @Operation(summary = "Descargar el informe con la sesión de un integrante autorizado de la finca")
  public ResponseEntity<byte[]> download(@PathVariable long id, @PathVariable long resultId) {
    var file = service.downloadReport(id, resultId);
    return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).cacheControl(CacheControl.noStore())
      .header("X-Content-Type-Options", "nosniff")
      .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(file.name(), StandardCharsets.UTF_8).build().toString())
      .body(file.bytes());
  }

  private static ResponseEntity<LaboratoryResult> created(LaboratoryResult result) {
    return ResponseEntity.created(URI.create(resultPath(result))).body(result);
  }

  private static String resultPath(LaboratoryResult result) {
    return "/api/v1/inspections/" + result.inspectionId() + "/laboratory-results/" + result.id();
  }
}
