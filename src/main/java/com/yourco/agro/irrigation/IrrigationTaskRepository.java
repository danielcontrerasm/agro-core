package com.yourco.agro.irrigation;

import com.yourco.agro.tasks.FarmTask;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

interface IrrigationTaskRepository extends JpaRepository<FarmTask, Long> {
  @Query("""
    select new com.yourco.agro.irrigation.IrrigationTaskRepository$TaskStatus(t.id, t.status)
    from FarmTask t where t.id in :taskIds
    """)
  List<TaskStatus> findStatuses(@Param("taskIds") Collection<Long> taskIds);

  record TaskStatus(Long taskId, String status) {
  }

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("""
    select new com.yourco.agro.irrigation.IrrigationTaskRepository$TaskAssignment(t.assigneeId, t.status)
    from FarmTask t where t.id = :taskId
    """)
  Optional<TaskAssignment> lockAssignment(@Param("taskId") Long taskId);

  @Modifying(flushAutomatically = true)
  @Query("""
    update FarmTask t set t.status = 'progress', t.version = t.version + 1, t.updatedAt = instant
    where t.id = :taskId and t.status = 'pending'
    """)
  int startPendingTask(@Param("taskId") Long taskId);

  // The time travels as text so PostgreSQL keeps its microseconds; a bound LocalTime keeps only milliseconds.
  @Modifying(flushAutomatically = true)
  @Query("""
    update FarmTask t set t.scheduledDate = :scheduledOn, t.scheduledTime = cast(:scheduledTime as LocalTime),
      t.version = t.version + 1, t.updatedAt = instant
    where t.id = :taskId and t.status in ('pending', 'progress', 'blocked')
    """)
  int rescheduleOpenTask(@Param("taskId") Long taskId, @Param("scheduledOn") LocalDate scheduledOn,
                         @Param("scheduledTime") String scheduledTime);

  record TaskAssignment(Long assigneeId, String status) {
  }
}
