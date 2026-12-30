package com.yourco.agro.planting;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

interface CropCycleRepository extends JpaRepository<CropCycle, Long>, PlantingRecordReload<CropCycle> {
  // Scalar reads bypass the persistence context, so the cycle entity is first loaded by its lock.
  @Query("select c.blockId from CropCycle c where c.id = :cycleId")
  Optional<Long> findBlockId(@Param("cycleId") Long cycleId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select c.id from CropCycle c where c.id = :cycleId")
  Optional<Long> lockCycleId(@Param("cycleId") Long cycleId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select c from CropCycle c where c.id = :cycleId")
  Optional<CropCycle> lockCycle(@Param("cycleId") Long cycleId);

  @Query("""
    select c from CropCycle c join Block b on b.id = c.blockId join b.field f
    where f.farm.id = :farmId order by c.id desc
    """)
  List<CropCycle> findFarmCycles(@Param("farmId") Long farmId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("update CropCycle c set c.status = 'PLANNED', c.version = c.version + 1 where c.id = :cycleId and c.status = 'DRAFT'")
  int markPlanned(@Param("cycleId") Long cycleId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update CropCycle c set c.currentStage = :stage, c.status = :status, c.closedOn = :closedOn, c.version = c.version + 1
    where c.id = :cycleId
    """)
  int updateObservedStage(@Param("cycleId") Long cycleId, @Param("stage") String stage,
                          @Param("status") String status, @Param("closedOn") LocalDate closedOn);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update CropCycle c set
      c.status = case when c.status in ('DRAFT', 'PLANNED') then 'ESTABLISHING' else c.status end,
      c.currentStage = case when c.currentStage = 'PLANNED' then 'ESTABLISHMENT' else c.currentStage end,
      c.plantedOn = least(coalesce(c.plantedOn, :executedOn), :executedOn),
      c.version = c.version + 1
    where c.id = :cycleId
    """)
  int recordPlanting(@Param("cycleId") Long cycleId, @Param("executedOn") LocalDate executedOn);
}
