package com.yourco.agro.irrigation;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Limit;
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

  @Query("select p from IrrigationPlan p where p.sectorId in :sectorIds and p.id < :beforeId order by p.id desc")
  List<IrrigationPlan> findPage(@Param("sectorIds") Collection<Long> sectorIds, @Param("beforeId") long beforeId,
                                Limit limit);

  long countBySectorIdIn(Collection<Long> sectorIds);

  /** The scheduled plans of the given days, and the earlier ones that are still waiting for their first execution. */
  @Query("""
    select p from IrrigationPlan p left join FarmTask t on t.id = p.taskId
    where p.sectorId in :sectorIds and p.status = 'SCHEDULED' and (p.scheduledOn in :days
      or (p.scheduledOn < :today and (t.id is null or t.status in ('pending', 'progress', 'blocked'))
        and not exists (select e.id from IrrigationExecution e where e.planId = p.id)))
    """)
  List<IrrigationPlan> findDueAndOnDays(@Param("sectorIds") Collection<Long> sectorIds,
                                        @Param("days") Collection<LocalDate> days, @Param("today") LocalDate today);

  /** The plans of the first day after today on which each sector still has water to apply. */
  @Query("""
    select p from IrrigationPlan p join (
      select n.sectorId as sectorId, min(n.scheduledOn) as scheduledOn
      from IrrigationPlan n left join FarmTask t on t.id = n.taskId
      where n.sectorId in :sectorIds and n.scheduledOn > :today and n.status = 'SCHEDULED'
        and (t.id is null or t.status in ('pending', 'progress', 'blocked'))
        and n.plannedVolumeM3 > (
          select coalesce(sum(e.volumeM3), 0) from IrrigationExecution e where e.planId = n.id)
        and n.plannedDurationMinutes > (
          select coalesce(sum(e.durationMinutes), 0) from IrrigationExecution e where e.planId = n.id)
      group by n.sectorId
    ) next on p.sectorId = next.sectorId and p.scheduledOn = next.scheduledOn
    where p.status = 'SCHEDULED'
    """)
  List<IrrigationPlan> findNextBySector(@Param("sectorIds") Collection<Long> sectorIds, @Param("today") LocalDate today);

  /** The plans whose executions exceed the planned volume or duration, whatever their date. */
  @Query("""
    select p from IrrigationPlan p where p.id in (
      select x.id from IrrigationExecution e join IrrigationPlan x on x.id = e.planId
      where x.sectorId in :sectorIds
      group by x.id, x.plannedVolumeM3, x.plannedDurationMinutes
      having sum(e.volumeM3) > x.plannedVolumeM3 or sum(e.durationMinutes) > x.plannedDurationMinutes)
    """)
  List<IrrigationPlan> findExceeded(@Param("sectorIds") Collection<Long> sectorIds);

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
