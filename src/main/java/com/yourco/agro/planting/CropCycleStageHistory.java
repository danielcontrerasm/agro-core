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
@Table(name = "crop_cycle_stage_history")
@DynamicInsert
public class CropCycleStageHistory {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "cycle_id", nullable = false)
  private Long cycleId;

  @Column(name = "stage", nullable = false, length = 20)
  private String stage;

  @Column(name = "observed_on", nullable = false)
  private LocalDate observedOn;

  @Column(name = "notes", length = 4000)
  private String notes;

  @Column(name = "created_by", nullable = false)
  private Long createdBy;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt = Instant.now();

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getCycleId() { return cycleId; }
  public void setCycleId(Long cycleId) { this.cycleId = cycleId; }

  public String getStage() { return stage; }
  public void setStage(String stage) { this.stage = stage; }

  public LocalDate getObservedOn() { return observedOn; }
  public void setObservedOn(LocalDate observedOn) { this.observedOn = observedOn; }

  public String getNotes() { return notes; }
  public void setNotes(String notes) { this.notes = notes; }

  public Long getCreatedBy() { return createdBy; }
  public void setCreatedBy(Long createdBy) { this.createdBy = createdBy; }

  public Instant getCreatedAt() { return createdAt; }
  public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
