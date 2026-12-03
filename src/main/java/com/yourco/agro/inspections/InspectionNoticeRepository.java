package com.yourco.agro.inspections;

import com.yourco.agro.persistence.JpaSql;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Repository;

import static com.yourco.agro.inspections.InspectionNoticeDtos.*;

@Repository
class InspectionNoticeRepository {
  record PreviousEvent(long version, Instant externalAt) {}

  private final JpaSql queries;

  InspectionNoticeRepository(JpaSql queries) {
    this.queries = queries;
  }

  List<Evidence> evidenceOptions(long focusId) {
    return queries.select("""
      WITH RECURSIVE visits AS (
        SELECT id FROM phytosanitary_inspection WHERE id = ?
        UNION ALL SELECT i.id FROM phytosanitary_inspection i JOIN visits v ON i.parent_inspection_id = v.id
      )
      SELECT 'PHOTO' AS kind, p.id AS source_id, p.inspection_id, p.original_name AS label
      FROM photo_asset p JOIN visits v ON v.id = p.inspection_id
      UNION ALL
      SELECT 'EVIDENCE', CAST(e.id AS varchar), e.inspection_id, e.s3_key
      FROM inspection_evidence e JOIN visits v ON v.id = e.inspection_id
      UNION ALL
      SELECT 'LAB_RESULT', CAST(r.id AS varchar), r.inspection_id,
        concat_ws(' · ', r.sample_reference, r.laboratory, CAST(r.result_on AS varchar), report.original_name)
      FROM inspection_laboratory_result r JOIN visits v ON v.id = r.inspection_id
      LEFT JOIN inspection_laboratory_report report ON report.result_id = r.id
      ORDER BY inspection_id, kind, source_id
      """, this::readEvidence, focusId);
  }

  private Evidence readEvidence(JpaSql.Row row) {
    return new Evidence(EvidenceKind.valueOf(row.text("kind")), row.text("source_id"),
      row.longValue("inspection_id"), row.text("label"));
  }

  List<Notice> findNotices(long focusId, Long noticeId) {
    String scope = " WHERE n.focus_id = ?";
    Object[] params = {focusId};
    if (noticeId != null) {
      scope += " AND n.id = ?";
      params = new Object[] {focusId, noticeId};
    }
    var headers = queries.select("""
      SELECT n.*, r.id AS focus_revision_id, u.name AS author_name FROM inspection_formal_notice n
      JOIN app_user u ON u.id = n.created_by_user_id
      LEFT JOIN inspection_focus_revision r ON r.focus_id = n.focus_id AND r.version = n.focus_revision_version
      """ + scope + " ORDER BY n.created_at DESC, n.id DESC", row -> row, params);
    if (headers.isEmpty()) {
      return List.of();
    }
    var evidence = queries.select("""
      SELECT e.notice_id, e.inspection_id, e.label,
        CASE WHEN e.photo_id IS NOT NULL THEN 'PHOTO' WHEN e.evidence_id IS NOT NULL THEN 'EVIDENCE' ELSE 'LAB_RESULT' END AS kind,
        COALESCE(e.photo_id, CAST(e.evidence_id AS varchar), CAST(e.result_id AS varchar)) AS source_id
      FROM inspection_notice_evidence e JOIN inspection_formal_notice n ON n.id = e.notice_id
      """ + scope + " ORDER BY e.notice_id, e.position", row -> row, params).stream().collect(
        Collectors.groupingBy(row -> row.longValue("notice_id"), Collectors.mapping(this::readEvidence, Collectors.toList())));
    var history = queries.select("""
      SELECT e.*, u.name AS author_name, COALESCE(e.external_at, e.recorded_at) AS occurred_at
      FROM inspection_notice_event e JOIN inspection_formal_notice n ON n.id = e.notice_id
      JOIN app_user u ON u.id = e.recorded_by_user_id
      """ + scope + " ORDER BY e.notice_id, e.version", row -> row, params).stream().collect(
        Collectors.groupingBy(row -> row.longValue("notice_id"), Collectors.mapping(this::readEvent, Collectors.toList())));
    return headers.stream().map(row -> {
      long id = row.longValue("id");
      var events = history.getOrDefault(id, List.of());
      var latest = events.isEmpty() ? null : events.get(events.size() - 1);
      return new Notice(id, row.longValue("focus_id"), row.longValue("inspection_id"), row.longValue("block_id"),
        row.value("row_id", Long.class), row.text("problem_code"), row.value("focus_revision_id", Long.class),
        row.value("focus_revision_version", Long.class), row.text("cause"), row.text("authority"), row.text("protocol"),
        row.text("protocol_version"), latest == null ? NoticeStatus.DRAFT : latest.statusAfter(),
        latest == null ? 0 : latest.version(), row.instant("created_at"), row.longValue("created_by_user_id"),
        row.text("author_name"), evidence.getOrDefault(id, List.of()), events);
    }).toList();
  }

  Optional<Long> findDraftId(long focusId, UUID requestId) {
    return queries.values("SELECT id FROM inspection_formal_notice WHERE focus_id = ? AND request_id = ?",
      Long.class, focusId, requestId).stream().findFirst();
  }

  long createNotice(long focusId, InspectionDtos.Inspection inspection, long userId, CreateNotice request,
    List<Evidence> evidence, Instant recordedAt) {
    long id = queries.insert("""
      INSERT INTO inspection_formal_notice(focus_id, inspection_id, request_id, block_id, row_id, problem_code,
        focus_revision_version, cause, authority, protocol, protocol_version, created_at, created_by_user_id)
      VALUES (?, ?, ?, ?, ?, ?, (SELECT MAX(version) FROM inspection_focus_revision WHERE focus_id = ?),
        ?, ?, ?, ?, ?, ?)
      """, focusId, inspection.id(), request.requestId(), inspection.blockId(), inspection.rowId(), inspection.problemCode(),
      focusId, request.cause().strip(), request.authority().strip(), request.protocol().strip(),
      request.protocolVersion().strip(), recordedAt, userId);
    for (int position = 0; position < evidence.size(); position++) {
      var item = evidence.get(position);
      queries.execute("""
        INSERT INTO inspection_notice_evidence(notice_id, position, inspection_id, label, photo_id, evidence_id, result_id)
        VALUES (?, ?, ?, ?, ?, ?, ?)
        """, id, position, item.inspectionId(), item.label(),
        item.kind() == EvidenceKind.PHOTO ? item.sourceId() : null,
        item.kind() == EvidenceKind.EVIDENCE ? Long.valueOf(item.sourceId()) : null,
        item.kind() == EvidenceKind.LAB_RESULT ? Long.valueOf(item.sourceId()) : null);
    }
    return id;
  }

  boolean lockNotice(long focusId, long noticeId) {
    return !queries.values("SELECT id FROM inspection_formal_notice WHERE focus_id = ? AND id = ? FOR UPDATE",
      Long.class, focusId, noticeId).isEmpty();
  }

  Optional<PreviousEvent> findPreviousEvent(long noticeId, UUID requestId) {
    return queries.select("SELECT version, external_at FROM inspection_notice_event WHERE notice_id = ? AND request_id = ?",
      row -> new PreviousEvent(row.longValue("version"), row.instant("external_at")), noticeId, requestId).stream().findFirst();
  }

  void appendEvent(long noticeId, long inspectionId, long userId, RecordNoticeEvent request, Instant recordedAt) {
    queries.execute("""
      INSERT INTO inspection_notice_event(notice_id, inspection_id, request_id, version, action, reason,
        channel, receipt_reference, external_at, recorded_at, recorded_by_user_id)
      VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
      """, noticeId, inspectionId, request.requestId(), request.version() + 1, request.action().name(),
      request.reason(), request.channel(), request.receiptReference(), request.occurredAt(), recordedAt, userId);
  }

  private NoticeEvent readEvent(JpaSql.Row row) {
    return new NoticeEvent(row.longValue("id"), row.longValue("version"), row.longValue("inspection_id"),
      NoticeAction.valueOf(row.text("action")), row.text("reason"), row.text("channel"), row.instant("occurred_at"),
      row.text("receipt_reference"), row.instant("recorded_at"), row.longValue("recorded_by_user_id"), row.text("author_name"));
  }
}
