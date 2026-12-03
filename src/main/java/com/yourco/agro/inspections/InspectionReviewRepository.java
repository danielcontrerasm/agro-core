package com.yourco.agro.inspections;

import com.yourco.agro.persistence.JpaSql;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Repository;

@Repository
public class InspectionReviewRepository {
  private final JpaSql queries;

  public InspectionReviewRepository(JpaSql queries) {
    this.queries = queries;
  }

  boolean updateAssessment(long inspectionId, InspectionDtos.ReviewRequest request, long reviewerId, Instant reviewedAt) {
    return queries.execute("""
      UPDATE phytosanitary_inspection SET assessment_status = ?, resolved = ?, review_notes = ?,
        reviewed_by_user_id = ?, reviewed_at = ?, version = version + 1 WHERE id = ? AND version = ?
      """, request.assessmentStatus().name(), request.resolved(), request.reviewNotes(), reviewerId,
      reviewedAt, inspectionId, request.version()) == 1;
  }

  void appendCurrentAssessment(long inspectionId) {
    queries.execute("""
      INSERT INTO inspection_review (inspection_id, version, assessment_status, resolved, review_notes,
        reviewed_by_user_id, reviewed_at)
      SELECT id, version, assessment_status, resolved, review_notes, reviewed_by_user_id, reviewed_at
      FROM phytosanitary_inspection WHERE id = ?
      """, inspectionId);
  }

  List<InspectionDtos.Review> findHistory(long inspectionId) {
    return queries.select("""
      SELECT r.version, r.assessment_status, r.resolved, r.review_notes, r.reviewed_by_user_id,
        u.name AS reviewer_name, r.reviewed_at
      FROM inspection_review r LEFT JOIN app_user u ON u.id = r.reviewed_by_user_id
      WHERE r.inspection_id = ? ORDER BY r.version DESC
      """, row -> new InspectionDtos.Review(row.longValue("version"),
      InspectionDtos.AssessmentStatus.valueOf(row.text("assessment_status")), row.booleanValue("resolved"),
      row.text("review_notes"), row.value("reviewed_by_user_id", Long.class), row.text("reviewer_name"),
      row.instant("reviewed_at")), inspectionId);
  }
}
