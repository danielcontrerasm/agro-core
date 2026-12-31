package com.yourco.agro.preventive;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

interface PreventiveMeasureAssigneeChangeRepository extends JpaRepository<PreventiveMeasureAssigneeChange, Long> {
  @Query("""
    select new com.yourco.agro.preventive.PreventiveMeasureDtos$AssigneeChange(
      c.id, c.previousAssigneeId, previous.name, c.assigneeId, assignee.name, c.changedByUserId, author.name, c.changedAt)
    from PreventiveMeasureAssigneeChange c
    left join AppUser previous on previous.id = c.previousAssigneeId
    join AppUser assignee on assignee.id = c.assigneeId
    join AppUser author on author.id = c.changedByUserId
    where c.assignmentId = :assignmentId
    order by c.id desc
    """)
  List<PreventiveMeasureDtos.AssigneeChange> findChanges(@Param("assignmentId") Long assignmentId);
}
