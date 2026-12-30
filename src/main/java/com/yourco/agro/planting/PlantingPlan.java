package com.yourco.agro.planting;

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
@Table(name = "planting_plan")
@DynamicInsert
public class PlantingPlan {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "cycle_id", nullable = false)
  private Long cycleId;

  @Column(name = "material_lot_id", nullable = false)
  private Long materialLotId;

  @Column(name = "planned_area_ha", nullable = false, precision = 16, scale = 6)
  private BigDecimal plannedAreaHa;

  @Column(name = "planting_system", nullable = false, length = 150)
  private String plantingSystem;

  @Column(name = "row_spacing_m", nullable = false, precision = 10, scale = 4)
  private BigDecimal rowSpacingM;

  @Column(name = "plant_spacing_m", nullable = false, precision = 10, scale = 4)
  private BigDecimal plantSpacingM;

  @Column(name = "target_density_ha", nullable = false, precision = 16, scale = 6)
  private BigDecimal targetDensityHa;

  @Column(name = "target_plants", nullable = false)
  private Integer targetPlants;

  @Column(name = "window_from", nullable = false)
  private LocalDate windowFrom;

  @Column(name = "window_to", nullable = false)
  private LocalDate windowTo;

  @Column(name = "responsible_id", nullable = false)
  private Long responsibleId;

  @Column(name = "technical_basis", nullable = false, length = 4000)
  private String technicalBasis;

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

  @Column(name = "canceled_by")
  private Long canceledBy;

  @Column(name = "canceled_at")
  private Instant canceledAt;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt = Instant.now();

  @Column(name = "reserved_plants", nullable = false)
  private Long reservedPlants = 0L;

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getCycleId() { return cycleId; }
  public void setCycleId(Long cycleId) { this.cycleId = cycleId; }

  public Long getMaterialLotId() { return materialLotId; }
  public void setMaterialLotId(Long materialLotId) { this.materialLotId = materialLotId; }

  public BigDecimal getPlannedAreaHa() { return plannedAreaHa; }
  public void setPlannedAreaHa(BigDecimal plannedAreaHa) { this.plannedAreaHa = plannedAreaHa; }

  public String getPlantingSystem() { return plantingSystem; }
  public void setPlantingSystem(String plantingSystem) { this.plantingSystem = plantingSystem; }

  public BigDecimal getRowSpacingM() { return rowSpacingM; }
  public void setRowSpacingM(BigDecimal rowSpacingM) { this.rowSpacingM = rowSpacingM; }

  public BigDecimal getPlantSpacingM() { return plantSpacingM; }
  public void setPlantSpacingM(BigDecimal plantSpacingM) { this.plantSpacingM = plantSpacingM; }

  public BigDecimal getTargetDensityHa() { return targetDensityHa; }
  public void setTargetDensityHa(BigDecimal targetDensityHa) { this.targetDensityHa = targetDensityHa; }

  public Integer getTargetPlants() { return targetPlants; }
  public void setTargetPlants(Integer targetPlants) { this.targetPlants = targetPlants; }

  public LocalDate getWindowFrom() { return windowFrom; }
  public void setWindowFrom(LocalDate windowFrom) { this.windowFrom = windowFrom; }

  public LocalDate getWindowTo() { return windowTo; }
  public void setWindowTo(LocalDate windowTo) { this.windowTo = windowTo; }

  public Long getResponsibleId() { return responsibleId; }
  public void setResponsibleId(Long responsibleId) { this.responsibleId = responsibleId; }

  public String getTechnicalBasis() { return technicalBasis; }
  public void setTechnicalBasis(String technicalBasis) { this.technicalBasis = technicalBasis; }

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

  public Long getCanceledBy() { return canceledBy; }
  public void setCanceledBy(Long canceledBy) { this.canceledBy = canceledBy; }

  public Instant getCanceledAt() { return canceledAt; }
  public void setCanceledAt(Instant canceledAt) { this.canceledAt = canceledAt; }

  public Instant getCreatedAt() { return createdAt; }
  public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

  public Long getReservedPlants() { return reservedPlants; }
  public void setReservedPlants(Long reservedPlants) { this.reservedPlants = reservedPlants; }
}
