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
import org.hibernate.annotations.DynamicInsert;

@Entity
@Table(name = "farm_task")
@DynamicInsert
public class FarmTask {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "farm_id", nullable = false)
  private Long farmId;

  @Column(name = "field_id")
  private Long fieldId;

  @Column(name = "block_id")
  private Long blockId;

  @Column(name = "assignee_id", nullable = false)
  private Long assigneeId;

  @Column(name = "title", nullable = false, length = 150)
  private String title;

  @Column(name = "activity", nullable = false, length = 20)
  private String activity;

  @Column(name = "scheduled_date", nullable = false)
  private LocalDate scheduledDate;

  @Column(name = "scheduled_time", nullable = false)
  private LocalTime scheduledTime;

  @Column(name = "priority", nullable = false, length = 10)
  private String priority;

  @Column(name = "status", nullable = false, length = 20)
  private String status = "pending";

  @Column(name = "instructions", nullable = false, length = 4000)
  private String instructions;

  @Column(name = "notes", length = 4000)
  private String notes;

  @Column(name = "version", nullable = false)
  private Long version = 0L;

  @Column(name = "created_by_user_id", nullable = false)
  private Long createdByUserId;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt = Instant.now();

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt = Instant.now();

  @Column(name = "inspection_id")
  private Long inspectionId;

  @Column(name = "followup_inspection_id")
  private Long followupInspectionId;

  @Column(name = "inspection_work_active")
  private Boolean inspectionWorkActive;

  @Column(name = "fertilization_canceled", nullable = false)
  // Left null on insert so the column default applies.
  private Boolean fertilizationCanceled;

  @Column(name = "canceled", nullable = false)
  // Left null on insert so the column default applies.
  private Boolean canceled;

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getFarmId() { return farmId; }
  public void setFarmId(Long farmId) { this.farmId = farmId; }

  public Long getFieldId() { return fieldId; }
  public void setFieldId(Long fieldId) { this.fieldId = fieldId; }

  public Long getBlockId() { return blockId; }
  public void setBlockId(Long blockId) { this.blockId = blockId; }

  public Long getAssigneeId() { return assigneeId; }
  public void setAssigneeId(Long assigneeId) { this.assigneeId = assigneeId; }

  public String getTitle() { return title; }
  public void setTitle(String title) { this.title = title; }

  public String getActivity() { return activity; }
  public void setActivity(String activity) { this.activity = activity; }

  public LocalDate getScheduledDate() { return scheduledDate; }
  public void setScheduledDate(LocalDate scheduledDate) { this.scheduledDate = scheduledDate; }

  public LocalTime getScheduledTime() { return scheduledTime; }
  public void setScheduledTime(LocalTime scheduledTime) { this.scheduledTime = scheduledTime; }

  public String getPriority() { return priority; }
  public void setPriority(String priority) { this.priority = priority; }

  public String getStatus() { return status; }
  public void setStatus(String status) { this.status = status; }

  public String getInstructions() { return instructions; }
  public void setInstructions(String instructions) { this.instructions = instructions; }

  public String getNotes() { return notes; }
  public void setNotes(String notes) { this.notes = notes; }

  public Long getVersion() { return version; }
  public void setVersion(Long version) { this.version = version; }

  public Long getCreatedByUserId() { return createdByUserId; }
  public void setCreatedByUserId(Long createdByUserId) { this.createdByUserId = createdByUserId; }

  public Instant getCreatedAt() { return createdAt; }
  public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

  public Instant getUpdatedAt() { return updatedAt; }
  public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }

  public Long getInspectionId() { return inspectionId; }
  public void setInspectionId(Long inspectionId) { this.inspectionId = inspectionId; }

  public Long getFollowupInspectionId() { return followupInspectionId; }
  public void setFollowupInspectionId(Long followupInspectionId) { this.followupInspectionId = followupInspectionId; }

  public Boolean getInspectionWorkActive() { return inspectionWorkActive; }
  public void setInspectionWorkActive(Boolean inspectionWorkActive) { this.inspectionWorkActive = inspectionWorkActive; }

  public Boolean getFertilizationCanceled() { return fertilizationCanceled; }
  public void setFertilizationCanceled(Boolean fertilizationCanceled) { this.fertilizationCanceled = fertilizationCanceled; }

  public Boolean getCanceled() { return canceled; }
  public void setCanceled(Boolean canceled) { this.canceled = canceled; }
}
