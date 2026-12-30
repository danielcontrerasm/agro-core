package com.yourco.agro.inspections;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.DynamicInsert;
import org.locationtech.jts.geom.Geometry;

@Entity
@Table(name = "inspection_focus_revision")
@DynamicInsert
public class InspectionFocusRevision {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "focus_id", nullable = false)
  private Long focusId;

  @Column(name = "inspection_id", nullable = false)
  private Long inspectionId;

  @Column(name = "version", nullable = false)
  private Long version;

  @Column(name = "request_id", nullable = false)
  private UUID requestId;

  @Column(name = "geom", nullable = false, columnDefinition = "geometry(Geometry,4326)")
  private Geometry geom;

  @Column(name = "capture_method", nullable = false, length = 250)
  private String captureMethod;

  @Column(name = "accuracy_meters", precision = 11, scale = 3)
  private BigDecimal accuracyMeters;

  @Column(name = "recorded_at", nullable = false)
  private Instant recordedAt = Instant.now();

  @Column(name = "recorded_by_user_id", nullable = false)
  private Long recordedByUserId;

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getFocusId() { return focusId; }
  public void setFocusId(Long focusId) { this.focusId = focusId; }

  public Long getInspectionId() { return inspectionId; }
  public void setInspectionId(Long inspectionId) { this.inspectionId = inspectionId; }

  public Long getVersion() { return version; }
  public void setVersion(Long version) { this.version = version; }

  public UUID getRequestId() { return requestId; }
  public void setRequestId(UUID requestId) { this.requestId = requestId; }

  public Geometry getGeom() { return geom; }
  public void setGeom(Geometry geom) { this.geom = geom; }

  public String getCaptureMethod() { return captureMethod; }
  public void setCaptureMethod(String captureMethod) { this.captureMethod = captureMethod; }

  public BigDecimal getAccuracyMeters() { return accuracyMeters; }
  public void setAccuracyMeters(BigDecimal accuracyMeters) { this.accuracyMeters = accuracyMeters; }

  public Instant getRecordedAt() { return recordedAt; }
  public void setRecordedAt(Instant recordedAt) { this.recordedAt = recordedAt; }

  public Long getRecordedByUserId() { return recordedByUserId; }
  public void setRecordedByUserId(Long recordedByUserId) { this.recordedByUserId = recordedByUserId; }
}
