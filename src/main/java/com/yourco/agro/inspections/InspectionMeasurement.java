package com.yourco.agro.inspections;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "inspection_measurement")
public class InspectionMeasurement {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "inspection_id", nullable = false)
  private Long inspectionId;

  @Enumerated(EnumType.STRING)
  @Column(name = "unit", nullable = false, length = 20)
  private InspectionMeasurementDtos.ObservationUnit unit;

  @Column(name = "observed_amount", precision = 16, scale = 6)
  private BigDecimal observedAmount;

  @Column(name = "evaluated_amount", precision = 16, scale = 6)
  private BigDecimal evaluatedAmount;

  @Column(name = "pending_traps")
  private Integer pendingTraps;

  @Column(name = "method", nullable = false, length = 250)
  private String method;

  @Column(name = "created_by_user_id", nullable = false)
  private Long createdByUserId;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt = Instant.now();

  protected InspectionMeasurement() {}

  InspectionMeasurement(long inspectionId, InspectionMeasurementDtos.RecordMeasurement request, String method, long userId) {
    this.inspectionId = inspectionId;
    this.unit = request.unit();
    this.observedAmount = request.observedAmount();
    this.evaluatedAmount = request.evaluatedAmount();
    this.pendingTraps = request.pendingTraps();
    this.method = method;
    this.createdByUserId = userId;
  }

  public Long getId() { return id; }
}
