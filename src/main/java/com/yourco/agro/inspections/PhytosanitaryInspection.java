package com.yourco.agro.inspections;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import org.hibernate.annotations.DynamicInsert;

@Entity
@Table(name = "phytosanitary_inspection")
@DynamicInsert
public class PhytosanitaryInspection {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "block_id", nullable = false)
  private Long blockId;

  @Column(name = "row_id")
  private Long rowId;

  @Column(name = "problem_code", nullable = false, length = 40)
  private String problemCode;

  @Column(name = "inspected_at", nullable = false)
  private Instant inspectedAt;

  @Column(name = "inspected_plants", nullable = false)
  private Integer inspectedPlants;

  @Column(name = "affected_plants", nullable = false)
  private Integer affectedPlants;

  @Column(name = "symptoms", nullable = false)
  private String symptoms;

  @Column(name = "severity_percent", nullable = false)
  private Double severityPercent;

  @Column(name = "severity_method", nullable = false, length = 250)
  private String severityMethod;

  @Column(name = "assessment_status", nullable = false, length = 20)
  private String assessmentStatus = "SUSPECTED";

  @Column(name = "resolved", nullable = false)
  private Boolean resolved = false;

  @Column(name = "next_visit", nullable = false)
  private LocalDate nextVisit;

  @Column(name = "created_by_user_id", nullable = false)
  private Long createdByUserId;

  @Column(name = "reviewed_by_user_id")
  private Long reviewedByUserId;

  @Column(name = "review_notes")
  private String reviewNotes;

  @Column(name = "reviewed_at")
  private Instant reviewedAt;

  @Column(name = "version", nullable = false)
  private Long version = 0L;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt = Instant.now();

  @Column(name = "canceled_at")
  private Instant canceledAt;

  @Column(name = "canceled_by_user_id")
  private Long canceledByUserId;

  @Column(name = "cancellation_reason")
  private String cancellationReason;

  @Column(name = "parent_inspection_id")
  private Long parentInspectionId;

  @Column(name = "affected_area_ha")
  private Double affectedAreaHa;

  @Column(name = "scheduled_visit_date")
  private LocalDate scheduledVisitDate;

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getBlockId() { return blockId; }
  public void setBlockId(Long blockId) { this.blockId = blockId; }

  public Long getRowId() { return rowId; }
  public void setRowId(Long rowId) { this.rowId = rowId; }

  public String getProblemCode() { return problemCode; }
  public void setProblemCode(String problemCode) { this.problemCode = problemCode; }

  public Instant getInspectedAt() { return inspectedAt; }
  public void setInspectedAt(Instant inspectedAt) { this.inspectedAt = inspectedAt; }

  public Integer getInspectedPlants() { return inspectedPlants; }
  public void setInspectedPlants(Integer inspectedPlants) { this.inspectedPlants = inspectedPlants; }

  public Integer getAffectedPlants() { return affectedPlants; }
  public void setAffectedPlants(Integer affectedPlants) { this.affectedPlants = affectedPlants; }

  public String getSymptoms() { return symptoms; }
  public void setSymptoms(String symptoms) { this.symptoms = symptoms; }

  public Double getSeverityPercent() { return severityPercent; }
  public void setSeverityPercent(Double severityPercent) { this.severityPercent = severityPercent; }

  public String getSeverityMethod() { return severityMethod; }
  public void setSeverityMethod(String severityMethod) { this.severityMethod = severityMethod; }

  public String getAssessmentStatus() { return assessmentStatus; }
  public void setAssessmentStatus(String assessmentStatus) { this.assessmentStatus = assessmentStatus; }

  public Boolean getResolved() { return resolved; }
  public void setResolved(Boolean resolved) { this.resolved = resolved; }

  public LocalDate getNextVisit() { return nextVisit; }
  public void setNextVisit(LocalDate nextVisit) { this.nextVisit = nextVisit; }

  public Long getCreatedByUserId() { return createdByUserId; }
  public void setCreatedByUserId(Long createdByUserId) { this.createdByUserId = createdByUserId; }

  public Long getReviewedByUserId() { return reviewedByUserId; }
  public void setReviewedByUserId(Long reviewedByUserId) { this.reviewedByUserId = reviewedByUserId; }

  public String getReviewNotes() { return reviewNotes; }
  public void setReviewNotes(String reviewNotes) { this.reviewNotes = reviewNotes; }

  public Instant getReviewedAt() { return reviewedAt; }
  public void setReviewedAt(Instant reviewedAt) { this.reviewedAt = reviewedAt; }

  public Long getVersion() { return version; }
  public void setVersion(Long version) { this.version = version; }

  public Instant getCreatedAt() { return createdAt; }
  public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

  public Instant getCanceledAt() { return canceledAt; }
  public void setCanceledAt(Instant canceledAt) { this.canceledAt = canceledAt; }

  public Long getCanceledByUserId() { return canceledByUserId; }
  public void setCanceledByUserId(Long canceledByUserId) { this.canceledByUserId = canceledByUserId; }

  public String getCancellationReason() { return cancellationReason; }
  public void setCancellationReason(String cancellationReason) { this.cancellationReason = cancellationReason; }

  public Long getParentInspectionId() { return parentInspectionId; }
  public void setParentInspectionId(Long parentInspectionId) { this.parentInspectionId = parentInspectionId; }

  public Double getAffectedAreaHa() { return affectedAreaHa; }
  public void setAffectedAreaHa(Double affectedAreaHa) { this.affectedAreaHa = affectedAreaHa; }

  public LocalDate getScheduledVisitDate() { return scheduledVisitDate; }
  public void setScheduledVisitDate(LocalDate scheduledVisitDate) { this.scheduledVisitDate = scheduledVisitDate; }
}
