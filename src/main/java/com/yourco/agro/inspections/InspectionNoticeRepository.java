package com.yourco.agro.inspections;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import static com.yourco.agro.inspections.InspectionNoticeDtos.*;

interface InspectionNoticeRepository extends JpaRepository<InspectionFormalNotice, Long> {
  record PreviousEvent(Long version, Instant externalAt) {}

  // The evidence kinds and identifiers are compared as text, as the notice stores and returns them.
  @Query("""
    with visits as (
      select i.id as id from PhytosanitaryInspection i where i.id = :focusId
      union all
      select child.id as id from PhytosanitaryInspection child join visits v on child.parentInspectionId = v.id
    ),
    options as (
      select 'PHOTO' as kind, p.id as sourceId, p.inspectionId as inspectionId, p.originalName as label
      from PhotoAsset p join visits v on v.id = p.inspectionId
      union all
      select 'EVIDENCE' as kind, cast(e.id as String) as sourceId, e.inspectionId as inspectionId, e.s3Key as label
      from InspectionEvidence e join visits v on v.id = e.inspectionId
      union all
      select 'LAB_RESULT' as kind, cast(r.id as String) as sourceId, r.inspectionId as inspectionId,
        cast(concat_ws(' · ', r.sampleReference, r.laboratory, cast(r.resultOn as String), report.originalName)
          as String) as label
      from InspectionLaboratoryResult r join visits v on v.id = r.inspectionId
      left join InspectionLaboratoryReport report on report.resultId = r.id
    )
    select new com.yourco.agro.inspections.InspectionNoticeRepository$EvidenceView(
      o.kind, o.sourceId, o.inspectionId, o.label)
    from options o order by o.inspectionId, o.kind, o.sourceId
    """)
  List<EvidenceView> findEvidenceOptions(@Param("focusId") Long focusId);

  @Query("""
    select new com.yourco.agro.inspections.InspectionNoticeRepository$NoticeView(n.id, n.focusId, n.inspectionId,
      n.blockId, n.rowId, n.problemCode, r.id, n.focusRevisionVersion, n.cause, n.authority, n.protocol,
      n.protocolVersion, n.createdAt, n.createdByUserId, u.name)
    from InspectionFormalNotice n join AppUser u on u.id = n.createdByUserId
    left join InspectionFocusRevision r on r.focusId = n.focusId and r.version = n.focusRevisionVersion
    where n.focusId = :focusId and (:noticeId is null or n.id = :noticeId)
    order by n.createdAt desc, n.id desc
    """)
  List<NoticeView> findNoticeViews(@Param("focusId") Long focusId, @Param("noticeId") Long noticeId);

  @Query("""
    select new com.yourco.agro.inspections.InspectionNoticeRepository$NoticeEvidenceView(e.noticeId,
      case when e.photoId is not null then 'PHOTO' when e.evidenceId is not null then 'EVIDENCE' else 'LAB_RESULT' end,
      coalesce(e.photoId, cast(e.evidenceId as String), cast(e.resultId as String)), e.inspectionId, e.label)
    from InspectionNoticeEvidence e join InspectionFormalNotice n on n.id = e.noticeId
    where n.focusId = :focusId and (:noticeId is null or n.id = :noticeId)
    order by e.noticeId, e.position
    """)
  List<NoticeEvidenceView> findNoticeEvidence(@Param("focusId") Long focusId, @Param("noticeId") Long noticeId);

  @Query("""
    select new com.yourco.agro.inspections.InspectionNoticeRepository$NoticeEventView(e.noticeId, e.id, e.version,
      e.inspectionId, e.action, e.reason, e.channel, coalesce(e.externalAt, e.recordedAt), e.receiptReference,
      e.recordedAt, e.recordedByUserId, u.name)
    from InspectionNoticeEvent e join InspectionFormalNotice n on n.id = e.noticeId
    join AppUser u on u.id = e.recordedByUserId
    where n.focusId = :focusId and (:noticeId is null or n.id = :noticeId)
    order by e.noticeId, e.version
    """)
  List<NoticeEventView> findNoticeEvents(@Param("focusId") Long focusId, @Param("noticeId") Long noticeId);

  @Query("select n.id from InspectionFormalNotice n where n.focusId = :focusId and n.requestId = :requestId")
  Optional<Long> findDraftId(@Param("focusId") Long focusId, @Param("requestId") UUID requestId);

  @Query("select max(r.version) from InspectionFocusRevision r where r.focusId = :focusId")
  Long findFocusRevisionVersion(@Param("focusId") Long focusId);

  @Modifying(flushAutomatically = true)
  @Query("""
    insert into InspectionNoticeEvidence (noticeId, position, inspectionId, label, photoId, evidenceId, resultId)
    values (:noticeId, :position, :inspectionId, :label, :photoId, :evidenceId, :resultId)
    """)
  int insertEvidence(@Param("noticeId") Long noticeId, @Param("position") Integer position,
                     @Param("inspectionId") Long inspectionId, @Param("label") String label,
                     @Param("photoId") String photoId, @Param("evidenceId") Long evidenceId,
                     @Param("resultId") Long resultId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select n.id from InspectionFormalNotice n where n.focusId = :focusId and n.id = :noticeId")
  Optional<Long> findLockedNoticeId(@Param("focusId") Long focusId, @Param("noticeId") Long noticeId);

  @Query("""
    select new com.yourco.agro.inspections.InspectionNoticeRepository$PreviousEvent(e.version, e.externalAt)
    from InspectionNoticeEvent e where e.noticeId = :noticeId and e.requestId = :requestId
    """)
  Optional<PreviousEvent> findPreviousEvent(@Param("noticeId") Long noticeId, @Param("requestId") UUID requestId);

  @Modifying(flushAutomatically = true)
  @Query("""
    insert into InspectionNoticeEvent (noticeId, inspectionId, requestId, version, action, reason, channel,
      receiptReference, externalAt, recordedAt, recordedByUserId)
    values (:noticeId, :inspectionId, :requestId, :version, :action, :reason, :channel, :receiptReference,
      :externalAt, :recordedAt, :userId)
    """)
  int insertEvent(@Param("noticeId") Long noticeId, @Param("inspectionId") Long inspectionId,
                  @Param("requestId") UUID requestId, @Param("version") Long version, @Param("action") String action,
                  @Param("reason") String reason, @Param("channel") String channel,
                  @Param("receiptReference") String receiptReference, @Param("externalAt") Instant externalAt,
                  @Param("recordedAt") Instant recordedAt, @Param("userId") Long userId);

  default List<Evidence> evidenceOptions(long focusId) {
    return findEvidenceOptions(focusId).stream().map(EvidenceView::toEvidence).toList();
  }

  default List<Notice> findNotices(long focusId, Long noticeId) {
    var headers = findNoticeViews(focusId, noticeId);
    if (headers.isEmpty()) {
      return List.of();
    }
    var evidence = findNoticeEvidence(focusId, noticeId).stream().collect(Collectors.groupingBy(
      NoticeEvidenceView::noticeId, Collectors.mapping(NoticeEvidenceView::toEvidence, Collectors.toList())));
    var history = findNoticeEvents(focusId, noticeId).stream().collect(Collectors.groupingBy(
      NoticeEventView::noticeId, Collectors.mapping(NoticeEventView::toEvent, Collectors.toList())));
    return headers.stream().map(header -> {
      var events = history.getOrDefault(header.id(), List.of());
      var latest = events.isEmpty() ? null : events.get(events.size() - 1);
      return new Notice(header.id(), header.focusId(), header.inspectionId(), header.blockId(), header.rowId(),
        header.problemCode(), header.focusRevisionId(), header.focusRevisionVersion(), header.cause(),
        header.authority(), header.protocol(), header.protocolVersion(),
        latest == null ? NoticeStatus.DRAFT : latest.statusAfter(), latest == null ? 0 : latest.version(),
        header.createdAt(), header.createdByUserId(), header.createdByName(),
        evidence.getOrDefault(header.id(), List.of()), events);
    }).toList();
  }

  default long createNotice(long focusId, InspectionDtos.Inspection inspection, long userId, CreateNotice request,
                            List<Evidence> evidence, Instant recordedAt) {
    var notice = new InspectionFormalNotice();
    notice.setFocusId(focusId);
    notice.setInspectionId(inspection.id());
    notice.setRequestId(request.requestId());
    notice.setBlockId(inspection.blockId());
    notice.setRowId(inspection.rowId());
    notice.setProblemCode(inspection.problemCode());
    notice.setFocusRevisionVersion(findFocusRevisionVersion(focusId));
    notice.setCause(request.cause().strip());
    notice.setAuthority(request.authority().strip());
    notice.setProtocol(request.protocol().strip());
    notice.setProtocolVersion(request.protocolVersion().strip());
    notice.setCreatedAt(recordedAt);
    notice.setCreatedByUserId(userId);
    long id = saveAndFlush(notice).getId();
    for (int position = 0; position < evidence.size(); position++) {
      var item = evidence.get(position);
      insertEvidence(id, position, item.inspectionId(), item.label(),
        item.kind() == EvidenceKind.PHOTO ? item.sourceId() : null,
        item.kind() == EvidenceKind.EVIDENCE ? Long.valueOf(item.sourceId()) : null,
        item.kind() == EvidenceKind.LAB_RESULT ? Long.valueOf(item.sourceId()) : null);
    }
    return id;
  }

  default boolean lockNotice(long focusId, long noticeId) {
    return findLockedNoticeId(focusId, noticeId).isPresent();
  }

  default void appendEvent(long noticeId, long inspectionId, long userId, RecordNoticeEvent request,
                           Instant recordedAt) {
    insertEvent(noticeId, inspectionId, request.requestId(), request.version() + 1, request.action().name(),
      request.reason(), request.channel(), request.receiptReference(), request.occurredAt(), recordedAt, userId);
  }

  record EvidenceView(String kind, String sourceId, Long inspectionId, String label) {
    Evidence toEvidence() {
      return new Evidence(EvidenceKind.valueOf(kind), sourceId, inspectionId, label);
    }
  }

  record NoticeView(Long id, Long focusId, Long inspectionId, Long blockId, Long rowId, String problemCode,
                    Long focusRevisionId, Long focusRevisionVersion, String cause, String authority,
                    String protocol, String protocolVersion, Instant createdAt, Long createdByUserId,
                    String createdByName) {}

  record NoticeEvidenceView(Long noticeId, String kind, String sourceId, Long inspectionId, String label) {
    Evidence toEvidence() {
      return new Evidence(EvidenceKind.valueOf(kind), sourceId, inspectionId, label);
    }
  }

  record NoticeEventView(Long noticeId, Long id, Long version, Long inspectionId, String action, String reason,
                         String channel, Instant occurredAt, String receiptReference, Instant recordedAt,
                         Long recordedByUserId, String recordedByName) {
    NoticeEvent toEvent() {
      return new NoticeEvent(id, version, inspectionId, NoticeAction.valueOf(action), reason, channel, occurredAt,
        receiptReference, recordedAt, recordedByUserId, recordedByName);
    }
  }
}
