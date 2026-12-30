package com.yourco.agro.media;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.DynamicInsert;

@Entity
@Table(name = "photo_asset")
@DynamicInsert
public class PhotoAsset {
  @Id
  @Column(name = "id", nullable = false, length = 36)
  private String id;

  @Column(name = "event_id")
  private Long eventId;

  @Column(name = "inspection_id")
  private Long inspectionId;

  @Column(name = "treatment_id")
  private Long treatmentId;

  @Column(name = "original_name", nullable = false, length = 250)
  private String originalName;

  @Column(name = "content_type", nullable = false, length = 30)
  private String contentType;

  @Column(name = "size_bytes", nullable = false)
  private Integer sizeBytes;

  @Column(name = "image_data", nullable = false)
  private byte[] imageData;

  @Column(name = "created_by_user_id", nullable = false)
  private Long createdByUserId;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt = Instant.now();

  @Column(name = "analysis_id")
  private Long analysisId;

  public String getId() { return id; }
  public void setId(String id) { this.id = id; }

  public Long getEventId() { return eventId; }
  public void setEventId(Long eventId) { this.eventId = eventId; }

  public Long getInspectionId() { return inspectionId; }
  public void setInspectionId(Long inspectionId) { this.inspectionId = inspectionId; }

  public Long getTreatmentId() { return treatmentId; }
  public void setTreatmentId(Long treatmentId) { this.treatmentId = treatmentId; }

  public String getOriginalName() { return originalName; }
  public void setOriginalName(String originalName) { this.originalName = originalName; }

  public String getContentType() { return contentType; }
  public void setContentType(String contentType) { this.contentType = contentType; }

  public Integer getSizeBytes() { return sizeBytes; }
  public void setSizeBytes(Integer sizeBytes) { this.sizeBytes = sizeBytes; }

  public byte[] getImageData() { return imageData; }
  public void setImageData(byte[] imageData) { this.imageData = imageData; }

  public Long getCreatedByUserId() { return createdByUserId; }
  public void setCreatedByUserId(Long createdByUserId) { this.createdByUserId = createdByUserId; }

  public Instant getCreatedAt() { return createdAt; }
  public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

  public Long getAnalysisId() { return analysisId; }
  public void setAnalysisId(Long analysisId) { this.analysisId = analysisId; }
}
