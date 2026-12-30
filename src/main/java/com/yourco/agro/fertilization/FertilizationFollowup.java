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
@Table(name = "fertilization_followup")
@DynamicInsert
public class FertilizationFollowup {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "plan_id", nullable = false)
  private Long planId;

  @Column(name = "analysis_id")
  private Long analysisId;

  @Column(name = "observations", nullable = false, length = 4000)
  private String observations;

  @Column(name = "reviewed_by", nullable = false)
  private Long reviewedBy;

  @Column(name = "reviewed_at", nullable = false)
  private Instant reviewedAt = Instant.now();

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getPlanId() { return planId; }
  public void setPlanId(Long planId) { this.planId = planId; }

  public Long getAnalysisId() { return analysisId; }
  public void setAnalysisId(Long analysisId) { this.analysisId = analysisId; }

  public String getObservations() { return observations; }
  public void setObservations(String observations) { this.observations = observations; }

  public Long getReviewedBy() { return reviewedBy; }
  public void setReviewedBy(Long reviewedBy) { this.reviewedBy = reviewedBy; }

  public Instant getReviewedAt() { return reviewedAt; }
  public void setReviewedAt(Instant reviewedAt) { this.reviewedAt = reviewedAt; }
}
