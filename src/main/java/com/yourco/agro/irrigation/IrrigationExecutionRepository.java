package com.yourco.agro.irrigation;

import com.yourco.agro.irrigation.IrrigationDtos.ExecutionTotals;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

interface IrrigationExecutionRepository extends JpaRepository<IrrigationExecution, Long>,
  InsertedRecordReload<IrrigationExecution> {
  String SECTOR_EXECUTION = """
    select new com.yourco.agro.irrigation.IrrigationExecutionRepository$SectorExecution(e, p.sectorId)
    from IrrigationExecution e join IrrigationPlan p on p.id = e.planId
    """;

  boolean existsByPlanId(Long planId);

  @Query("""
    select e from IrrigationExecution e join IrrigationPlan p on p.id = e.planId
    join IrrigationSector s on s.id = p.sectorId join Block b on b.id = s.blockId join b.field f
    where f.farm.id = :farmId order by e.startedAt desc, e.id desc
    """)
  List<IrrigationExecution> findFarmExecutions(@Param("farmId") Long farmId);

  /** Executions from the last to finish to the first, after the given position. */
  @Query(SECTOR_EXECUTION + """
     where p.sectorId in :sectorIds
      and (e.endedAt < :beforeEnd or (e.endedAt = :beforeEnd and e.id < :beforeId))
    order by e.endedAt desc, e.id desc
    """)
  List<SectorExecution> findPage(@Param("sectorIds") Collection<Long> sectorIds, @Param("beforeEnd") Instant beforeEnd,
                                 @Param("beforeId") long beforeId, Limit limit);

  @Query("""
    select new com.yourco.agro.irrigation.IrrigationDtos$ExecutionTotals(count(e), coalesce(sum(e.volumeM3), 0bd),
      coalesce(sum(e.durationMinutes), 0bd), count(distinct p.sectorId),
      count(case when e.volumeMode = 'METER' then 1 end))
    from IrrigationExecution e join IrrigationPlan p on p.id = e.planId where p.sectorId in :sectorIds
    """)
  ExecutionTotals sumExecutions(@Param("sectorIds") Collection<Long> sectorIds);

  @Query(SECTOR_EXECUTION + " where p.sectorId in :sectorIds and e.endedAt >= :from and e.endedAt < :until")
  List<SectorExecution> findEndedBetween(@Param("sectorIds") Collection<Long> sectorIds, @Param("from") Instant from,
                                         @Param("until") Instant until);

  @Query(SECTOR_EXECUTION + """
     join (
      select lp.sectorId as sectorId, max(le.endedAt) as endedAt
      from IrrigationExecution le join IrrigationPlan lp on lp.id = le.planId
      where lp.sectorId in :sectorIds group by lp.sectorId
    ) latest on latest.sectorId = p.sectorId and latest.endedAt = e.endedAt
    """)
  List<SectorExecution> findLatestBySector(@Param("sectorIds") Collection<Long> sectorIds);

  @Query("""
    select count(e) from IrrigationExecution e join IrrigationPlan p on p.id = e.planId
    where p.sectorId = :sectorId and e.startedAt < :endedAt and e.endedAt > :startedAt
    """)
  long countOverlapping(@Param("sectorId") Long sectorId, @Param("startedAt") Instant startedAt,
                        @Param("endedAt") Instant endedAt);

  record SectorExecution(IrrigationExecution execution, Long sectorId) {
  }
}
