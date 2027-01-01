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
import org.hibernate.annotations.DynamicInsert;
import org.locationtech.jts.geom.Polygon;

@Entity
@Table(name = "fertilization_application")
@DynamicInsert
public class FertilizationApplication {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "plan_id", nullable = false)
  private Long planId;

  @Column(name = "event_id", nullable = false)
  private Long eventId;

  @Column(name = "quantity", nullable = false, precision = 16, scale = 6)
  private BigDecimal quantity;

  @Column(name = "details", nullable = false)
  private String details;

  @Column(name = "created_by", nullable = false)
  private Long createdBy;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt = Instant.now();

  @Column(name = "task_id")
  private Long taskId;

  @Column(name = "operation_id")
  private UUID operationId;

  @Column(name = "inventory_lot_id")
  private Long inventoryLotId;

  @Column(name = "inventory_movement_id")
  private Long inventoryMovementId;

  @Column(name = "financial_entry_id")
  private Long financialEntryId;

  @Column(name = "version", nullable = false)
  private Long version = 0L;

  @Column(name = "coverage_geom", columnDefinition = "geometry(Polygon,4326)", insertable = false, updatable = false)
  private Polygon coverageGeom;

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getPlanId() { return planId; }
  public void setPlanId(Long planId) { this.planId = planId; }

  public Long getEventId() { return eventId; }
  public void setEventId(Long eventId) { this.eventId = eventId; }

  public BigDecimal getQuantity() { return quantity; }
  public void setQuantity(BigDecimal quantity) { this.quantity = quantity; }

  public String getDetails() { return details; }
  public void setDetails(String details) { this.details = details; }

  public Long getCreatedBy() { return createdBy; }
  public void setCreatedBy(Long createdBy) { this.createdBy = createdBy; }

  public Instant getCreatedAt() { return createdAt; }
  public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

  public Long getTaskId() { return taskId; }
  public void setTaskId(Long taskId) { this.taskId = taskId; }

  public UUID getOperationId() { return operationId; }
  public void setOperationId(UUID operationId) { this.operationId = operationId; }

  public Long getInventoryLotId() { return inventoryLotId; }
  public void setInventoryLotId(Long inventoryLotId) { this.inventoryLotId = inventoryLotId; }

  public Long getInventoryMovementId() { return inventoryMovementId; }
  public void setInventoryMovementId(Long inventoryMovementId) { this.inventoryMovementId = inventoryMovementId; }

  public Long getFinancialEntryId() { return financialEntryId; }
  public void setFinancialEntryId(Long financialEntryId) { this.financialEntryId = financialEntryId; }

  public Long getVersion() { return version; }
  public void setVersion(Long version) { this.version = version; }

  public Polygon getCoverageGeom() { return coverageGeom; }
  public void setCoverageGeom(Polygon coverageGeom) { this.coverageGeom = coverageGeom; }
}
