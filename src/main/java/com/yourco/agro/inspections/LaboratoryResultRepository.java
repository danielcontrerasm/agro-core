package com.yourco.agro.inspections;

import com.yourco.agro.persistence.JpaSql;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.yourco.agro.inspections.InspectionLaboratoryDtos.*;

@Repository
public class LaboratoryResultRepository {
  record Sample(long id, String reference, Instant collectedAt, Instant receivedAt) {}

  private static final String SELECT = """
    SELECT r.*, u.name AS created_by_name, d.original_name, d.size_bytes, d.uploaded_at,
      d.uploaded_by_user_id, uploader.name AS uploaded_by_name
    FROM inspection_laboratory_result r JOIN app_user u ON u.id = r.created_by_user_id
    LEFT JOIN inspection_laboratory_report d ON d.result_id = r.id
    LEFT JOIN app_user uploader ON uploader.id = d.uploaded_by_user_id
    """;
  private final JpaSql queries;

  LaboratoryResultRepository(JpaSql queries) {
    this.queries = queries;
  }

  List<LaboratoryResult> listForInspection(long inspectionId) {
    return queries.select(SELECT + " WHERE r.inspection_id = ? ORDER BY r.result_on DESC, r.id DESC",
      this::map, inspectionId);
  }

  List<LaboratoryResult> listForSample(long sampleId) {
    return queries.select(SELECT + " WHERE r.sample_id = ? ORDER BY r.result_on DESC, r.id DESC",
      this::map, sampleId);
  }

  Optional<LaboratoryResult> findResult(long inspectionId, long resultId) {
    return queries.select(SELECT + " WHERE r.inspection_id = ? AND r.id = ?",
      this::map, inspectionId, resultId).stream().findFirst();
  }

  Optional<LaboratoryResult> findRequest(long inspectionId, UUID requestId) {
    return queries.select(SELECT + " WHERE r.inspection_id = ? AND r.request_id = ?",
      this::map, inspectionId, requestId).stream().findFirst();
  }

  Optional<Sample> findSample(long focusId, long sampleId) {
    return queries.select("""
      SELECT s.id, s.reference, s.collected_at, e.occurred_at AS received_at
      FROM inspection_focus_sample s LEFT JOIN inspection_sample_custody_event e
        ON s.id = e.sample_id AND e.type = 'RECEIVED'
      WHERE s.focus_id = ? AND s.id = ?
      """, row -> new Sample(row.longValue("id"), row.text("reference"), row.instant("collected_at"),
      row.instant("received_at")), focusId, sampleId).stream().findFirst();
  }

  long insert(long inspectionId, RecordResult result, long userId) {
    return queries.insert("""
      INSERT INTO inspection_laboratory_result (inspection_id, request_id, sample_reference, laboratory,
        sampled_on, result_on, outcome, notes, report_reference, created_by_user_id)
      VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
      """, inspectionId, result.requestId(), result.sampleReference(), result.laboratory(), result.sampledOn(),
      result.resultOn(), result.outcome().name(), result.notes(), result.reportReference(), userId);
  }

  void linkSample(long resultId, long sampleId, long userId) {
    queries.execute("""
      UPDATE inspection_laboratory_result SET sample_id = ?, sample_linked_by_user_id = ?,
        sample_linked_at = CURRENT_TIMESTAMP WHERE id = ?
      """, sampleId, userId, resultId);
  }

  void storeReport(long resultId, String originalName, byte[] bytes, long userId) {
    queries.execute("""
      INSERT INTO inspection_laboratory_report (result_id, original_name, size_bytes, document_bytes, uploaded_by_user_id)
      VALUES (?, ?, ?, ?, ?)
      """, resultId, originalName, bytes.length, bytes, userId);
  }

  byte[] readReport(long resultId) {
    return queries.value("SELECT document_bytes FROM inspection_laboratory_report WHERE result_id = ?", byte[].class, resultId);
  }

  private LaboratoryResult map(JpaSql.Row row) {
    var report = row.instant("uploaded_at") == null ? null : new Report(row.text("original_name"),
      row.intValue("size_bytes"), row.longValue("uploaded_by_user_id"), row.text("uploaded_by_name"), row.instant("uploaded_at"));
    return new LaboratoryResult(row.longValue("id"), row.longValue("inspection_id"), row.text("sample_reference"),
      row.text("laboratory"), row.date("sampled_on"), row.date("result_on"), Outcome.valueOf(row.text("outcome")),
      row.text("notes"), row.text("report_reference"), row.longValue("created_by_user_id"), row.text("created_by_name"),
      row.instant("created_at"), row.value("sample_id", Long.class), row.value("sample_linked_by_user_id", Long.class),
      row.instant("sample_linked_at"), report);
  }
}
