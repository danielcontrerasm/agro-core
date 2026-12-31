package com.yourco.agro.tasks;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

/** Who replanned or canceled a task, why, and what it looked like before. */
@Entity
@Table(name = "farm_task_change")
public class FarmTaskChange {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "task_id", nullable = false)
  private Long taskId;

  @Column(name = "action", nullable = false, length = 20)
  private String action;

  @Column(name = "previous_status", nullable = false, length = 20)
  private String previousStatus;

  @Column(name = "previous_date", nullable = false)
  private LocalDate previousDate;

  @Column(name = "scheduled_date", nullable = false)
  private LocalDate scheduledDate;

  @Column(name = "previous_time", nullable = false)
  private LocalTime previousTime;

  @Column(name = "scheduled_time", nullable = false)
  private LocalTime scheduledTime;

  @Column(name = "previous_assignee_id", nullable = false)
  private Long previousAssigneeId;

  @Column(name = "assignee_id", nullable = false)
  private Long assigneeId;

  @Column(name = "previous_location", nullable = false)
  private String previousLocation;

  @Column(name = "location", nullable = false)
  private String location;

  @Column(name = "reason", nullable = false, length = 2000)
  private String reason;

  @Column(name = "changed_by_user_id", nullable = false)
  private Long changedByUserId;

  @Column(name = "changed_at", nullable = false)
  private Instant changedAt = Instant.now();

  public Long getId() { return id; }

  public Long getTaskId() { return taskId; }
  public void setTaskId(Long taskId) { this.taskId = taskId; }

  public String getAction() { return action; }
  public void setAction(String action) { this.action = action; }

  public String getPreviousStatus() { return previousStatus; }
  public void setPreviousStatus(String previousStatus) { this.previousStatus = previousStatus; }

  public LocalDate getPreviousDate() { return previousDate; }
  public void setPreviousDate(LocalDate previousDate) { this.previousDate = previousDate; }

  public LocalDate getScheduledDate() { return scheduledDate; }
  public void setScheduledDate(LocalDate scheduledDate) { this.scheduledDate = scheduledDate; }

  public LocalTime getPreviousTime() { return previousTime; }
  public void setPreviousTime(LocalTime previousTime) { this.previousTime = previousTime; }

  public LocalTime getScheduledTime() { return scheduledTime; }
  public void setScheduledTime(LocalTime scheduledTime) { this.scheduledTime = scheduledTime; }

  public Long getPreviousAssigneeId() { return previousAssigneeId; }
  public void setPreviousAssigneeId(Long previousAssigneeId) { this.previousAssigneeId = previousAssigneeId; }

  public Long getAssigneeId() { return assigneeId; }
  public void setAssigneeId(Long assigneeId) { this.assigneeId = assigneeId; }

  public String getPreviousLocation() { return previousLocation; }
  public void setPreviousLocation(String previousLocation) { this.previousLocation = previousLocation; }

  public String getLocation() { return location; }
  public void setLocation(String location) { this.location = location; }

  public String getReason() { return reason; }
  public void setReason(String reason) { this.reason = reason; }

  public Long getChangedByUserId() { return changedByUserId; }
  public void setChangedByUserId(Long changedByUserId) { this.changedByUserId = changedByUserId; }

  public Instant getChangedAt() { return changedAt; }
}
