package com.yourco.agro.inspections;

import com.yourco.agro.auth.FarmAccess;
import com.yourco.agro.farm.FarmBusinessDate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

import static com.yourco.agro.inspections.InspectionLaboratoryDtos.*;

@Service
public class InspectionLaboratoryService {
  public record ReportDownload(String name, byte[] bytes) {}

  private final LaboratoryResultRepository results;
  private final InspectionFocusRepository focuses;
  private final FarmAccess access;
  private final InspectionService inspections;

  public InspectionLaboratoryService(LaboratoryResultRepository results, InspectionFocusRepository focuses,
    FarmAccess access, InspectionService inspections) {
    this.results = results;
    this.focuses = focuses;
    this.access = access;
    this.inspections = inspections;
  }

  @Transactional(readOnly = true)
  public List<LaboratoryResult> list(long inspectionId) {
    inspections.get(inspectionId);
    return results.listForInspection(inspectionId);
  }

  @Transactional(readOnly = true)
  public List<LaboratoryResult> listForSample(long inspectionId, long sampleId) {
    inspections.get(inspectionId);
    requireSample(inspectionId, sampleId);
    return results.listForSample(sampleId);
  }

  @Transactional(readOnly = true)
  public LaboratoryResult get(long inspectionId, long resultId) {
    inspections.get(inspectionId);
    return requireResult(inspectionId, resultId);
  }

  @Transactional
  public LaboratoryResult record(long inspectionId, RecordResult request) {
    var inspection = lockForLaboratory(inspectionId);
    return record(inspection, request, null);
  }

  @Transactional
  public LaboratoryResult recordForSample(long inspectionId, long sampleId, RecordSampleResult request) {
    var inspection = lockForLaboratory(inspectionId);
    var sample = requireSample(inspectionId, sampleId);
    requireReceived(sample, request.resultOn());
    var result = new RecordResult(sample.reference(), request.laboratory(), FarmBusinessDate.from(sample.collectedAt()),
      request.resultOn(), request.outcome(), request.notes(), request.reportReference(), request.requestId());
    return record(inspection, result, sampleId);
  }

  private LaboratoryResult record(InspectionDtos.Inspection inspection, RecordResult input, Long sampleId) {
    long userId = access.userId();
    var request = new RecordResult(input.sampleReference().strip(), input.laboratory().strip(), input.sampledOn(),
      input.resultOn(), input.outcome(), optionalText(input.notes()), optionalText(input.reportReference()), input.requestId());
    if (request.requestId() != null) {
      var saved = results.findRequest(inspection.id(), request.requestId());
      if (saved.isPresent()) {
        var result = saved.get();
        if (result.createdByUserId() == userId && (sampleId == null || sampleId.equals(result.sampleId()))
          && result.sampleReference().equals(request.sampleReference()) && result.laboratory().equals(request.laboratory())
          && result.sampledOn().equals(request.sampledOn()) && result.resultOn().equals(request.resultOn())
          && result.outcome() == request.outcome() && Objects.equals(result.notes(), request.notes())
          && Objects.equals(result.reportReference(), request.reportReference())) {
          return result;
        }
        throw conflict("El identificador de solicitud ya corresponde a otro resultado");
      }
    }

    inspections.requireWritable(inspection);
    LocalDate today = sampleId == null ? LocalDate.now(ZoneOffset.UTC) : FarmBusinessDate.today();
    if (request.sampledOn().getYear() < 1 || request.resultOn().isBefore(request.sampledOn())
      || request.resultOn().isAfter(today)) {
      throw invalid("La fecha del resultado debe estar entre la fecha de la muestra y el día de hoy");
    }

    long id = results.insert(inspection.id(), request, userId);
    if (sampleId != null) {
      results.linkSample(id, sampleId, userId);
    }
    return requireResult(inspection.id(), id);
  }

  @Transactional
  public LaboratoryResult linkSample(long inspectionId, long resultId, long sampleId) {
    var inspection = lockForLaboratory(inspectionId);
    var result = requireResult(inspectionId, resultId);
    if (Objects.equals(result.sampleId(), sampleId)) {
      return result;
    }
    inspections.requireWritable(inspection);
    if (result.sampleId() != null) {
      throw conflict("El resultado ya está vinculado a otra muestra");
    }
    var sample = requireSample(inspectionId, sampleId);
    requireReceived(sample, result.resultOn());
    if (!sample.reference().equals(result.sampleReference()) || !FarmBusinessDate.from(sample.collectedAt()).equals(result.sampledOn())) {
      throw invalid("La referencia y la fecha de toma del resultado deben coincidir con la muestra");
    }
    results.linkSample(resultId, sampleId, access.userId());
    return requireResult(inspectionId, resultId);
  }

  @Transactional
  public LaboratoryResult uploadReport(long inspectionId, long resultId, String fileName, String contentType,
    long size, InputStream input) throws IOException {
    var inspection = lockForLaboratory(inspectionId);
    var result = requireResult(inspectionId, resultId);
    if (result.report() == null) {
      inspections.requireWritable(inspection);
    }
    var document = LaboratoryReportFile.read(fileName, contentType, size, input);
    if (result.report() != null) {
      if (document.bytes().length == result.report().sizeBytes() && Arrays.equals(document.bytes(), results.readReport(resultId))) {
        return result;
      }
      throw conflict("El resultado ya tiene un informe adjunto");
    }
    results.storeReport(resultId, document.name(), document.bytes(), access.userId());
    return requireResult(inspectionId, resultId);
  }

  @Transactional(readOnly = true)
  public ReportDownload downloadReport(long inspectionId, long resultId) {
    inspections.get(inspectionId);
    var result = requireResult(inspectionId, resultId);
    if (result.report() == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "El resultado todavía no tiene informe adjunto");
    }
    return new ReportDownload(result.report().originalName(), results.readReport(resultId));
  }

  private InspectionDtos.Inspection lockForLaboratory(long inspectionId) {
    var inspection = inspections.lockedInspection(inspectionId);
    access.requireAgronomic(inspection.farmId());
    return inspection;
  }

  private LaboratoryResult requireResult(long inspectionId, long resultId) {
    return results.findResult(inspectionId, resultId)
      .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Resultado de laboratorio no encontrado"));
  }

  private LaboratoryResultRepository.Sample requireSample(long inspectionId, long sampleId) {
    return results.findSample(focuses.findFocusId(inspectionId), sampleId)
      .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Muestra no encontrada en este foco"));
  }

  private static void requireReceived(LaboratoryResultRepository.Sample sample, LocalDate resultOn) {
    if (sample.receivedAt() == null) {
      throw conflict("Registra la recepción de la muestra antes de asociar el resultado");
    }
    if (resultOn.isBefore(FarmBusinessDate.from(sample.receivedAt()))) {
      throw invalid("La fecha del resultado debe ser igual o posterior a la recepción de la muestra");
    }
  }

  private static String optionalText(String value) {
    return value == null || value.isBlank() ? null : value.strip();
  }

  private static ResponseStatusException invalid(String reason) {
    return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
  }

  private static ResponseStatusException conflict(String reason) {
    return new ResponseStatusException(HttpStatus.CONFLICT, reason);
  }
}
