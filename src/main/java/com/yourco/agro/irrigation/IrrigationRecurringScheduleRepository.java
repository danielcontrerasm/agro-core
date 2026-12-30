package com.yourco.agro.irrigation;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

interface IrrigationRecurringScheduleRepository extends JpaRepository<IrrigationRecurringSchedule, Long>,
  InsertedRecordReload<IrrigationRecurringSchedule> {
  @Query("select r.sectorId from IrrigationRecurringSchedule r where r.id = :scheduleId")
  Optional<Long> findSectorId(@Param("scheduleId") Long scheduleId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select r from IrrigationRecurringSchedule r where r.id = :scheduleId")
  Optional<IrrigationRecurringSchedule> lockById(@Param("scheduleId") Long scheduleId);

  @Query("""
    select r from IrrigationRecurringSchedule r join IrrigationSector s on s.id = r.sectorId
    join Block b on b.id = s.blockId join b.field f
    where f.farm.id = :farmId
    order by case r.status when 'ACTIVE' then 0 when 'PAUSED' then 1 else 2 end, r.startDate, r.id
    """)
  List<IrrigationRecurringSchedule> findFarmSchedules(@Param("farmId") Long farmId);

  @Query("""
    select r.id from IrrigationRecurringSchedule r
    where r.status = 'ACTIVE' and r.endDate >= :today order by r.id
    """)
  List<Long> findActiveIds(@Param("today") LocalDate today);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update IrrigationRecurringSchedule r set r.sectorId = :sectorId, r.startDate = :startDate, r.endDate = :endDate,
      r.scheduledTime = :scheduledTime, r.recurrenceUnit = :recurrenceUnit, r.recurrenceInterval = :recurrenceInterval,
      r.durationMinutes = :durationMinutes, r.volumeM3 = :volumeM3, r.assigneeId = :assigneeId,
      r.justification = :justification, r.instructions = :instructions, r.version = r.version + 1, r.updatedAt = instant
    where r.id = :scheduleId and r.version = :version
    """)
  int updateDefinition(@Param("scheduleId") Long scheduleId, @Param("version") Long version,
                       @Param("sectorId") Long sectorId, @Param("startDate") LocalDate startDate,
                       @Param("endDate") LocalDate endDate, @Param("scheduledTime") LocalTime scheduledTime,
                       @Param("recurrenceUnit") String recurrenceUnit, @Param("recurrenceInterval") Integer recurrenceInterval,
                       @Param("durationMinutes") BigDecimal durationMinutes, @Param("volumeM3") BigDecimal volumeM3,
                       @Param("assigneeId") Long assigneeId, @Param("justification") String justification,
                       @Param("instructions") String instructions);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update IrrigationRecurringSchedule r set r.status = :status, r.version = r.version + 1,
      r.cancelReason = :cancelReason, r.canceledAt = :canceledAt, r.updatedAt = instant
    where r.id = :scheduleId and r.version = :version
    """)
  int updateStatus(@Param("scheduleId") Long scheduleId, @Param("version") Long version,
                   @Param("status") String status, @Param("cancelReason") String cancelReason,
                   @Param("canceledAt") Instant canceledAt);
}
