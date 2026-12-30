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
@Table(name = "planting_resowing")
@DynamicInsert
public class PlantingResowing {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "check_id", nullable = false)
  private Long checkId;

  @Column(name = "task_id", nullable = false)
  private Long taskId;

  @Column(name = "material_lot_id", nullable = false)
  private Long materialLotId;

  @Column(name = "planned_plants", nullable = false)
  private Integer plannedPlants;

  @Column(name = "status", nullable = false, length = 15)
  private String status;

  @Column(name = "created_by", nullable = false)
  private Long createdBy;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt = Instant.now();

  @Column(name = "executed_on")
  private LocalDate executedOn;

  @Column(name = "executed_by")
  private Long executedBy;

  @Column(name = "replanted_plants")
  private Integer replantedPlants;

  @Column(name = "verified_on")
  private LocalDate verifiedOn;

  @Column(name = "verified_by")
  private Long verifiedBy;

  @Column(name = "established_plants")
  private Integer establishedPlants;

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getCheckId() { return checkId; }
  public void setCheckId(Long checkId) { this.checkId = checkId; }

  public Long getTaskId() { return taskId; }
  public void setTaskId(Long taskId) { this.taskId = taskId; }

  public Long getMaterialLotId() { return materialLotId; }
  public void setMaterialLotId(Long materialLotId) { this.materialLotId = materialLotId; }

  public Integer getPlannedPlants() { return plannedPlants; }
  public void setPlannedPlants(Integer plannedPlants) { this.plannedPlants = plannedPlants; }

  public String getStatus() { return status; }
  public void setStatus(String status) { this.status = status; }

  public Long getCreatedBy() { return createdBy; }
  public void setCreatedBy(Long createdBy) { this.createdBy = createdBy; }

  public Instant getCreatedAt() { return createdAt; }
  public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

  public LocalDate getExecutedOn() { return executedOn; }
  public void setExecutedOn(LocalDate executedOn) { this.executedOn = executedOn; }

  public Long getExecutedBy() { return executedBy; }
  public void setExecutedBy(Long executedBy) { this.executedBy = executedBy; }

  public Integer getReplantedPlants() { return replantedPlants; }
  public void setReplantedPlants(Integer replantedPlants) { this.replantedPlants = replantedPlants; }

  public LocalDate getVerifiedOn() { return verifiedOn; }
  public void setVerifiedOn(LocalDate verifiedOn) { this.verifiedOn = verifiedOn; }

  public Long getVerifiedBy() { return verifiedBy; }
  public void setVerifiedBy(Long verifiedBy) { this.verifiedBy = verifiedBy; }

  public Integer getEstablishedPlants() { return establishedPlants; }
  public void setEstablishedPlants(Integer establishedPlants) { this.establishedPlants = establishedPlants; }
}
