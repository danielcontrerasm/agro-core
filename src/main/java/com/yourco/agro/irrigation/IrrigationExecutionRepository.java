package com.yourco.agro.irrigation;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

interface IrrigationExecutionRepository extends JpaRepository<IrrigationExecution, Long>,
  InsertedRecordReload<IrrigationExecution> {
  boolean existsByPlanId(Long planId);

  @Query("""
    select e from IrrigationExecution e join IrrigationPlan p on p.id = e.planId
    join IrrigationSector s on s.id = p.sectorId join Block b on b.id = s.blockId join b.field f
    where f.farm.id = :farmId order by e.startedAt desc, e.id desc
    """)
  List<IrrigationExecution> findFarmExecutions(@Param("farmId") Long farmId);

  @Query("""
    select count(e) from IrrigationExecution e join IrrigationPlan p on p.id = e.planId
    where p.sectorId = :sectorId and e.startedAt < :endedAt and e.endedAt > :startedAt
    """)
  long countOverlapping(@Param("sectorId") Long sectorId, @Param("startedAt") Instant startedAt,
                        @Param("endedAt") Instant endedAt);
}
