package com.yourco.agro.preventive;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "preventive_measure_assignee_change")
public class PreventiveMeasureAssigneeChange {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "assignment_id", nullable = false)
  private Long assignmentId;

  // Null when the assignment had no assignee.
  @Column(name = "previous_assignee_id")
  private Long previousAssigneeId;

  @Column(name = "assignee_id", nullable = false)
  private Long assigneeId;

  @Column(name = "changed_by_user_id", nullable = false)
  private Long changedByUserId;

  @Column(name = "changed_at", nullable = false)
  private Instant changedAt = Instant.now();

  protected PreventiveMeasureAssigneeChange() {}

  PreventiveMeasureAssigneeChange(Long assignmentId, Long previousAssigneeId, Long assigneeId, Long changedByUserId) {
    this.assignmentId = assignmentId;
    this.previousAssigneeId = previousAssigneeId;
    this.assigneeId = assigneeId;
    this.changedByUserId = changedByUserId;
  }
}
