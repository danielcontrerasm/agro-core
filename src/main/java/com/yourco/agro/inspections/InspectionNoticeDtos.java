package com.yourco.agro.inspections;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class InspectionNoticeDtos {
  private InspectionNoticeDtos() {}

  public enum NoticeStatus { DRAFT, RECOMMENDED, DISMISSED, AUTHORIZED, SENT, ACKNOWLEDGED, CANCELED }
  public enum EvidenceKind { PHOTO, EVIDENCE, LAB_RESULT }
  public enum NoticeAction { RECOMMEND, DISMISS, AUTHORIZE, SEND, ACKNOWLEDGE, CANCEL }

  public record EvidenceSelection(@NotNull EvidenceKind kind, @NotBlank @Size(max = 36) String sourceId) {}

  public record Evidence(EvidenceKind kind, String sourceId, long inspectionId, String label) {
    EvidenceSelection selection() {
      return new EvidenceSelection(kind, sourceId);
    }
  }

  public record CreateNotice(@NotNull UUID requestId, @NotBlank @Size(max = 2000) String cause,
    @NotBlank @Size(max = 250) String authority, @NotBlank @Size(max = 250) String protocol,
    @NotBlank @Size(max = 100) String protocolVersion,
    @Schema(description = "Selección opcional de referencias existentes en el mismo foco.")
    @Size(max = 50) List<@NotNull @Valid EvidenceSelection> evidence) {}

  public record RecordNoticeEvent(@NotNull UUID requestId, @NotNull @Min(0) Long version,
    @NotNull NoticeAction action, @Size(max = 2000) String reason, @Size(max = 150) String channel,
    @Schema(description = "Fecha externa del envío o acuse en ISO 8601 con zona. Si se omite, se usa el instante de registro.")
    Instant occurredAt, @Size(max = 250) String receiptReference) {}

  public record NoticeEvent(long id, long version, long inspectionId, NoticeAction action, String reason,
    String channel, Instant occurredAt, String receiptReference, Instant recordedAt, long recordedByUserId,
    String recordedByName) {
    NoticeStatus statusAfter() {
      return switch (action) {
        case RECOMMEND -> NoticeStatus.RECOMMENDED;
        case DISMISS -> NoticeStatus.DISMISSED;
        case AUTHORIZE -> NoticeStatus.AUTHORIZED;
        case SEND -> receiptReference == null ? NoticeStatus.SENT : NoticeStatus.ACKNOWLEDGED;
        case ACKNOWLEDGE -> NoticeStatus.ACKNOWLEDGED;
        case CANCEL -> NoticeStatus.CANCELED;
      };
    }
  }

  public record Notice(long id, long focusId, long inspectionId, long blockId, Long rowId, String problemCode,
    Long focusRevisionId, Long focusRevisionVersion, String cause, String authority, String protocol,
    String protocolVersion, NoticeStatus status, long version, Instant createdAt, long createdByUserId,
    String createdByName, List<Evidence> evidence, List<NoticeEvent> events) {}
}
