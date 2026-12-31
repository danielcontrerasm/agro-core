package com.yourco.agro.fertilization;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "fertilization_application_correction")
public class FertilizationApplicationCorrection {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "application_id", nullable = false)
  private Long applicationId;

  @Column(name = "operation_id", nullable = false)
  private UUID operationId;

  @Column(name = "previous_quantity", nullable = false, precision = 16, scale = 6)
  private BigDecimal previousQuantity;

  @Column(name = "quantity", nullable = false, precision = 16, scale = 6)
  private BigDecimal quantity;

  @Column(name = "previous_cost_cop", nullable = false, precision = 14, scale = 2)
  private BigDecimal previousCostCop;

  @Column(name = "cost_cop", nullable = false, precision = 14, scale = 2)
  private BigDecimal costCop;

  @Column(name = "inventory_movement_id", nullable = false)
  private Long inventoryMovementId;

  @Column(name = "reason", nullable = false, length = 4000)
  private String reason;

  @Column(name = "corrected_by", nullable = false)
  private Long correctedBy;

  @Column(name = "corrected_at", nullable = false)
  private Instant correctedAt = Instant.now();

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getApplicationId() { return applicationId; }
  public void setApplicationId(Long applicationId) { this.applicationId = applicationId; }

  public UUID getOperationId() { return operationId; }
  public void setOperationId(UUID operationId) { this.operationId = operationId; }

  public BigDecimal getPreviousQuantity() { return previousQuantity; }
  public void setPreviousQuantity(BigDecimal previousQuantity) { this.previousQuantity = previousQuantity; }

  public BigDecimal getQuantity() { return quantity; }
  public void setQuantity(BigDecimal quantity) { this.quantity = quantity; }

  public BigDecimal getPreviousCostCop() { return previousCostCop; }
  public void setPreviousCostCop(BigDecimal previousCostCop) { this.previousCostCop = previousCostCop; }

  public BigDecimal getCostCop() { return costCop; }
  public void setCostCop(BigDecimal costCop) { this.costCop = costCop; }

  public Long getInventoryMovementId() { return inventoryMovementId; }
  public void setInventoryMovementId(Long inventoryMovementId) { this.inventoryMovementId = inventoryMovementId; }

  public String getReason() { return reason; }
  public void setReason(String reason) { this.reason = reason; }

  public Long getCorrectedBy() { return correctedBy; }
  public void setCorrectedBy(Long correctedBy) { this.correctedBy = correctedBy; }

  public Instant getCorrectedAt() { return correctedAt; }
  public void setCorrectedAt(Instant correctedAt) { this.correctedAt = correctedAt; }
}
