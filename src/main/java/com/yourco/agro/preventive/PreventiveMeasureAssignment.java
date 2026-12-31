package com.yourco.agro.preventive;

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
@Table(name = "preventive_measure_assignment")
@DynamicInsert
public class PreventiveMeasureAssignment {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "template_id", nullable = false)
  private Long templateId;

  // Template text in force when the work was assigned. Null in older rows whose template has not changed.
  @Column(name = "template_name", length = 180)
  private String templateName;

  @Column(name = "template_category", length = 30)
  private String templateCategory;

  @Column(name = "template_instructions", length = 4000)
  private String templateInstructions;

  @Column(name = "block_id", nullable = false)
  private Long blockId;

  @Column(name = "scheduled_for", nullable = false)
  private LocalDate scheduledFor;

  @Column(name = "assigned_to_user_id")
  private Long assignedToUserId;

  @Column(name = "status", nullable = false, length = 20)
  private String status = "PLANNED";

  @Column(name = "completion_notes", length = 4000)
  private String completionNotes;

  @Column(name = "completed_at")
  private Instant completedAt;

  @Column(name = "completed_by_user_id")
  private Long completedByUserId;

  @Column(name = "version", nullable = false)
  private Long version = 0L;

  @Column(name = "created_by_user_id", nullable = false)
  private Long createdByUserId;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt = Instant.now();

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt = Instant.now();

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getTemplateId() { return templateId; }
  public void setTemplateId(Long templateId) { this.templateId = templateId; }

  public String getTemplateName() { return templateName; }
  public void setTemplateName(String templateName) { this.templateName = templateName; }

  public String getTemplateCategory() { return templateCategory; }
  public void setTemplateCategory(String templateCategory) { this.templateCategory = templateCategory; }

  public String getTemplateInstructions() { return templateInstructions; }
  public void setTemplateInstructions(String templateInstructions) { this.templateInstructions = templateInstructions; }

  public Long getBlockId() { return blockId; }
  public void setBlockId(Long blockId) { this.blockId = blockId; }

  public LocalDate getScheduledFor() { return scheduledFor; }
  public void setScheduledFor(LocalDate scheduledFor) { this.scheduledFor = scheduledFor; }

  public Long getAssignedToUserId() { return assignedToUserId; }
  public void setAssignedToUserId(Long assignedToUserId) { this.assignedToUserId = assignedToUserId; }

  public String getStatus() { return status; }
  public void setStatus(String status) { this.status = status; }

  public String getCompletionNotes() { return completionNotes; }
  public void setCompletionNotes(String completionNotes) { this.completionNotes = completionNotes; }

  public Instant getCompletedAt() { return completedAt; }
  public void setCompletedAt(Instant completedAt) { this.completedAt = completedAt; }

  public Long getCompletedByUserId() { return completedByUserId; }
  public void setCompletedByUserId(Long completedByUserId) { this.completedByUserId = completedByUserId; }

  public Long getVersion() { return version; }
  public void setVersion(Long version) { this.version = version; }

  public Long getCreatedByUserId() { return createdByUserId; }
  public void setCreatedByUserId(Long createdByUserId) { this.createdByUserId = createdByUserId; }

  public Instant getCreatedAt() { return createdAt; }
  public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

  public Instant getUpdatedAt() { return updatedAt; }
  public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
