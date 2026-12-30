package com.yourco.agro.inspections;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.DynamicInsert;

@Entity
@Table(name = "inspection_laboratory_result")
@DynamicInsert
public class InspectionLaboratoryResult {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "inspection_id", nullable = false)
  private Long inspectionId;

  @Column(name = "request_id")
  private UUID requestId;

  @Column(name = "sample_reference", nullable = false, length = 120)
  private String sampleReference;

  @Column(name = "laboratory", nullable = false, length = 200)
  private String laboratory;

  @Column(name = "sampled_on", nullable = false)
  private LocalDate sampledOn;

  @Column(name = "result_on", nullable = false)
  private LocalDate resultOn;

  @Column(name = "outcome", nullable = false, length = 20)
  private String outcome;

  @Column(name = "notes")
  private String notes;

  @Column(name = "report_reference", length = 1024)
  private String reportReference;

  @Column(name = "created_by_user_id", nullable = false)
  private Long createdByUserId;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt = Instant.now();

  @Column(name = "sample_id")
  private Long sampleId;

  @Column(name = "sample_linked_by_user_id")
  private Long sampleLinkedByUserId;

  @Column(name = "sample_linked_at")
  private Instant sampleLinkedAt;

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getInspectionId() { return inspectionId; }
  public void setInspectionId(Long inspectionId) { this.inspectionId = inspectionId; }

  public UUID getRequestId() { return requestId; }
  public void setRequestId(UUID requestId) { this.requestId = requestId; }

  public String getSampleReference() { return sampleReference; }
  public void setSampleReference(String sampleReference) { this.sampleReference = sampleReference; }

  public String getLaboratory() { return laboratory; }
  public void setLaboratory(String laboratory) { this.laboratory = laboratory; }

  public LocalDate getSampledOn() { return sampledOn; }
  public void setSampledOn(LocalDate sampledOn) { this.sampledOn = sampledOn; }

  public LocalDate getResultOn() { return resultOn; }
  public void setResultOn(LocalDate resultOn) { this.resultOn = resultOn; }

  public String getOutcome() { return outcome; }
  public void setOutcome(String outcome) { this.outcome = outcome; }

  public String getNotes() { return notes; }
  public void setNotes(String notes) { this.notes = notes; }

  public String getReportReference() { return reportReference; }
  public void setReportReference(String reportReference) { this.reportReference = reportReference; }

  public Long getCreatedByUserId() { return createdByUserId; }
  public void setCreatedByUserId(Long createdByUserId) { this.createdByUserId = createdByUserId; }

  public Instant getCreatedAt() { return createdAt; }
  public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

  public Long getSampleId() { return sampleId; }
  public void setSampleId(Long sampleId) { this.sampleId = sampleId; }

  public Long getSampleLinkedByUserId() { return sampleLinkedByUserId; }
  public void setSampleLinkedByUserId(Long sampleLinkedByUserId) { this.sampleLinkedByUserId = sampleLinkedByUserId; }

  public Instant getSampleLinkedAt() { return sampleLinkedAt; }
  public void setSampleLinkedAt(Instant sampleLinkedAt) { this.sampleLinkedAt = sampleLinkedAt; }
}
