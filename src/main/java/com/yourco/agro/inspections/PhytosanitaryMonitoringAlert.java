package com.yourco.agro.inspections;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.DynamicInsert;

@Entity
@Table(name = "phytosanitary_monitoring_alert")
@DynamicInsert
public class PhytosanitaryMonitoringAlert {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "plan_id", nullable = false)
  private Long planId;

  @Column(name = "inspection_id", nullable = false)
  private Long inspectionId;

  @Column(name = "incidence_percent", nullable = false)
  private Double incidencePercent;

  @Column(name = "threshold_percent", nullable = false)
  private Double thresholdPercent;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt = Instant.now();

  @Column(name = "reviewed_by_user_id")
  private Long reviewedByUserId;

  @Column(name = "review_notes")
  private String reviewNotes;

  @Column(name = "reviewed_at")
  private Instant reviewedAt;

  @Column(name = "version", nullable = false)
  private Long version = 0L;

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getPlanId() { return planId; }
  public void setPlanId(Long planId) { this.planId = planId; }

  public Long getInspectionId() { return inspectionId; }
  public void setInspectionId(Long inspectionId) { this.inspectionId = inspectionId; }

  public Double getIncidencePercent() { return incidencePercent; }
  public void setIncidencePercent(Double incidencePercent) { this.incidencePercent = incidencePercent; }

  public Double getThresholdPercent() { return thresholdPercent; }
  public void setThresholdPercent(Double thresholdPercent) { this.thresholdPercent = thresholdPercent; }

  public Instant getCreatedAt() { return createdAt; }
  public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

  public Long getReviewedByUserId() { return reviewedByUserId; }
  public void setReviewedByUserId(Long reviewedByUserId) { this.reviewedByUserId = reviewedByUserId; }

  public String getReviewNotes() { return reviewNotes; }
  public void setReviewNotes(String reviewNotes) { this.reviewNotes = reviewNotes; }

  public Instant getReviewedAt() { return reviewedAt; }
  public void setReviewedAt(Instant reviewedAt) { this.reviewedAt = reviewedAt; }

  public Long getVersion() { return version; }
  public void setVersion(Long version) { this.version = version; }
}
