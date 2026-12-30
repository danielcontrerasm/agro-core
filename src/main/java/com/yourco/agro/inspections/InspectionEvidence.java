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
@Table(name = "inspection_evidence")
@DynamicInsert
public class InspectionEvidence {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "inspection_id", nullable = false)
  private Long inspectionId;

  @Column(name = "treatment_id")
  private Long treatmentId;

  @Column(name = "kind", nullable = false, length = 20)
  private String kind;

  @Column(name = "s3_key", nullable = false, length = 1024)
  private String s3Key;

  @Column(name = "content_type", length = 150)
  private String contentType;

  @Column(name = "created_by_user_id", nullable = false)
  private Long createdByUserId;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt = Instant.now();

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getInspectionId() { return inspectionId; }
  public void setInspectionId(Long inspectionId) { this.inspectionId = inspectionId; }

  public Long getTreatmentId() { return treatmentId; }
  public void setTreatmentId(Long treatmentId) { this.treatmentId = treatmentId; }

  public String getKind() { return kind; }
  public void setKind(String kind) { this.kind = kind; }

  public String getS3Key() { return s3Key; }
  public void setS3Key(String s3Key) { this.s3Key = s3Key; }

  public String getContentType() { return contentType; }
  public void setContentType(String contentType) { this.contentType = contentType; }

  public Long getCreatedByUserId() { return createdByUserId; }
  public void setCreatedByUserId(Long createdByUserId) { this.createdByUserId = createdByUserId; }

  public Instant getCreatedAt() { return createdAt; }
  public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
