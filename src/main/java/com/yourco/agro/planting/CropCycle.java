package com.yourco.agro.planting;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import org.hibernate.annotations.DynamicInsert;

@Entity
@Table(name = "crop_cycle")
@DynamicInsert
public class CropCycle {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "block_id", nullable = false)
  private Long blockId;

  @Column(name = "row_id")
  private Long rowId;

  @Column(name = "code", nullable = false, length = 100)
  private String code;

  @Column(name = "crop", nullable = false, length = 100)
  private String crop;

  @Column(name = "variety", length = 150)
  private String variety;

  @Column(name = "status", nullable = false, length = 20)
  private String status = "DRAFT";

  @Column(name = "current_stage", nullable = false, length = 20)
  private String currentStage = "PLANNED";

  @Column(name = "planned_planting_from")
  private LocalDate plannedPlantingFrom;

  @Column(name = "planned_planting_to")
  private LocalDate plannedPlantingTo;

  @Column(name = "planted_on")
  private LocalDate plantedOn;

  @Column(name = "expected_harvest_on")
  private LocalDate expectedHarvestOn;

  @Column(name = "closed_on")
  private LocalDate closedOn;

  @Column(name = "notes", length = 4000)
  private String notes;

  @Column(name = "version", nullable = false)
  private Long version = 0L;

  @Column(name = "created_by", nullable = false)
  private Long createdBy;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt = Instant.now();

  @Column(name = "crop_catalog_id")
  private Long cropCatalogId;

  @Column(name = "variety_id")
  private Long varietyId;

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getBlockId() { return blockId; }
  public void setBlockId(Long blockId) { this.blockId = blockId; }

  public Long getRowId() { return rowId; }
  public void setRowId(Long rowId) { this.rowId = rowId; }

  public String getCode() { return code; }
  public void setCode(String code) { this.code = code; }

  public String getCrop() { return crop; }
  public void setCrop(String crop) { this.crop = crop; }

  public String getVariety() { return variety; }
  public void setVariety(String variety) { this.variety = variety; }

  public String getStatus() { return status; }
  public void setStatus(String status) { this.status = status; }

  public String getCurrentStage() { return currentStage; }
  public void setCurrentStage(String currentStage) { this.currentStage = currentStage; }

  public LocalDate getPlannedPlantingFrom() { return plannedPlantingFrom; }
  public void setPlannedPlantingFrom(LocalDate plannedPlantingFrom) { this.plannedPlantingFrom = plannedPlantingFrom; }

  public LocalDate getPlannedPlantingTo() { return plannedPlantingTo; }
  public void setPlannedPlantingTo(LocalDate plannedPlantingTo) { this.plannedPlantingTo = plannedPlantingTo; }

  public LocalDate getPlantedOn() { return plantedOn; }
  public void setPlantedOn(LocalDate plantedOn) { this.plantedOn = plantedOn; }

  public LocalDate getExpectedHarvestOn() { return expectedHarvestOn; }
  public void setExpectedHarvestOn(LocalDate expectedHarvestOn) { this.expectedHarvestOn = expectedHarvestOn; }

  public LocalDate getClosedOn() { return closedOn; }
  public void setClosedOn(LocalDate closedOn) { this.closedOn = closedOn; }

  public String getNotes() { return notes; }
  public void setNotes(String notes) { this.notes = notes; }

  public Long getVersion() { return version; }
  public void setVersion(Long version) { this.version = version; }

  public Long getCreatedBy() { return createdBy; }
  public void setCreatedBy(Long createdBy) { this.createdBy = createdBy; }

  public Instant getCreatedAt() { return createdAt; }
  public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

  public Long getCropCatalogId() { return cropCatalogId; }
  public void setCropCatalogId(Long cropCatalogId) { this.cropCatalogId = cropCatalogId; }

  public Long getVarietyId() { return varietyId; }
  public void setVarietyId(Long varietyId) { this.varietyId = varietyId; }
}
