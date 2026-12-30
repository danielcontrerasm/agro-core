package com.yourco.agro.inspections;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.DynamicInsert;

@Entity
@Table(name = "inspection_focus_sample")
@DynamicInsert
public class InspectionFocusSample {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "focus_id", nullable = false)
  private Long focusId;

  @Column(name = "inspection_id", nullable = false)
  private Long inspectionId;

  @Column(name = "request_id", nullable = false)
  private UUID requestId;

  @Column(name = "reference", nullable = false, length = 120)
  private String reference;

  @Column(name = "matrix", nullable = false, length = 100)
  private String matrix;

  @Column(name = "origin", nullable = false, length = 250)
  private String origin;

  @Column(name = "collected_at", nullable = false)
  private Instant collectedAt;

  @Column(name = "collected_by", nullable = false, length = 200)
  private String collectedBy;

  @Column(name = "recorded_at", nullable = false)
  private Instant recordedAt = Instant.now();

  @Column(name = "recorded_by_user_id", nullable = false)
  private Long recordedByUserId;

  @Column(name = "status", nullable = false, length = 12)
  private String status = "COLLECTED";

  @Column(name = "current_holder", nullable = false, length = 200)
  private String currentHolder;

  @Column(name = "version", nullable = false)
  private Long version = 0L;

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getFocusId() { return focusId; }
  public void setFocusId(Long focusId) { this.focusId = focusId; }

  public Long getInspectionId() { return inspectionId; }
  public void setInspectionId(Long inspectionId) { this.inspectionId = inspectionId; }

  public UUID getRequestId() { return requestId; }
  public void setRequestId(UUID requestId) { this.requestId = requestId; }

  public String getReference() { return reference; }
  public void setReference(String reference) { this.reference = reference; }

  public String getMatrix() { return matrix; }
  public void setMatrix(String matrix) { this.matrix = matrix; }

  public String getOrigin() { return origin; }
  public void setOrigin(String origin) { this.origin = origin; }

  public Instant getCollectedAt() { return collectedAt; }
  public void setCollectedAt(Instant collectedAt) { this.collectedAt = collectedAt; }

  public String getCollectedBy() { return collectedBy; }
  public void setCollectedBy(String collectedBy) { this.collectedBy = collectedBy; }

  public Instant getRecordedAt() { return recordedAt; }
  public void setRecordedAt(Instant recordedAt) { this.recordedAt = recordedAt; }

  public Long getRecordedByUserId() { return recordedByUserId; }
  public void setRecordedByUserId(Long recordedByUserId) { this.recordedByUserId = recordedByUserId; }

  public String getStatus() { return status; }
  public void setStatus(String status) { this.status = status; }

  public String getCurrentHolder() { return currentHolder; }
  public void setCurrentHolder(String currentHolder) { this.currentHolder = currentHolder; }

  public Long getVersion() { return version; }
  public void setVersion(Long version) { this.version = version; }
}
