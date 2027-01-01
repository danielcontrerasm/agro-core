package com.yourco.agro.fertilization;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface FertilizationApplicationRepository extends JpaRepository<FertilizationApplication, Long> {
  String APPLICATION_VIEW = """
    select new com.yourco.agro.fertilization.FertilizationApplicationRepository$ApplicationView(
      a.id, a.planId, a.eventId, a.taskId, a.details, a.createdBy, a.operationId, a.inventoryLotId,
      a.inventoryMovementId, a.financialEntryId, expense.amount, a.version)
    from FertilizationApplication a
    left join FarmFinancialEntry expense on expense.id = a.financialEntryId
    """;

  @Query(APPLICATION_VIEW + " where a.id = :applicationId")
  Optional<ApplicationView> findApplication(@Param("applicationId") long applicationId);

  @Query(APPLICATION_VIEW + " where a.planId = :planId and a.operationId = :operationId")
  List<ApplicationView> findOperation(@Param("planId") long planId, @Param("operationId") UUID operationId);

  @Query(APPLICATION_VIEW + """
     join FertilizationPlan p on p.id = a.planId
    join Block b on b.id = p.blockId
    where b.field.farm.id = :farmId
    order by a.id desc
    """)
  List<ApplicationView> findFarmApplications(@Param("farmId") long farmId);

  // A plan without applications has no row.
  @Query("""
    select new com.yourco.agro.fertilization.FertilizationApplicationRepository$PlanQuantity(a.planId, sum(a.quantity))
    from FertilizationApplication a where a.planId in :planIds group by a.planId
    """)
  List<PlanQuantity> sumQuantities(@Param("planIds") Collection<Long> planIds);

  record PlanQuantity(Long planId, BigDecimal quantity) {
  }

  @Query("select coalesce(sum(a.quantity), 0) from FertilizationApplication a where a.planId = :planId")
  BigDecimal sumPlanQuantity(@Param("planId") long planId);

  @Query("""
    select coalesce(sum(a.quantity), 0) from FertilizationApplication a
    where a.planId = :planId and a.taskId = :taskId
    """)
  BigDecimal sumTaskQuantity(@Param("planId") long planId, @Param("taskId") Long taskId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("update FertilizationApplication a set a.financialEntryId = :entryId where a.id = :applicationId")
  int linkFinancialEntry(@Param("applicationId") long applicationId, @Param("entryId") long entryId);

  record ApplicationView(Long id, Long planId, Long eventId, Long taskId, String details, Long createdBy,
    UUID operationId, Long inventoryLotId, Long inventoryMovementId, Long financialEntryId, BigDecimal costCop,
    Long version) {
  }
}
