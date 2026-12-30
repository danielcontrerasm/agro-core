package com.yourco.agro.planting;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.hibernate.annotations.Immutable;

/** Read-only mapping of the {@code planting_plan_progress} view: executions accumulated per plan. */
@Entity
@Immutable
@Table(name = "planting_plan_progress")
public class PlantingPlanProgress {
  @Id
  @Column(name = "plan_id")
  private Long planId;

  @Column(name = "cycle_id")
  private Long cycleId;

  @Column(name = "status")
  private String status;

  @Column(name = "planned_area_ha")
  private BigDecimal plannedAreaHa;

  @Column(name = "target_plants")
  private Integer targetPlants;

  @Column(name = "reserved_plants")
  private Long reservedPlants;

  @Column(name = "executed_area_ha")
  private BigDecimal executedAreaHa;

  @Column(name = "plants_planted")
  private Long plantsPlanted;

  @Column(name = "plants_rejected")
  private Long plantsRejected;

  @Column(name = "first_execution_on")
  private LocalDate firstExecutionOn;

  @Column(name = "last_execution_on")
  private LocalDate lastExecutionOn;

  protected PlantingPlanProgress() {}

  public Long getPlanId() { return planId; }

  public Long getCycleId() { return cycleId; }

  public String getStatus() { return status; }

  public BigDecimal getPlannedAreaHa() { return plannedAreaHa; }

  public Integer getTargetPlants() { return targetPlants; }

  public Long getReservedPlants() { return reservedPlants; }

  public BigDecimal getExecutedAreaHa() { return executedAreaHa; }

  public Long getPlantsPlanted() { return plantsPlanted; }

  public Long getPlantsRejected() { return plantsRejected; }

  public LocalDate getFirstExecutionOn() { return firstExecutionOn; }

  public LocalDate getLastExecutionOn() { return lastExecutionOn; }
}
