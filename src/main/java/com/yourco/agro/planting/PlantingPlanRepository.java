package com.yourco.agro.planting;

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

interface PlantingPlanRepository extends JpaRepository<PlantingPlan, Long>, PlantingRecordReload<PlantingPlan> {
  // Scalar reads bypass the persistence context, so the plan entity is first loaded by its lock.
  @Query("""
    select new com.yourco.agro.planting.PlantingPlanRepository$PlanScope(p.cycleId, c.blockId)
    from PlantingPlan p join CropCycle c on c.id = p.cycleId where p.id = :planId
    """)
  Optional<PlanScope> findScope(@Param("planId") Long planId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select p from PlantingPlan p where p.id = :planId")
  Optional<PlantingPlan> lockPlan(@Param("planId") Long planId);

  List<PlantingPlan> findByCycleIdInOrderByIdDesc(Collection<Long> cycleIds);

  @Query("""
    select new com.yourco.agro.planting.PlantingPlanRepository$PlanWithConsumption(
      p, progress.plantsPlanted + progress.plantsRejected)
    from PlantingPlan p
    join PlantingPlanProgress progress on progress.planId = p.id
    join CropCycle c on c.id = p.cycleId
    join Block b on b.id = c.blockId
    join b.field f
    where f.farm.id = :farmId order by p.id desc
    """)
  List<PlanWithConsumption> findFarmPlans(@Param("farmId") Long farmId);

  @Query("""
    select new com.yourco.agro.planting.PlantingPlanRepository$PlanProgress(p.executedAreaHa, p.plantsPlanted)
    from PlantingPlanProgress p where p.planId = :planId
    """)
  Optional<PlanProgress> findProgress(@Param("planId") Long planId);

  // A cycle without plans has no row; the caller applies the zero defaults.
  @Query("""
    select new com.yourco.agro.planting.PlantingPlanRepository$CycleTotals(
      p.cycleId,
      sum(case when p.status = 'APPROVED' then p.plannedAreaHa end),
      sum(case when p.status = 'APPROVED' then p.targetPlants end),
      sum(p.executedAreaHa), sum(p.plantsPlanted), sum(p.plantsRejected),
      min(p.firstExecutionOn), max(p.lastExecutionOn))
    from PlantingPlanProgress p where p.cycleId in :cycleIds group by p.cycleId
    """)
  List<CycleTotals> summarizeCycles(@Param("cycleIds") Collection<Long> cycleIds);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update PlantingPlan p set p.status = 'APPROVED', p.reservedPlants = p.targetPlants, p.version = p.version + 1,
      p.approvedBy = :userId, p.approvedAt = instant, p.decisionReason = :reason
    where p.id = :planId
    """)
  int approve(@Param("planId") Long planId, @Param("userId") Long userId, @Param("reason") String reason);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update PlantingPlan p set p.status = 'CANCELED', p.version = p.version + 1, p.canceledBy = :userId,
      p.canceledAt = instant, p.decisionReason = :reason
    where p.id = :planId
    """)
  int cancel(@Param("planId") Long planId, @Param("userId") Long userId, @Param("reason") String reason);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("update PlantingPlan p set p.taskId = :taskId, p.version = p.version + 1 where p.id = :planId")
  int linkTask(@Param("planId") Long planId, @Param("taskId") Long taskId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("update PlantingPlan p set p.reservedPlants = greatest(0, p.reservedPlants - :usedPlants) where p.id = :planId")
  int consumeReservation(@Param("planId") Long planId, @Param("usedPlants") Long usedPlants);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("update PlantingPlan p set p.reservedPlants = 0 where p.cycleId = :cycleId and p.reservedPlants > 0")
  int releaseCycleReservations(@Param("cycleId") Long cycleId);

  record PlanScope(Long cycleId, Long blockId) {}

  record PlanWithConsumption(PlantingPlan plan, Long quantityConsumed) {}

  record PlanProgress(BigDecimal areaHa, Long plantsPlanted) {}

  record CycleTotals(Long cycleId, BigDecimal plannedAreaHa, Long targetPlants, BigDecimal executedAreaHa, Long plantsPlanted,
                     Long plantsRejected, LocalDate firstExecutionOn, LocalDate lastExecutionOn) {}
}
