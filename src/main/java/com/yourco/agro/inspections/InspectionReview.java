package com.yourco.agro.inspections;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import org.hibernate.annotations.DynamicInsert;

@Entity
@Table(name = "inspection_review")
@DynamicInsert
@IdClass(InspectionReview.Key.class)
public class InspectionReview {
  @Id
  @Column(name = "inspection_id", nullable = false)
  private Long inspectionId;

  @Id
  @Column(name = "version", nullable = false)
  private Long version;

  @Column(name = "assessment_status", nullable = false, length = 20)
  private String assessmentStatus;

  @Column(name = "resolved", nullable = false)
  private Boolean resolved;

  @Column(name = "review_notes")
  private String reviewNotes;

  @Column(name = "reviewed_by_user_id")
  private Long reviewedByUserId;

  @Column(name = "reviewed_at")
  private Instant reviewedAt;

  public Long getInspectionId() { return inspectionId; }
  public void setInspectionId(Long inspectionId) { this.inspectionId = inspectionId; }

  public Long getVersion() { return version; }
  public void setVersion(Long version) { this.version = version; }

  public String getAssessmentStatus() { return assessmentStatus; }
  public void setAssessmentStatus(String assessmentStatus) { this.assessmentStatus = assessmentStatus; }

  public Boolean getResolved() { return resolved; }
  public void setResolved(Boolean resolved) { this.resolved = resolved; }

  public String getReviewNotes() { return reviewNotes; }
  public void setReviewNotes(String reviewNotes) { this.reviewNotes = reviewNotes; }

  public Long getReviewedByUserId() { return reviewedByUserId; }
  public void setReviewedByUserId(Long reviewedByUserId) { this.reviewedByUserId = reviewedByUserId; }

  public Instant getReviewedAt() { return reviewedAt; }
  public void setReviewedAt(Instant reviewedAt) { this.reviewedAt = reviewedAt; }

  public static class Key implements Serializable {
    private Long inspectionId;
    private Long version;

    protected Key() {
    }

    public Key(Long inspectionId, Long version) {
      this.inspectionId = inspectionId;
      this.version = version;
    }

    public Long getInspectionId() { return inspectionId; }
    public Long getVersion() { return version; }

    @Override
    public boolean equals(Object other) {
      return other instanceof Key key && Objects.equals(inspectionId, key.inspectionId) && Objects.equals(version, key.version);
    }

    @Override
    public int hashCode() {
      return Objects.hash(inspectionId, version);
    }
  }
}
