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
import org.hibernate.annotations.DynamicInsert;

@Entity
@Table(name = "irrigation_plan")
@DynamicInsert
public class IrrigationPlan {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "sector_id", nullable = false)
  private Long sectorId;

  @Column(name = "details", nullable = false)
  private String details;

  /** The current date of the turn, equal to scheduledOn in the details. */
  @Column(name = "scheduled_on", nullable = false)
  private LocalDate scheduledOn;

  /** The database generates both planned amounts from the details. Only queries read them. */
  @Column(name = "planned_volume_m3", insertable = false, updatable = false)
  private BigDecimal plannedVolumeM3;

  @Column(name = "planned_duration_minutes", insertable = false, updatable = false)
  private BigDecimal plannedDurationMinutes;

  @Column(name = "task_id")
  private Long taskId;

  @Column(name = "status", nullable = false, length = 20)
  private String status = "SCHEDULED";

  @Column(name = "version", nullable = false)
  private Long version = 0L;

  @Column(name = "created_by", nullable = false)
  private Long createdBy;

  @Column(name = "canceled_by")
  private Long canceledBy;

  @Column(name = "cancel_reason", length = 2000)
  private String cancelReason;

  @Column(name = "canceled_at")
  private Instant canceledAt;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt = Instant.now();

  @Column(name = "recurring_schedule_id")
  private Long recurringScheduleId;

  @Column(name = "occurrence_on")
  private LocalDate occurrenceOn;

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getSectorId() { return sectorId; }
  public void setSectorId(Long sectorId) { this.sectorId = sectorId; }

  public String getDetails() { return details; }
  public void setDetails(String details) { this.details = details; }

  public LocalDate getScheduledOn() { return scheduledOn; }
  public void setScheduledOn(LocalDate scheduledOn) { this.scheduledOn = scheduledOn; }

  public Long getTaskId() { return taskId; }
  public void setTaskId(Long taskId) { this.taskId = taskId; }

  public String getStatus() { return status; }
  public void setStatus(String status) { this.status = status; }

  public Long getVersion() { return version; }
  public void setVersion(Long version) { this.version = version; }

  public Long getCreatedBy() { return createdBy; }
  public void setCreatedBy(Long createdBy) { this.createdBy = createdBy; }

  public Long getCanceledBy() { return canceledBy; }
  public void setCanceledBy(Long canceledBy) { this.canceledBy = canceledBy; }

  public String getCancelReason() { return cancelReason; }
  public void setCancelReason(String cancelReason) { this.cancelReason = cancelReason; }

  public Instant getCanceledAt() { return canceledAt; }
  public void setCanceledAt(Instant canceledAt) { this.canceledAt = canceledAt; }

  public Instant getCreatedAt() { return createdAt; }
  public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

  public Long getRecurringScheduleId() { return recurringScheduleId; }
  public void setRecurringScheduleId(Long recurringScheduleId) { this.recurringScheduleId = recurringScheduleId; }

  public LocalDate getOccurrenceOn() { return occurrenceOn; }
  public void setOccurrenceOn(LocalDate occurrenceOn) { this.occurrenceOn = occurrenceOn; }
}
