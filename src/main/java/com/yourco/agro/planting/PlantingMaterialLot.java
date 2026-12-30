package com.yourco.agro.planting;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import org.hibernate.annotations.DynamicInsert;

@Entity
@Table(name = "planting_material_lot")
@DynamicInsert
public class PlantingMaterialLot {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "farm_id", nullable = false)
  private Long farmId;

  @Column(name = "cycle_id")
  private Long cycleId;

  @Column(name = "material_type", nullable = false, length = 20)
  private String materialType;

  @Column(name = "crop", nullable = false, length = 100)
  private String crop;

  @Column(name = "variety", nullable = false, length = 150)
  private String variety;

  @Column(name = "supplier", nullable = false, length = 200)
  private String supplier;

  @Column(name = "source_reference", nullable = false, length = 2000)
  private String sourceReference;

  @Column(name = "certification_reference", length = 500)
  private String certificationReference;

  @Column(name = "quantity_received", nullable = false, precision = 16, scale = 3)
  private BigDecimal quantityReceived;

  @Column(name = "quantity_accepted", precision = 16, scale = 3)
  private BigDecimal quantityAccepted;

  @Column(name = "quantity_rejected", precision = 16, scale = 3)
  private BigDecimal quantityRejected;

  @Column(name = "health_inspection", nullable = false, length = 4000)
  private String healthInspection;

  @Column(name = "status", nullable = false, length = 20)
  private String status = "RECEIVED";

  @Column(name = "version", nullable = false)
  private Long version = 0L;

  @Column(name = "created_by", nullable = false)
  private Long createdBy;

  @Column(name = "decided_by")
  private Long decidedBy;

  @Column(name = "decided_at")
  private Instant decidedAt;

  @Column(name = "decision_reason", length = 4000)
  private String decisionReason;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt = Instant.now();

  @Column(name = "crop_catalog_id")
  private Long cropCatalogId;

  @Column(name = "variety_id")
  private Long varietyId;

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getFarmId() { return farmId; }
  public void setFarmId(Long farmId) { this.farmId = farmId; }

  public Long getCycleId() { return cycleId; }
  public void setCycleId(Long cycleId) { this.cycleId = cycleId; }

  public String getMaterialType() { return materialType; }
  public void setMaterialType(String materialType) { this.materialType = materialType; }

  public String getCrop() { return crop; }
  public void setCrop(String crop) { this.crop = crop; }

  public String getVariety() { return variety; }
  public void setVariety(String variety) { this.variety = variety; }

  public String getSupplier() { return supplier; }
  public void setSupplier(String supplier) { this.supplier = supplier; }

  public String getSourceReference() { return sourceReference; }
  public void setSourceReference(String sourceReference) { this.sourceReference = sourceReference; }

  public String getCertificationReference() { return certificationReference; }
  public void setCertificationReference(String certificationReference) { this.certificationReference = certificationReference; }

  public BigDecimal getQuantityReceived() { return quantityReceived; }
  public void setQuantityReceived(BigDecimal quantityReceived) { this.quantityReceived = quantityReceived; }

  public BigDecimal getQuantityAccepted() { return quantityAccepted; }
  public void setQuantityAccepted(BigDecimal quantityAccepted) { this.quantityAccepted = quantityAccepted; }

  public BigDecimal getQuantityRejected() { return quantityRejected; }
  public void setQuantityRejected(BigDecimal quantityRejected) { this.quantityRejected = quantityRejected; }

  public String getHealthInspection() { return healthInspection; }
  public void setHealthInspection(String healthInspection) { this.healthInspection = healthInspection; }

  public String getStatus() { return status; }
  public void setStatus(String status) { this.status = status; }

  public Long getVersion() { return version; }
  public void setVersion(Long version) { this.version = version; }

  public Long getCreatedBy() { return createdBy; }
  public void setCreatedBy(Long createdBy) { this.createdBy = createdBy; }

  public Long getDecidedBy() { return decidedBy; }
  public void setDecidedBy(Long decidedBy) { this.decidedBy = decidedBy; }

  public Instant getDecidedAt() { return decidedAt; }
  public void setDecidedAt(Instant decidedAt) { this.decidedAt = decidedAt; }

  public String getDecisionReason() { return decisionReason; }
  public void setDecisionReason(String decisionReason) { this.decisionReason = decisionReason; }

  public Instant getCreatedAt() { return createdAt; }
  public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

  public Long getCropCatalogId() { return cropCatalogId; }
  public void setCropCatalogId(Long cropCatalogId) { this.cropCatalogId = cropCatalogId; }

  public Long getVarietyId() { return varietyId; }
  public void setVarietyId(Long varietyId) { this.varietyId = varietyId; }
}
