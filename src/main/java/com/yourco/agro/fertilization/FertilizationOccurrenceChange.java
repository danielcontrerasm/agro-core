package com.yourco.agro.fertilization;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.DynamicInsert;

@Entity
@Table(name = "fertilization_occurrence_change")
@DynamicInsert
public class FertilizationOccurrenceChange {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "occurrence_id", nullable = false)
  private Long occurrenceId;

  @Column(name = "operation_id", nullable = false)
  private UUID operationId;

  @Column(name = "action", nullable = false, length = 20)
  private String action;

  @Column(name = "previous_version", nullable = false)
  private Long previousVersion;

  @Column(name = "previous_occurrence_on", nullable = false)
  private LocalDate previousOccurrenceOn;

  @Column(name = "occurrence_on", nullable = false)
  private LocalDate occurrenceOn;

  @Column(name = "applied_quantity", nullable = false, precision = 16, scale = 6)
  private BigDecimal appliedQuantity;

  @Column(name = "previous_pending_quantity", nullable = false, precision = 16, scale = 6)
  private BigDecimal previousPendingQuantity;

  @Column(name = "pending_quantity", nullable = false, precision = 16, scale = 6)
  private BigDecimal pendingQuantity;

  @Column(name = "canceled_quantity", nullable = false, precision = 16, scale = 6)
  private BigDecimal canceledQuantity;

  @Column(name = "reason", nullable = false, length = 4000)
  private String reason;

  @Column(name = "changed_by", nullable = false)
  private Long changedBy;

  @Column(name = "changed_at", nullable = false)
  private Instant changedAt = Instant.now();

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getOccurrenceId() { return occurrenceId; }
  public void setOccurrenceId(Long occurrenceId) { this.occurrenceId = occurrenceId; }

  public UUID getOperationId() { return operationId; }
  public void setOperationId(UUID operationId) { this.operationId = operationId; }

  public String getAction() { return action; }
  public void setAction(String action) { this.action = action; }

  public Long getPreviousVersion() { return previousVersion; }
  public void setPreviousVersion(Long previousVersion) { this.previousVersion = previousVersion; }

  public LocalDate getPreviousOccurrenceOn() { return previousOccurrenceOn; }
  public void setPreviousOccurrenceOn(LocalDate previousOccurrenceOn) { this.previousOccurrenceOn = previousOccurrenceOn; }

  public LocalDate getOccurrenceOn() { return occurrenceOn; }
  public void setOccurrenceOn(LocalDate occurrenceOn) { this.occurrenceOn = occurrenceOn; }

  public BigDecimal getAppliedQuantity() { return appliedQuantity; }
  public void setAppliedQuantity(BigDecimal appliedQuantity) { this.appliedQuantity = appliedQuantity; }

  public BigDecimal getPreviousPendingQuantity() { return previousPendingQuantity; }
  public void setPreviousPendingQuantity(BigDecimal previousPendingQuantity) { this.previousPendingQuantity = previousPendingQuantity; }

  public BigDecimal getPendingQuantity() { return pendingQuantity; }
  public void setPendingQuantity(BigDecimal pendingQuantity) { this.pendingQuantity = pendingQuantity; }

  public BigDecimal getCanceledQuantity() { return canceledQuantity; }
  public void setCanceledQuantity(BigDecimal canceledQuantity) { this.canceledQuantity = canceledQuantity; }

  public String getReason() { return reason; }
  public void setReason(String reason) { this.reason = reason; }

  public Long getChangedBy() { return changedBy; }
  public void setChangedBy(Long changedBy) { this.changedBy = changedBy; }

  public Instant getChangedAt() { return changedAt; }
  public void setChangedAt(Instant changedAt) { this.changedAt = changedAt; }
}
