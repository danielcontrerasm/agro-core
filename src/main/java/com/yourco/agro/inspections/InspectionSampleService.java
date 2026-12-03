package com.yourco.agro.inspections;

import com.yourco.agro.auth.FarmAccess;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static com.yourco.agro.inspections.InspectionSampleDtos.*;

@Service
public class InspectionSampleService {
  private static final Instant EARLIEST_CAPTURE = LocalDate.of(1, 1, 1).atStartOfDay().toInstant(ZoneOffset.UTC);
  private final InspectionSampleRepository samples;
  private final InspectionFocusRepository focuses;
  private final InspectionService inspections;
  private final FarmAccess access;

  InspectionSampleService(InspectionSampleRepository samples, InspectionFocusRepository focuses,
    InspectionService inspections, FarmAccess access) {
    this.samples = samples;
    this.focuses = focuses;
    this.inspections = inspections;
    this.access = access;
  }

  @Transactional(readOnly = true)
  public List<Sample> listSamples(long inspectionId) {
    inspections.get(inspectionId);
    return samples.listSamples(focuses.findFocusId(inspectionId));
  }

  @Transactional(readOnly = true)
  public Sample getSample(long inspectionId, long sampleId) {
    inspections.get(inspectionId);
    return requireSample(focuses.findFocusId(inspectionId), sampleId);
  }

  @Transactional(readOnly = true)
  public CustodyEvent getEvent(long inspectionId, long sampleId, long version) {
    return getSample(inspectionId, sampleId).events().stream().filter(event -> event.version() == version)
      .findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Evento de custodia no encontrado"));
  }

  @Transactional
  public Sample collectSample(long inspectionId, CollectSample request) {
    var inspection = inspections.lockedInspection(inspectionId);
    long focusId = focuses.findFocusId(inspectionId);
    // Visits in the same focus share a namespace for sample references and retry keys.
    if (inspectionId != focusId) {
      focuses.lockFocus(focusId);
    }
    long userId = access.userId();
    Long previousId = samples.findCollectedSampleId(focusId, request.requestId());
    if (previousId != null) {
      var previous = requireSample(focusId, previousId);
      if (previous.inspectionId() == inspectionId && previous.recordedByUserId() == userId
        && previous.reference().equals(request.reference().strip()) && previous.matrix().equals(request.matrix().strip())
        && previous.origin().equals(request.origin().strip()) && previous.collectedAt().equals(request.collectedAt())
        && previous.collectedBy().equals(request.collectedBy().strip())) {
        return previous;
      }
      throw conflict("El identificador de solicitud ya corresponde a otra toma");
    }
    inspections.requireWritable(inspection);
    validateTime(request.collectedAt(), "collectedAt");
    if (samples.hasReference(focusId, request.reference().strip())) {
      throw conflict("Ya existe una muestra con esa referencia en el foco");
    }
    long id = samples.createSample(focusId, inspectionId, userId, request);
    return requireSample(focusId, id);
  }

  @Transactional
  public Sample recordEvent(long inspectionId, long sampleId, RecordCustodyEvent request) {
    var inspection = inspections.lockedInspection(inspectionId);
    long focusId = focuses.findFocusId(inspectionId);
    if (!samples.lockSample(focusId, sampleId)) {
      throw sampleNotFound();
    }
    var sample = requireSample(focusId, sampleId);
    long userId = access.userId();
    String recipient = request.recipient().strip();
    String notes = request.notes() == null || request.notes().isBlank() ? null : request.notes().strip();

    Long previousVersion = samples.findEventVersion(sampleId, request.requestId());
    if (previousVersion != null) {
      var previous = sample.events().stream().filter(event -> event.version() == previousVersion).findFirst().orElseThrow();
      if (previous.version() - 1 == request.version() && previous.recordedByUserId() == userId
        && previous.inspectionId() == inspectionId && previous.type() == request.type()
        && previous.occurredAt().equals(request.occurredAt()) && previous.recipient().equals(recipient)
        && Objects.equals(previous.notes(), notes)) {
        return sample;
      }
      throw conflict("El identificador de solicitud ya corresponde a otro evento");
    }

    inspections.requireWritable(inspection);
    if (sample.version() != request.version()) {
      throw conflict("La cadena de custodia cambió. Actualiza la muestra antes de registrar otra entrega");
    }
    SampleStatus nextStatus = nextStatus(sample.status(), request.type());
    validateTime(request.occurredAt(), "occurredAt");
    Instant previousTime = sample.events().isEmpty() ? sample.collectedAt()
      : sample.events().get(sample.events().size() - 1).occurredAt();
    if (request.occurredAt().isBefore(previousTime)) {
      throw invalid("La fecha de custodia debe ser igual o posterior a la toma y a la última entrega");
    }
    samples.appendEvent(sample, inspectionId, userId, request, recipient, notes, nextStatus);
    return requireSample(focusId, sampleId);
  }

  private static SampleStatus nextStatus(SampleStatus status, CustodyEventType type) {
    if (status == SampleStatus.RECEIVED) {
      throw conflict("La muestra ya fue recibida en laboratorio");
    }
    return switch (type) {
      case TRANSFERRED -> status;
      case DISPATCHED -> {
        if (status != SampleStatus.COLLECTED) {
          throw conflict("La muestra ya fue despachada");
        }
        yield SampleStatus.DISPATCHED;
      }
      case RECEIVED -> {
        if (status != SampleStatus.DISPATCHED) {
          throw conflict("Despacha la muestra antes de registrar su recepción");
        }
        yield SampleStatus.RECEIVED;
      }
    };
  }

  private static void validateTime(Instant time, String field) {
    if (time.isBefore(EARLIEST_CAPTURE) || time.isAfter(Instant.now()) || time.getNano() % 1000 != 0) {
      throw invalid(field + " debe ser un instante hasta la fecha actual con un máximo de seis decimales de segundo");
    }
  }

  private Sample requireSample(long focusId, long sampleId) {
    return samples.findSample(focusId, sampleId).orElseThrow(InspectionSampleService::sampleNotFound);
  }

  private static ResponseStatusException sampleNotFound() {
    return new ResponseStatusException(HttpStatus.NOT_FOUND, "Muestra no encontrada en el foco");
  }

  private static ResponseStatusException invalid(String reason) {
    return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
  }

  private static ResponseStatusException conflict(String reason) {
    return new ResponseStatusException(HttpStatus.CONFLICT, reason);
  }
}
