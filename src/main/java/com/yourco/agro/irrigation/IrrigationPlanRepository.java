package com.yourco.agro.irrigation;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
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

  @Query("select coalesce(sum(e.volumeM3), 0) from IrrigationExecution e where e.planId = :planId")
  BigDecimal sumExecutedVolumeM3(@Param("planId") Long planId);

  @Query("select coalesce(sum(e.durationMinutes), 0) from IrrigationExecution e where e.planId = :planId")
  BigDecimal sumExecutedDurationMinutes(@Param("planId") Long planId);

  @Query("""
    select new com.yourco.agro.irrigation.IrrigationPlanRepository$Occurrence(p.id, p.taskId, p.status)
    from IrrigationPlan p where p.recurringScheduleId = :scheduleId and p.occurrenceOn = :occurrenceOn
    """)
  List<Occurrence> findOccurrences(@Param("scheduleId") Long scheduleId, @Param("occurrenceOn") LocalDate occurrenceOn);

  long countByRecurringScheduleIdAndOccurrenceOn(Long recurringScheduleId, LocalDate occurrenceOn);

  long countByRecurringScheduleId(Long recurringScheduleId);

  long countByRecurringScheduleIdAndTaskIdIsNotNull(Long recurringScheduleId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update IrrigationPlan p set p.status = 'CANCELED', p.version = p.version + 1, p.canceledBy = :canceledBy,
      p.cancelReason = :reason, p.canceledAt = instant
    where p.id = :planId
    """)
  int cancelPlan(@Param("planId") Long planId, @Param("canceledBy") Long canceledBy, @Param("reason") String reason);

  record Occurrence(Long id, Long taskId, String status) {
  }
}
