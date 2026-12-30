package com.yourco.agro.inspections;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.DynamicInsert;

@Entity
@Table(name = "inspection_laboratory_report")
@DynamicInsert
public class InspectionLaboratoryReport {
  @Id
  @Column(name = "result_id", nullable = false)
  private Long resultId;

  @Column(name = "original_name", nullable = false, length = 250)
  private String originalName;

  @Column(name = "size_bytes", nullable = false)
  private Integer sizeBytes;

  @Column(name = "document_bytes", nullable = false)
  private byte[] documentBytes;

  @Column(name = "uploaded_by_user_id", nullable = false)
  private Long uploadedByUserId;

  @Column(name = "uploaded_at", nullable = false)
  private Instant uploadedAt = Instant.now();

  public Long getResultId() { return resultId; }
  public void setResultId(Long resultId) { this.resultId = resultId; }

  public String getOriginalName() { return originalName; }
  public void setOriginalName(String originalName) { this.originalName = originalName; }

  public Integer getSizeBytes() { return sizeBytes; }
  public void setSizeBytes(Integer sizeBytes) { this.sizeBytes = sizeBytes; }

  public byte[] getDocumentBytes() { return documentBytes; }
  public void setDocumentBytes(byte[] documentBytes) { this.documentBytes = documentBytes; }

  public Long getUploadedByUserId() { return uploadedByUserId; }
  public void setUploadedByUserId(Long uploadedByUserId) { this.uploadedByUserId = uploadedByUserId; }

  public Instant getUploadedAt() { return uploadedAt; }
  public void setUploadedAt(Instant uploadedAt) { this.uploadedAt = uploadedAt; }
}
