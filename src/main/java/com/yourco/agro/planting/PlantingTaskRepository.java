package com.yourco.agro.planting;

import com.yourco.agro.tasks.FarmTask;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** Farm task reads and status changes driven by planting plans and resowings. */
interface PlantingTaskRepository extends Repository<FarmTask, Long> {
  List<FarmTask> findByIdIn(Collection<Long> taskIds);

  @Query("""
    select new com.yourco.agro.planting.PlantingTaskRepository$PersonName(u.id, u.name)
    from AppUser u where u.id in :userIds
    """)
  List<PersonName> findPersonNames(@Param("userIds") Collection<Long> userIds);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("""
    select new com.yourco.agro.planting.PlantingTaskRepository$TaskAssignment(t.assigneeId, t.status)
    from FarmTask t where t.id = :taskId
    """)
  Optional<TaskAssignment> lockAssignment(@Param("taskId") Long taskId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select t.status from FarmTask t where t.id = :taskId")
  Optional<String> lockStatus(@Param("taskId") Long taskId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update FarmTask t set t.status = 'progress', t.version = t.version + 1, t.updatedAt = instant
    where t.id = :taskId and t.status = 'pending'
    """)
  int startPendingTask(@Param("taskId") Long taskId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("update FarmTask t set t.status = :status, t.version = t.version + 1, t.updatedAt = instant where t.id = :taskId")
  int updateStatus(@Param("taskId") Long taskId, @Param("status") String status);

  // Invalidate even unchanged reviews and blocks so a simultaneous PATCH cannot restart work.
  // A plan owns at most one task, so the execution check of its plan decides the task's fate.
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update FarmTask t set
      t.status = case when t.status = 'review' and exists (
          select 1 from PlantingPlan p join PlantingExecution e on e.planId = p.id
          where p.taskId = t.id and p.cycleId = :cycleId
        ) then 'review' else 'blocked' end,
      t.notes = case when t.status = 'review' and exists (
          select 1 from PlantingPlan p join PlantingExecution e on e.planId = p.id
          where p.taskId = t.id and p.cycleId = :cycleId
        ) then t.notes else coalesce(nullif(t.notes, ''), 'Siembra bloqueada por cierre del ciclo.') end,
      t.version = t.version + 1, t.updatedAt = instant
    where t.status <> 'completed' and t.id in (select p.taskId from PlantingPlan p where p.cycleId = :cycleId)
    """)
  int closePlanTasks(@Param("cycleId") Long cycleId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update FarmTask t set t.status = 'blocked',
      t.notes = coalesce(nullif(t.notes, ''), 'Resiembra cancelada por cierre del ciclo.'),
      t.version = t.version + 1, t.updatedAt = instant
    where t.id in (
      select r.taskId from PlantingResowing r join PlantingEstablishmentCheck s on s.id = r.checkId
      where s.cycleId = :cycleId and r.status = 'SCHEDULED'
    )
    """)
  int blockScheduledResowingTasks(@Param("cycleId") Long cycleId);

  // Work already sent to review can still be approved. Its version changes so a simultaneous PATCH cannot resume it.
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update FarmTask t set
      t.status = case when t.status = 'review' then 'review' else 'blocked' end,
      t.notes = case when t.status = 'review' then t.notes
        else coalesce(nullif(t.notes, ''), 'Preparación bloqueada por cierre del ciclo.') end,
      t.version = t.version + 1, t.updatedAt = instant
    where t.status <> 'completed' and t.id in (select p.taskId from PlantingPreparationTask p where p.cycleId = :cycleId)
    """)
  int closePreparationTask(@Param("cycleId") Long cycleId);

  record PersonName(Long userId, String name) {}

  record TaskAssignment(Long assigneeId, String status) {}
}
