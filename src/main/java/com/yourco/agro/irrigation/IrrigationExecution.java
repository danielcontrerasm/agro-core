package com.yourco.agro.irrigation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import org.hibernate.annotations.DynamicInsert;

@Entity
@Table(name = "irrigation_execution")
@DynamicInsert
public class IrrigationExecution {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "plan_id", nullable = false)
  private Long planId;

  @Column(name = "event_id", nullable = false)
  private Long eventId;

  @Column(name = "started_at", nullable = false)
  private Instant startedAt;

  @Column(name = "ended_at", nullable = false)
  private Instant endedAt;

  @Column(name = "volume_m3", nullable = false, precision = 16, scale = 6)
  private BigDecimal volumeM3;

  @Column(name = "duration_minutes", nullable = false, precision = 16, scale = 6)
  private BigDecimal durationMinutes;

  @Column(name = "volume_mode", nullable = false, length = 10)
  private String volumeMode;

  @Column(name = "details", nullable = false)
  private String details;

  @Column(name = "created_by", nullable = false)
  private Long createdBy;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt = Instant.now();

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getPlanId() { return planId; }
  public void setPlanId(Long planId) { this.planId = planId; }

  public Long getEventId() { return eventId; }
  public void setEventId(Long eventId) { this.eventId = eventId; }

  public Instant getStartedAt() { return startedAt; }
  public void setStartedAt(Instant startedAt) { this.startedAt = startedAt; }

  public Instant getEndedAt() { return endedAt; }
  public void setEndedAt(Instant endedAt) { this.endedAt = endedAt; }

  public BigDecimal getVolumeM3() { return volumeM3; }
  public void setVolumeM3(BigDecimal volumeM3) { this.volumeM3 = volumeM3; }

  public BigDecimal getDurationMinutes() { return durationMinutes; }
  public void setDurationMinutes(BigDecimal durationMinutes) { this.durationMinutes = durationMinutes; }

  public String getVolumeMode() { return volumeMode; }
  public void setVolumeMode(String volumeMode) { this.volumeMode = volumeMode; }

  public String getDetails() { return details; }
  public void setDetails(String details) { this.details = details; }

  public Long getCreatedBy() { return createdBy; }
  public void setCreatedBy(Long createdBy) { this.createdBy = createdBy; }

  public Instant getCreatedAt() { return createdAt; }
  public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
