package com.yourco.agro.fertilization;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

interface FertilizationPlanRepository extends JpaRepository<FertilizationPlan, Long> {
  // Projections are read from the database on every call, so a locked read sees concurrent changes.
  String PLAN_VIEW = """
    select new com.yourco.agro.fertilization.FertilizationPlanRepository$PlanView(
      p.id, p.blockId, p.analysisId, p.inspectionId, p.details, p.totalQuantity, p.status, p.version, p.taskId,
      p.createdBy, p.approvedBy, p.approvedAt, p.decisionReason, p.canceledBy, p.canceledAt, p.productId,
      p.recurrence, p.recurrenceUntil, p.inventoryProductId)
    from FertilizationPlan p
    """;

  @Query(PLAN_VIEW + " where p.id = :planId")
  Optional<PlanView> findPlan(@Param("planId") long planId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(PLAN_VIEW + " where p.id = :planId")
  Optional<PlanView> lockPlan(@Param("planId") long planId);

  @Query(PLAN_VIEW + """
     join Block b on b.id = p.blockId
    where b.field.farm.id = :farmId
    order by p.id desc
    """)
  List<PlanView> findFarmPlans(@Param("farmId") long farmId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update FertilizationPlan p set p.status = 'APPROVED', p.version = p.version + 1, p.decisionReason = :reason,
      p.approvedBy = :userId, p.approvedAt = instant
    where p.id = :planId
    """)
  int approvePlan(@Param("planId") long planId, @Param("reason") String reason, @Param("userId") long userId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update FertilizationPlan p set p.status = 'CANCELED', p.version = p.version + 1, p.decisionReason = :reason,
      p.canceledBy = :userId, p.canceledAt = instant
    where p.id = :planId
    """)
  int cancelPlan(@Param("planId") long planId, @Param("reason") String reason, @Param("userId") long userId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("update FertilizationPlan p set p.taskId = :taskId, p.version = p.version + 1 where p.id = :planId")
  int linkFirstTask(@Param("planId") long planId, @Param("taskId") long taskId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("update FertilizationPlan p set p.inventoryProductId = :inventoryProductId where p.id = :planId")
  int bindInventoryProduct(@Param("planId") long planId, @Param("inventoryProductId") long inventoryProductId);

  record PlanView(Long id, Long blockId, Long analysisId, Long inspectionId, String details,
    BigDecimal totalQuantity, String status, Long version, Long taskId, Long createdBy, Long approvedBy,
    Instant approvedAt, String decisionReason, Long canceledBy, Instant canceledAt, Long productId,
    String recurrence, LocalDate recurrenceUntil, Long inventoryProductId) {
  }
}
