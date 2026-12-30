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
import org.hibernate.annotations.DynamicInsert;

@Entity
@Table(name = "fertilization_plan")
@DynamicInsert
public class FertilizationPlan {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "block_id", nullable = false)
  private Long blockId;

  @Column(name = "analysis_id", nullable = false)
  private Long analysisId;

  @Column(name = "inspection_id")
  private Long inspectionId;

  @Column(name = "details", nullable = false)
  private String details;

  @Column(name = "total_quantity", nullable = false, precision = 16, scale = 6)
  private BigDecimal totalQuantity;

  @Column(name = "status", nullable = false, length = 20)
  private String status = "DRAFT";

  @Column(name = "version", nullable = false)
  private Long version = 0L;

  @Column(name = "task_id")
  private Long taskId;

  @Column(name = "created_by", nullable = false)
  private Long createdBy;

  @Column(name = "approved_by")
  private Long approvedBy;

  @Column(name = "approved_at")
  private Instant approvedAt;

  @Column(name = "decision_reason", length = 4000)
  private String decisionReason;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt = Instant.now();

  @Column(name = "canceled_by")
  private Long canceledBy;

  @Column(name = "canceled_at")
  private Instant canceledAt;

  @Column(name = "product_id")
  private Long productId;

  @Column(name = "recurrence", nullable = false, length = 20)
  private String recurrence = "NONE";

  @Column(name = "recurrence_until")
  private LocalDate recurrenceUntil;

  @Column(name = "inventory_product_id")
  private Long inventoryProductId;

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getBlockId() { return blockId; }
  public void setBlockId(Long blockId) { this.blockId = blockId; }

  public Long getAnalysisId() { return analysisId; }
  public void setAnalysisId(Long analysisId) { this.analysisId = analysisId; }

  public Long getInspectionId() { return inspectionId; }
  public void setInspectionId(Long inspectionId) { this.inspectionId = inspectionId; }

  public String getDetails() { return details; }
  public void setDetails(String details) { this.details = details; }

  public BigDecimal getTotalQuantity() { return totalQuantity; }
  public void setTotalQuantity(BigDecimal totalQuantity) { this.totalQuantity = totalQuantity; }

  public String getStatus() { return status; }
  public void setStatus(String status) { this.status = status; }

  public Long getVersion() { return version; }
  public void setVersion(Long version) { this.version = version; }

  public Long getTaskId() { return taskId; }
  public void setTaskId(Long taskId) { this.taskId = taskId; }

  public Long getCreatedBy() { return createdBy; }
  public void setCreatedBy(Long createdBy) { this.createdBy = createdBy; }

  public Long getApprovedBy() { return approvedBy; }
  public void setApprovedBy(Long approvedBy) { this.approvedBy = approvedBy; }

  public Instant getApprovedAt() { return approvedAt; }
  public void setApprovedAt(Instant approvedAt) { this.approvedAt = approvedAt; }

  public String getDecisionReason() { return decisionReason; }
  public void setDecisionReason(String decisionReason) { this.decisionReason = decisionReason; }

  public Instant getCreatedAt() { return createdAt; }
  public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

  public Long getCanceledBy() { return canceledBy; }
  public void setCanceledBy(Long canceledBy) { this.canceledBy = canceledBy; }

  public Instant getCanceledAt() { return canceledAt; }
  public void setCanceledAt(Instant canceledAt) { this.canceledAt = canceledAt; }

  public Long getProductId() { return productId; }
  public void setProductId(Long productId) { this.productId = productId; }

  public String getRecurrence() { return recurrence; }
  public void setRecurrence(String recurrence) { this.recurrence = recurrence; }

  public LocalDate getRecurrenceUntil() { return recurrenceUntil; }
  public void setRecurrenceUntil(LocalDate recurrenceUntil) { this.recurrenceUntil = recurrenceUntil; }

  public Long getInventoryProductId() { return inventoryProductId; }
  public void setInventoryProductId(Long inventoryProductId) { this.inventoryProductId = inventoryProductId; }
}
