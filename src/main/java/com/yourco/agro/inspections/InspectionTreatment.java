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
@Table(name = "inspection_treatment")
@DynamicInsert
public class InspectionTreatment {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "inspection_id", nullable = false)
  private Long inspectionId;

  @Column(name = "occurred_at", nullable = false)
  private Instant occurredAt;

  @Column(name = "description", nullable = false)
  private String description;

  @Column(name = "product", length = 250)
  private String product;

  @Column(name = "quantity")
  private Double quantity;

  @Column(name = "unit", length = 40)
  private String unit;

  @Column(name = "created_by_user_id", nullable = false)
  private Long createdByUserId;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt = Instant.now();

  @Column(name = "operation_id")
  private UUID operationId;

  @Column(name = "inventory_lot_id")
  private Long inventoryLotId;

  @Column(name = "inventory_lot_code", length = 80)
  private String inventoryLotCode;

  @Column(name = "inventory_movement_id")
  private Long inventoryMovementId;

  @Column(name = "financial_entry_id")
  private Long financialEntryId;

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getInspectionId() { return inspectionId; }
  public void setInspectionId(Long inspectionId) { this.inspectionId = inspectionId; }

  public Instant getOccurredAt() { return occurredAt; }
  public void setOccurredAt(Instant occurredAt) { this.occurredAt = occurredAt; }

  public String getDescription() { return description; }
  public void setDescription(String description) { this.description = description; }

  public String getProduct() { return product; }
  public void setProduct(String product) { this.product = product; }

  public Double getQuantity() { return quantity; }
  public void setQuantity(Double quantity) { this.quantity = quantity; }

  public String getUnit() { return unit; }
  public void setUnit(String unit) { this.unit = unit; }

  public Long getCreatedByUserId() { return createdByUserId; }
  public void setCreatedByUserId(Long createdByUserId) { this.createdByUserId = createdByUserId; }

  public Instant getCreatedAt() { return createdAt; }
  public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

  public UUID getOperationId() { return operationId; }
  public void setOperationId(UUID operationId) { this.operationId = operationId; }

  public Long getInventoryLotId() { return inventoryLotId; }
  public void setInventoryLotId(Long inventoryLotId) { this.inventoryLotId = inventoryLotId; }

  public String getInventoryLotCode() { return inventoryLotCode; }
  public void setInventoryLotCode(String inventoryLotCode) { this.inventoryLotCode = inventoryLotCode; }

  public Long getInventoryMovementId() { return inventoryMovementId; }
  public void setInventoryMovementId(Long inventoryMovementId) { this.inventoryMovementId = inventoryMovementId; }

  public Long getFinancialEntryId() { return financialEntryId; }
  public void setFinancialEntryId(Long financialEntryId) { this.financialEntryId = financialEntryId; }
}
