package com.yourco.agro.inspections;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class InspectionSampleDtos {
  private InspectionSampleDtos() {}

  public enum SampleStatus { COLLECTED, DISPATCHED, RECEIVED }
  public enum CustodyEventType { TRANSFERRED, DISPATCHED, RECEIVED }

  public record CollectSample(
    @NotNull UUID requestId,
    @Schema(description = "Referencia única dentro del foco, con distinción de mayúsculas y minúsculas.")
    @NotBlank @Size(max = 120) String reference,
    @NotBlank @Size(max = 100) String matrix,
    @NotBlank @Size(max = 250) String origin,
    @Schema(description = "Instante de toma con zona, con precisión máxima de microsegundos.")
    @NotNull Instant collectedAt,
    @NotBlank @Size(max = 200) String collectedBy) {}

  public record RecordCustodyEvent(
    @NotNull UUID requestId,
    @NotNull @Min(0) Long version,
    @NotNull CustodyEventType type,
    @NotNull Instant occurredAt,
    @NotBlank @Size(max = 200) String recipient,
    @Schema(description = "Observaciones de la entrega o incidencias de la recepción, opcionales.")
    @Size(max = 2000) String notes) {}

  public record Sample(long id, long focusId, long inspectionId, String reference, String matrix, String origin,
    Instant collectedAt, String collectedBy, long recordedByUserId, String recordedByName, Instant recordedAt,
    SampleStatus status, long version, String currentHolder, List<CustodyEvent> events) {}

  public record CustodyEvent(long id, long version, CustodyEventType type, Instant occurredAt, String sender,
    String recipient, String notes, Instant recordedAt, long recordedByUserId, String recordedByName,
    long inspectionId) {}
}
