package com.yourco.agro.planting;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import static com.yourco.agro.planting.PlantingDtos.*;

interface PlantingExecutionRepository extends JpaRepository<PlantingExecution, Long> {
  @Query("""
    select new com.yourco.agro.planting.PlantingExecutionRepository$ExecutionWithCycle(e, p.cycleId)
    from PlantingExecution e
    join PlantingPlan p on p.id = e.planId
    join CropCycle c on c.id = p.cycleId
    join Block b on b.id = c.blockId
    join b.field f
    where f.farm.id = :farmId order by e.executedOn desc, e.id desc
    """)
  List<ExecutionWithCycle> findFarmExecutions(@Param("farmId") Long farmId);

  @Query("""
    select e from PlantingExecution e join PlantingPlan p on p.id = e.planId
    where p.cycleId = :cycleId order by e.executedOn, e.id
    """)
  List<PlantingExecution> findCycleExecutions(@Param("cycleId") Long cycleId);

  // A retry may arrive after another transaction committed it, so read the row instead of a cached entity.
  @Query("""
    select new com.yourco.agro.planting.PlantingExecutionRepository$RecordedExecution(
      e.id, e.planId, e.eventId, e.executedOn, e.areaHa, e.plantsPlanted, e.plantsRejected,
      e.locationDetails, e.operatorNotes)
    from PlantingExecution e where e.planId = :planId and e.requestId = :requestId
    """)
  Optional<RecordedExecution> findExecution(@Param("planId") Long planId, @Param("requestId") UUID requestId);

  record ExecutionWithCycle(PlantingExecution execution, Long cycleId) {}

  record RecordedExecution(Long id, Long planId, Long eventId, LocalDate executedOn,
                           BigDecimal areaHa, Integer plantsPlanted, Integer plantsRejected,
                           String locationDetails, String operatorNotes) {
    ExecutionReceipt receipt() {
      return new ExecutionReceipt(id, planId, eventId, executedOn, areaHa, plantsPlanted);
    }

    boolean matches(ExecutionRequest request) {
      return executedOn.equals(request.executedOn())
        && areaHa.compareTo(request.areaHa()) == 0
        && plantsPlanted.equals(request.plantsPlanted())
        && plantsRejected.equals(request.plantsRejected())
        && Objects.equals(locationDetails, request.locationDetails())
        && Objects.equals(operatorNotes, request.operatorNotes());
    }
  }
}
