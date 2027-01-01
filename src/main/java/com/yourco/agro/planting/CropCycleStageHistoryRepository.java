package com.yourco.agro.planting;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

interface CropCycleStageHistoryRepository extends JpaRepository<CropCycleStageHistory, Long> {
  List<CropCycleStageHistory> findByCycleIdInOrderByObservedOnDescIdDesc(Collection<Long> cycleIds);

  @Query("""
    select new com.yourco.agro.planting.CropCycleStageHistoryRepository$ClosureRecord(s.createdBy, s.notes)
    from CropCycleStageHistory s
    where s.cycleId = :cycleId and s.stage = 'CLOSED' and s.observedOn = :observedOn
    """)
  List<ClosureRecord> findClosures(@Param("cycleId") Long cycleId, @Param("observedOn") LocalDate observedOn,
                                   Limit limit);

  // A later closure does not count while field work dated after it is still on record.
  // Creating a cycle records its planned start as PLANNED. While that date is ahead it is a plan, not an observation.
  @Query("""
    select case when count(*) > 0 then true else false end
    from CropCycleStageHistory s
    where s.cycleId = :cycleId and s.observedOn > :observedOn
      and not (s.stage = 'PLANNED' and s.observedOn > :today)
      and (s.stage <> 'CLOSED' or not exists (
        select 1 from PlantingCycleFieldDate d where d.cycleId = s.cycleId and d.executedOn > s.observedOn
      ))
    """)
  boolean hasLaterObservation(@Param("cycleId") Long cycleId, @Param("observedOn") LocalDate observedOn,
                              @Param("today") LocalDate today);

  @Query("""
    select case when count(*) > 0 then true else false end
    from PlantingCycleFieldDate d where d.cycleId = :cycleId and d.executedOn > :observedOn
    """)
  boolean hasLaterFieldWork(@Param("cycleId") Long cycleId, @Param("observedOn") LocalDate observedOn);

  record ClosureRecord(Long createdBy, String notes) {}
}
