package com.yourco.agro.inventory;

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
@Table(name = "inventory_movement")
@DynamicInsert
public class InventoryMovement {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "farm_id", nullable = false)
  private Long farmId;

  @Column(name = "lot_id", nullable = false)
  private Long lotId;

  @Column(name = "request_id", nullable = false)
  private UUID requestId;

  @Column(name = "direction", nullable = false, length = 3)
  private String direction;

  @Column(name = "quantity", nullable = false, precision = 19, scale = 6)
  private BigDecimal quantity;

  @Column(name = "balance_after", nullable = false, precision = 19, scale = 6)
  private BigDecimal balanceAfter;

  @Column(name = "reference_label", length = 180)
  private String referenceLabel;

  @Column(name = "notes", length = 1000)
  private String notes;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt = Instant.now();

  @Column(name = "created_by_user_id", nullable = false)
  private Long createdByUserId;

  @Column(name = "applied_on")
  private LocalDate appliedOn;

  @Column(name = "unit_cost_cop", precision = 14, scale = 2)
  private BigDecimal unitCostCop;

  @Column(name = "cost_cop", precision = 14, scale = 2)
  private BigDecimal costCop;

  @Column(name = "adjustment_reason", length = 1000)
  private String adjustmentReason;

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getFarmId() { return farmId; }
  public void setFarmId(Long farmId) { this.farmId = farmId; }

  public Long getLotId() { return lotId; }
  public void setLotId(Long lotId) { this.lotId = lotId; }

  public UUID getRequestId() { return requestId; }
  public void setRequestId(UUID requestId) { this.requestId = requestId; }

  public String getDirection() { return direction; }
  public void setDirection(String direction) { this.direction = direction; }

  public BigDecimal getQuantity() { return quantity; }
  public void setQuantity(BigDecimal quantity) { this.quantity = quantity; }

  public BigDecimal getBalanceAfter() { return balanceAfter; }
  public void setBalanceAfter(BigDecimal balanceAfter) { this.balanceAfter = balanceAfter; }

  public String getReferenceLabel() { return referenceLabel; }
  public void setReferenceLabel(String referenceLabel) { this.referenceLabel = referenceLabel; }

  public String getNotes() { return notes; }
  public void setNotes(String notes) { this.notes = notes; }

  public Instant getCreatedAt() { return createdAt; }
  public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

  public Long getCreatedByUserId() { return createdByUserId; }
  public void setCreatedByUserId(Long createdByUserId) { this.createdByUserId = createdByUserId; }

  public LocalDate getAppliedOn() { return appliedOn; }
  public void setAppliedOn(LocalDate appliedOn) { this.appliedOn = appliedOn; }

  public BigDecimal getUnitCostCop() { return unitCostCop; }
  public void setUnitCostCop(BigDecimal unitCostCop) { this.unitCostCop = unitCostCop; }

  public BigDecimal getCostCop() { return costCop; }
  public void setCostCop(BigDecimal costCop) { this.costCop = costCop; }

  public String getAdjustmentReason() { return adjustmentReason; }
  public void setAdjustmentReason(String adjustmentReason) { this.adjustmentReason = adjustmentReason; }
}
