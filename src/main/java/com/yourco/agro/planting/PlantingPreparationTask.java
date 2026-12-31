package com.yourco.agro.planting;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "planting_preparation_task")
public class PlantingPreparationTask {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(name = "cycle_id", nullable = false)
  private Long cycleId;

  @Column(name = "task_id", nullable = false)
  private Long taskId;

  @Column(name = "calendar_id")
  private Long calendarId;

  @Column(name = "season_name", nullable = false, length = 150)
  private String seasonName;

  @Column(name = "preparation_lead_days", nullable = false)
  private Integer preparationLeadDays;

  @Column(name = "planned_planting_from", nullable = false)
  private LocalDate plannedPlantingFrom;

  @Column(name = "created_by", nullable = false)
  private Long createdBy;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt = Instant.now();

  protected PlantingPreparationTask() {}

  PlantingPreparationTask(Long cycleId, Long taskId, Long calendarId, String seasonName, Integer preparationLeadDays,
                          LocalDate plannedPlantingFrom, Long createdBy) {
    this.cycleId = cycleId;
    this.taskId = taskId;
    this.calendarId = calendarId;
    this.seasonName = seasonName;
    this.preparationLeadDays = preparationLeadDays;
    this.plannedPlantingFrom = plannedPlantingFrom;
    this.createdBy = createdBy;
  }
}
