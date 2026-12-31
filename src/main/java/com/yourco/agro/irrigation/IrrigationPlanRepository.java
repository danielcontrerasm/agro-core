package com.yourco.agro.irrigation;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

interface IrrigationPlanRepository extends JpaRepository<IrrigationPlan, Long>, InsertedRecordReload<IrrigationPlan> {
  @Query("select p.sectorId from IrrigationPlan p where p.id = :planId")
  Optional<Long> findSectorId(@Param("planId") Long planId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select p from IrrigationPlan p where p.id = :planId")
  Optional<IrrigationPlan> lockById(@Param("planId") Long planId);

  @Query("""
    select p from IrrigationPlan p join IrrigationSector s on s.id = p.sectorId
    join Block b on b.id = s.blockId join b.field f
    where f.farm.id = :farmId order by p.id desc
    """)
  List<IrrigationPlan> findFarmPlans(@Param("farmId") Long farmId);

  // A plan without executions has no row.
  @Query("""
    select new com.yourco.agro.irrigation.IrrigationPlanRepository$ExecutedTotals(
      e.planId, sum(e.volumeM3), sum(e.durationMinutes))
    from IrrigationExecution e where e.planId in :planIds group by e.planId
    """)
  List<ExecutedTotals> sumExecutions(@Param("planIds") Collection<Long> planIds);

  @Query("""
    select new com.yourco.agro.irrigation.IrrigationPlanRepository$Occurrence(
      p.id, p.taskId, p.status, p.recurringScheduleId, p.occurrenceOn)
    from IrrigationPlan p
    where p.recurringScheduleId in :scheduleIds and p.occurrenceOn between :from and :until
    order by p.id
    """)
  List<Occurrence> findOccurrences(@Param("scheduleIds") Collection<Long> scheduleIds, @Param("from") LocalDate from,
                                   @Param("until") LocalDate until);

  long countByRecurringScheduleIdAndOccurrenceOn(Long recurringScheduleId, LocalDate occurrenceOn);

  @Query("""
    select new com.yourco.agro.irrigation.IrrigationPlanRepository$GeneratedTotals(
      p.recurringScheduleId, count(p), count(p.taskId))
    from IrrigationPlan p where p.recurringScheduleId in :scheduleIds group by p.recurringScheduleId
    """)
  List<GeneratedTotals> countGenerated(@Param("scheduleIds") Collection<Long> scheduleIds);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update IrrigationPlan p set p.status = 'CANCELED', p.version = p.version + 1, p.canceledBy = :canceledBy,
      p.cancelReason = :reason, p.canceledAt = instant
    where p.id = :planId
    """)
  int cancelPlan(@Param("planId") Long planId, @Param("canceledBy") Long canceledBy, @Param("reason") String reason);

  record Occurrence(Long id, Long taskId, String status, Long scheduleId, LocalDate occurrenceOn) {
  }

  record ExecutedTotals(Long planId, BigDecimal volumeM3, BigDecimal durationMinutes) {
  }

  record GeneratedTotals(Long scheduleId, Long planCount, Long taskCount) {
  }
}
