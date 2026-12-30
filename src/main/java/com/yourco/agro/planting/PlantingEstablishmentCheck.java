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
@Table(name = "planting_establishment_check")
@DynamicInsert
public class PlantingEstablishmentCheck {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "cycle_id", nullable = false)
  private Long cycleId;

  @Column(name = "checked_on", nullable = false)
  private LocalDate checkedOn;

  @Column(name = "plants_checked", nullable = false)
  private Integer plantsChecked;

  @Column(name = "surviving_plants", nullable = false)
  private Integer survivingPlants;

  @Column(name = "dead_plants", nullable = false)
  private Integer deadPlants;

  @Column(name = "replaced_plants", nullable = false)
  private Integer replacedPlants = 0;

  @Column(name = "uniformity", length = 100)
  private String uniformity;

  @Column(name = "causes", length = 2000)
  private String causes;

  @Column(name = "notes", length = 4000)
  private String notes;

  @Column(name = "created_by", nullable = false)
  private Long createdBy;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt = Instant.now();

  @Column(name = "row_id")
  private Long rowId;

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getCycleId() { return cycleId; }
  public void setCycleId(Long cycleId) { this.cycleId = cycleId; }

  public LocalDate getCheckedOn() { return checkedOn; }
  public void setCheckedOn(LocalDate checkedOn) { this.checkedOn = checkedOn; }

  public Integer getPlantsChecked() { return plantsChecked; }
  public void setPlantsChecked(Integer plantsChecked) { this.plantsChecked = plantsChecked; }

  public Integer getSurvivingPlants() { return survivingPlants; }
  public void setSurvivingPlants(Integer survivingPlants) { this.survivingPlants = survivingPlants; }

  public Integer getDeadPlants() { return deadPlants; }
  public void setDeadPlants(Integer deadPlants) { this.deadPlants = deadPlants; }

  public Integer getReplacedPlants() { return replacedPlants; }
  public void setReplacedPlants(Integer replacedPlants) { this.replacedPlants = replacedPlants; }

  public String getUniformity() { return uniformity; }
  public void setUniformity(String uniformity) { this.uniformity = uniformity; }

  public String getCauses() { return causes; }
  public void setCauses(String causes) { this.causes = causes; }

  public String getNotes() { return notes; }
  public void setNotes(String notes) { this.notes = notes; }

  public Long getCreatedBy() { return createdBy; }
  public void setCreatedBy(Long createdBy) { this.createdBy = createdBy; }

  public Instant getCreatedAt() { return createdAt; }
  public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

  public Long getRowId() { return rowId; }
  public void setRowId(Long rowId) { this.rowId = rowId; }
}
