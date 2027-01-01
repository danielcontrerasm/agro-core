package com.yourco.agro.tasks;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

interface FarmTaskChangeRepository extends JpaRepository<FarmTaskChange, Long> {
  @Query("""
    select new com.yourco.agro.tasks.TaskDtos$Change(c.id, c.action, c.previousDate, c.scheduledDate,
      c.previousTime, c.scheduledTime, previous.name, assignee.name, c.previousLocation, c.location,
      c.reason, author.name, c.changedAt)
    from FarmTaskChange c
    join AppUser previous on previous.id = c.previousAssigneeId
    join AppUser assignee on assignee.id = c.assigneeId
    join AppUser author on author.id = c.changedByUserId
    where c.taskId = :taskId
    order by c.id desc
    """)
  List<TaskDtos.Change> findChanges(@Param("taskId") Long taskId);
}
