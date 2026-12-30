package com.yourco.agro.irrigation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import org.hibernate.annotations.DynamicInsert;
import org.hibernate.annotations.JdbcType;
import org.hibernate.type.descriptor.jdbc.LocalTimeJdbcType;

@Entity
@Table(name = "irrigation_plan_reschedule")
@DynamicInsert
public class IrrigationPlanReschedule {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "plan_id", nullable = false)
  private Long planId;

  @Column(name = "previous_scheduled_on", nullable = false)
  private LocalDate previousScheduledOn;

  // Bound as LocalTime so the TIME(6) column keeps microseconds; the default JDBC Time binding keeps milliseconds.
  @JdbcType(LocalTimeJdbcType.class)
  @Column(name = "previous_scheduled_time", nullable = false)
  private LocalTime previousScheduledTime;

  @Column(name = "scheduled_on", nullable = false)
  private LocalDate scheduledOn;

  @JdbcType(LocalTimeJdbcType.class)
  @Column(name = "scheduled_time", nullable = false)
  private LocalTime scheduledTime;

  @Column(name = "reason", nullable = false, length = 2000)
  private String reason;

  @Column(name = "changed_by", nullable = false)
  private Long changedBy;

  @Column(name = "changed_at", nullable = false)
  private Instant changedAt = Instant.now();

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getPlanId() { return planId; }
  public void setPlanId(Long planId) { this.planId = planId; }

  public LocalDate getPreviousScheduledOn() { return previousScheduledOn; }
  public void setPreviousScheduledOn(LocalDate previousScheduledOn) { this.previousScheduledOn = previousScheduledOn; }

  public LocalTime getPreviousScheduledTime() { return previousScheduledTime; }
  public void setPreviousScheduledTime(LocalTime previousScheduledTime) { this.previousScheduledTime = previousScheduledTime; }

  public LocalDate getScheduledOn() { return scheduledOn; }
  public void setScheduledOn(LocalDate scheduledOn) { this.scheduledOn = scheduledOn; }

  public LocalTime getScheduledTime() { return scheduledTime; }
  public void setScheduledTime(LocalTime scheduledTime) { this.scheduledTime = scheduledTime; }

  public String getReason() { return reason; }
  public void setReason(String reason) { this.reason = reason; }

  public Long getChangedBy() { return changedBy; }
  public void setChangedBy(Long changedBy) { this.changedBy = changedBy; }

  public Instant getChangedAt() { return changedAt; }
  public void setChangedAt(Instant changedAt) { this.changedAt = changedAt; }
}
