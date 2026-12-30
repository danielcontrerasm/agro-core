package com.yourco.agro.irrigation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import org.hibernate.annotations.DynamicInsert;

@Entity
@Table(name = "irrigation_recurring_schedule")
@DynamicInsert
public class IrrigationRecurringSchedule {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "sector_id", nullable = false)
  private Long sectorId;

  @Column(name = "start_date", nullable = false)
  private LocalDate startDate;

  @Column(name = "end_date", nullable = false)
  private LocalDate endDate;

  @Column(name = "scheduled_time", nullable = false)
  private LocalTime scheduledTime;

  @Column(name = "recurrence_unit", nullable = false, length = 10)
  private String recurrenceUnit;

  @Column(name = "recurrence_interval", nullable = false)
  private Integer recurrenceInterval;

  @Column(name = "duration_minutes", nullable = false, precision = 16, scale = 6)
  private BigDecimal durationMinutes;

  @Column(name = "volume_m3", nullable = false, precision = 16, scale = 6)
  private BigDecimal volumeM3;

  @Column(name = "assignee_id", nullable = false)
  private Long assigneeId;

  @Column(name = "justification", nullable = false, length = 2000)
  private String justification;

  @Column(name = "instructions", nullable = false, length = 1000)
  private String instructions;

  @Column(name = "status", nullable = false, length = 20)
  private String status = "ACTIVE";

  @Column(name = "version", nullable = false)
  private Long version = 0L;

  @Column(name = "created_by", nullable = false)
  private Long createdBy;

  @Column(name = "cancel_reason", length = 2000)
  private String cancelReason;

  @Column(name = "canceled_at")
  private Instant canceledAt;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt = Instant.now();

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt = Instant.now();

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getSectorId() { return sectorId; }
  public void setSectorId(Long sectorId) { this.sectorId = sectorId; }

  public LocalDate getStartDate() { return startDate; }
  public void setStartDate(LocalDate startDate) { this.startDate = startDate; }

  public LocalDate getEndDate() { return endDate; }
  public void setEndDate(LocalDate endDate) { this.endDate = endDate; }

  public LocalTime getScheduledTime() { return scheduledTime; }
  public void setScheduledTime(LocalTime scheduledTime) { this.scheduledTime = scheduledTime; }

  public String getRecurrenceUnit() { return recurrenceUnit; }
  public void setRecurrenceUnit(String recurrenceUnit) { this.recurrenceUnit = recurrenceUnit; }

  public Integer getRecurrenceInterval() { return recurrenceInterval; }
  public void setRecurrenceInterval(Integer recurrenceInterval) { this.recurrenceInterval = recurrenceInterval; }

  public BigDecimal getDurationMinutes() { return durationMinutes; }
  public void setDurationMinutes(BigDecimal durationMinutes) { this.durationMinutes = durationMinutes; }

  public BigDecimal getVolumeM3() { return volumeM3; }
  public void setVolumeM3(BigDecimal volumeM3) { this.volumeM3 = volumeM3; }

  public Long getAssigneeId() { return assigneeId; }
  public void setAssigneeId(Long assigneeId) { this.assigneeId = assigneeId; }

  public String getJustification() { return justification; }
  public void setJustification(String justification) { this.justification = justification; }

  public String getInstructions() { return instructions; }
  public void setInstructions(String instructions) { this.instructions = instructions; }

  public String getStatus() { return status; }
  public void setStatus(String status) { this.status = status; }

  public Long getVersion() { return version; }
  public void setVersion(Long version) { this.version = version; }

  public Long getCreatedBy() { return createdBy; }
  public void setCreatedBy(Long createdBy) { this.createdBy = createdBy; }

  public String getCancelReason() { return cancelReason; }
  public void setCancelReason(String cancelReason) { this.cancelReason = cancelReason; }

  public Instant getCanceledAt() { return canceledAt; }
  public void setCanceledAt(Instant canceledAt) { this.canceledAt = canceledAt; }

  public Instant getCreatedAt() { return createdAt; }
  public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

  public Instant getUpdatedAt() { return updatedAt; }
  public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
