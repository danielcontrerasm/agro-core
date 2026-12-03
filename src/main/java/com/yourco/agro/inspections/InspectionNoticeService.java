package com.yourco.agro.inspections;

import com.yourco.agro.auth.FarmAccess;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static com.yourco.agro.inspections.InspectionNoticeDtos.*;

@Service
public class InspectionNoticeService {
  private final InspectionService inspections;
  private final InspectionFocusRepository focuses;
  private final InspectionNoticeRepository notices;
  private final FarmAccess access;

  InspectionNoticeService(InspectionService inspections, InspectionFocusRepository focuses,
    InspectionNoticeRepository notices, FarmAccess access) {
    this.inspections = inspections;
    this.focuses = focuses;
    this.notices = notices;
    this.access = access;
  }

  @Transactional(readOnly = true)
  public List<Notice> listNotices(long inspectionId) {
    return notices.findNotices(requireAccessibleFocus(inspectionId), null);
  }

  @Transactional(readOnly = true)
  public List<Evidence> listEvidence(long inspectionId) {
    return notices.evidenceOptions(requireAccessibleFocus(inspectionId));
  }

  @Transactional(readOnly = true)
  public Notice getNotice(long inspectionId, long noticeId) {
    return requireNotice(requireAccessibleFocus(inspectionId), noticeId);
  }

  @Transactional(readOnly = true)
  public NoticeEvent getEvent(long inspectionId, long noticeId, long version) {
    return requireNotice(requireAccessibleFocus(inspectionId), noticeId).events().stream()
      .filter(event -> event.version() == version).findFirst()
      .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Etapa del aviso no encontrada"));
  }

  @Transactional
  public Notice createNotice(long inspectionId, CreateNotice request) {
    var inspection = inspections.lockedInspection(inspectionId);
    long focusId = focuses.findFocusId(inspectionId);
    if (focusId != inspectionId) {
      focuses.lockFocus(focusId);
    }
    long userId = access.userId();
    List<EvidenceSelection> selected = request.evidence() == null ? List.of() : request.evidence();
    var previousId = notices.findDraftId(focusId, request.requestId());
    if (previousId.isPresent()) {
      var previous = requireNotice(focusId, previousId.get());
      if (previous.inspectionId() == inspectionId && previous.createdByUserId() == userId
        && previous.cause().equals(request.cause().strip()) && previous.authority().equals(request.authority().strip())
        && previous.protocol().equals(request.protocol().strip()) && previous.protocolVersion().equals(request.protocolVersion().strip())
        && previous.evidence().stream().map(Evidence::selection).toList().equals(selected)) {
        return previous;
      }
      throw conflict("El identificador de solicitud corresponde a otro aviso");
    }
    inspections.requireWritable(inspection);
    if (inspection.resolved() || inspection.assessmentStatus() != InspectionDtos.AssessmentStatus.SUSPECTED) {
      throw conflict("Para abrir un aviso se requiere una sospecha vigente");
    }
    var evidence = resolveEvidence(focusId, selected);
    long noticeId = notices.createNotice(focusId, inspection, userId, request, evidence, recordedTime());
    return requireNotice(focusId, noticeId);
  }

  @Transactional
  public Notice recordEvent(long inspectionId, long noticeId, RecordNoticeEvent input) {
    var inspection = inspections.lockedInspection(inspectionId);
    requireActionPermission(inspection.farmId(), input.action());
    long focusId = focuses.findFocusId(inspectionId);
    if (!notices.lockNotice(focusId, noticeId)) {
      throw noticeNotFound();
    }
    var notice = requireNotice(focusId, noticeId);
    long userId = access.userId();
    var request = new RecordNoticeEvent(input.requestId(), input.version(), input.action(),
      optionalText(input.reason()), optionalText(input.channel()), input.occurredAt(), optionalText(input.receiptReference()));

    var replay = notices.findPreviousEvent(noticeId, request.requestId());
    if (replay.isPresent()) {
      var event = notice.events().stream().filter(item -> item.version() == replay.get().version()).findFirst().orElseThrow();
      if (event.version() - 1 == request.version() && event.inspectionId() == inspectionId
        && event.recordedByUserId() == userId && event.action() == request.action()
        && Objects.equals(event.reason(), request.reason()) && Objects.equals(event.channel(), request.channel())
        && Objects.equals(event.receiptReference(), request.receiptReference())
        && Objects.equals(replay.get().externalAt(), request.occurredAt())) {
        return notice;
      }
      throw conflict("El identificador de solicitud corresponde a otra actuación");
    }

    inspections.requireWritable(inspection);
    if (notice.version() != request.version()) {
      throw conflict("El expediente cambió. Actualiza su historial antes de continuar");
    }
    requireTransition(notice.status(), request.action());
    Instant recordedAt = recordedTime();
    validateEvent(notice, request, recordedAt);
    notices.appendEvent(noticeId, inspectionId, userId, request, recordedAt);
    return requireNotice(focusId, noticeId);
  }

  private List<Evidence> resolveEvidence(long focusId, List<EvidenceSelection> selected) {
    if (selected.isEmpty()) {
      return List.of();
    }
    if (new HashSet<>(selected).size() != selected.size()) {
      throw invalid("Cada evidencia debe aparecer una sola vez");
    }
    var options = notices.evidenceOptions(focusId).stream()
      .collect(Collectors.toMap(Evidence::selection, Function.identity()));
    return selected.stream().map(selection -> {
      var evidence = options.get(selection);
      if (evidence == null) {
        throw invalid("Selecciona evidencias que pertenezcan al foco");
      }
      return evidence;
    }).toList();
  }

  private void requireActionPermission(long farmId, NoticeAction action) {
    switch (action) {
      case RECOMMEND, DISMISS -> access.requireAgronomic(farmId);
      case AUTHORIZE, SEND, ACKNOWLEDGE, CANCEL -> access.require(farmId, true);
    }
  }

  private static void requireTransition(NoticeStatus status, NoticeAction action) {
    boolean allowed = switch (action) {
      case RECOMMEND, DISMISS -> status == NoticeStatus.DRAFT;
      case AUTHORIZE -> status == NoticeStatus.RECOMMENDED;
      case SEND -> status == NoticeStatus.AUTHORIZED;
      case ACKNOWLEDGE -> status == NoticeStatus.SENT;
      case CANCEL -> status == NoticeStatus.DRAFT || status == NoticeStatus.RECOMMENDED || status == NoticeStatus.AUTHORIZED;
    };
    if (!allowed) {
      throw conflict("La etapa solicitada no corresponde al estado actual del aviso");
    }
  }

  private static void validateEvent(Notice notice, RecordNoticeEvent request, Instant recordedAt) {
    var action = request.action();
    if (request.reason() == null && (action == NoticeAction.RECOMMEND || action == NoticeAction.DISMISS || action == NoticeAction.CANCEL)) {
      throw invalid("Indica el motivo de la decisión en reason");
    }
    if ((action == NoticeAction.SEND) != (request.channel() != null)) {
      throw invalid("Indica el canal exclusivamente al registrar el envío");
    }
    if (action == NoticeAction.ACKNOWLEDGE && request.receiptReference() == null) {
      throw invalid("La referencia del acuse o número de radicado es obligatoria");
    }
    boolean external = action == NoticeAction.SEND || action == NoticeAction.ACKNOWLEDGE;
    if (!external && (request.occurredAt() != null || request.receiptReference() != null)) {
      throw invalid("La fecha externa y el radicado solo se registran en el envío o el acuse");
    }
    Instant externalAt = request.occurredAt();
    if (externalAt != null) {
      Instant previous = notice.events().isEmpty() ? notice.createdAt() : notice.events().get(notice.events().size() - 1).occurredAt();
      if (externalAt.isBefore(previous) || externalAt.isAfter(recordedAt) || externalAt.getNano() % 1000 != 0) {
        throw invalid("La fecha debe estar entre la etapa anterior y el momento actual, con hasta seis decimales de segundo");
      }
    }
  }

  private long requireAccessibleFocus(long inspectionId) {
    inspections.get(inspectionId);
    return focuses.findFocusId(inspectionId);
  }

  private Notice requireNotice(long focusId, long noticeId) {
    return notices.findNotices(focusId, noticeId).stream().findFirst().orElseThrow(InspectionNoticeService::noticeNotFound);
  }

  private static Instant recordedTime() {
    return Instant.now().truncatedTo(ChronoUnit.MICROS);
  }

  private static String optionalText(String value) {
    return value == null || value.isBlank() ? null : value.strip();
  }

  private static ResponseStatusException noticeNotFound() {
    return new ResponseStatusException(HttpStatus.NOT_FOUND, "Aviso no encontrado en el foco");
  }

  private static ResponseStatusException invalid(String message) {
    return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
  }

  private static ResponseStatusException conflict(String message) {
    return new ResponseStatusException(HttpStatus.CONFLICT, message);
  }
}
