package com.yourco.agro.fertilization;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.DynamicInsert;

@Entity
@Table(name = "nutrient_analysis_review")
@DynamicInsert
public class NutrientAnalysisReview {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "analysis_id", nullable = false)
  private Long analysisId;

  @Column(name = "decision", nullable = false, length = 30)
  private String decision;

  @Column(name = "notes", nullable = false, length = 4000)
  private String notes;

  @Column(name = "reviewed_by", nullable = false)
  private Long reviewedBy;

  @Column(name = "reviewed_at", nullable = false)
  private Instant reviewedAt = Instant.now();

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getAnalysisId() { return analysisId; }
  public void setAnalysisId(Long analysisId) { this.analysisId = analysisId; }

  public String getDecision() { return decision; }
  public void setDecision(String decision) { this.decision = decision; }

  public String getNotes() { return notes; }
  public void setNotes(String notes) { this.notes = notes; }

  public Long getReviewedBy() { return reviewedBy; }
  public void setReviewedBy(Long reviewedBy) { this.reviewedBy = reviewedBy; }

  public Instant getReviewedAt() { return reviewedAt; }
  public void setReviewedAt(Instant reviewedAt) { this.reviewedAt = reviewedAt; }
}
