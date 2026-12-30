package com.yourco.agro.finances;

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
@Table(name = "farm_financial_entry")
@DynamicInsert
public class FarmFinancialEntry {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "farm_id", nullable = false)
  private Long farmId;

  @Column(name = "field_id")
  private Long fieldId;

  @Column(name = "block_id")
  private Long blockId;

  @Column(name = "operation_id", nullable = false)
  private UUID operationId;

  @Column(name = "entry_date", nullable = false)
  private LocalDate entryDate;

  @Column(name = "entry_type", nullable = false, length = 10)
  private String entryType;

  @Column(name = "category", nullable = false, length = 30)
  private String category;

  @Column(name = "amount", nullable = false, precision = 14, scale = 2)
  private BigDecimal amount;

  @Column(name = "description", nullable = false, length = 300)
  private String description;

  @Column(name = "created_by", nullable = false)
  private Long createdBy;

  @Column(name = "updated_by", nullable = false)
  private Long updatedBy;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt = Instant.now();

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt = Instant.now();

  @Column(name = "version", nullable = false)
  private Long version = 0L;

  @Column(name = "source_type", length = 30)
  private String sourceType;

  @Column(name = "source_id")
  private Long sourceId;

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getFarmId() { return farmId; }
  public void setFarmId(Long farmId) { this.farmId = farmId; }

  public Long getFieldId() { return fieldId; }
  public void setFieldId(Long fieldId) { this.fieldId = fieldId; }

  public Long getBlockId() { return blockId; }
  public void setBlockId(Long blockId) { this.blockId = blockId; }

  public UUID getOperationId() { return operationId; }
  public void setOperationId(UUID operationId) { this.operationId = operationId; }

  public LocalDate getEntryDate() { return entryDate; }
  public void setEntryDate(LocalDate entryDate) { this.entryDate = entryDate; }

  public String getEntryType() { return entryType; }
  public void setEntryType(String entryType) { this.entryType = entryType; }

  public String getCategory() { return category; }
  public void setCategory(String category) { this.category = category; }

  public BigDecimal getAmount() { return amount; }
  public void setAmount(BigDecimal amount) { this.amount = amount; }

  public String getDescription() { return description; }
  public void setDescription(String description) { this.description = description; }

  public Long getCreatedBy() { return createdBy; }
  public void setCreatedBy(Long createdBy) { this.createdBy = createdBy; }

  public Long getUpdatedBy() { return updatedBy; }
  public void setUpdatedBy(Long updatedBy) { this.updatedBy = updatedBy; }

  public Instant getCreatedAt() { return createdAt; }
  public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

  public Instant getUpdatedAt() { return updatedAt; }
  public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }

  public Long getVersion() { return version; }
  public void setVersion(Long version) { this.version = version; }

  public String getSourceType() { return sourceType; }
  public void setSourceType(String sourceType) { this.sourceType = sourceType; }

  public Long getSourceId() { return sourceId; }
  public void setSourceId(Long sourceId) { this.sourceId = sourceId; }
}
