package com.yourco.agro.inventory;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface InventoryMovementRepository extends JpaRepository<InventoryMovement, Long> {
  String MOVEMENT_VIEW = """
    select new com.yourco.agro.inventory.InventoryMovementRepository$MovementView(
      m.id, m.lotId, m.direction, m.quantity, m.balanceAfter, m.referenceLabel, m.notes, m.createdAt,
      m.createdByUserId, u.name, m.appliedOn, m.unitCostCop, m.costCop, m.adjustmentReason)
    from InventoryMovement m join AppUser u on u.id = m.createdByUserId
    where m.farmId = :farmId
    """;

  @Query(MOVEMENT_VIEW + " and m.id = :movementId")
  Optional<MovementView> findMovement(@Param("farmId") Long farmId, @Param("movementId") Long movementId);

  @Query(MOVEMENT_VIEW + " and m.requestId = :requestId")
  Optional<MovementView> findByRequest(@Param("farmId") Long farmId, @Param("requestId") UUID requestId);

  @Query(MOVEMENT_VIEW + " order by m.id desc limit :limit")
  List<MovementView> findLatest(@Param("farmId") Long farmId, @Param("limit") int limit);

  @Query(MOVEMENT_VIEW + " and m.id < :beforeId order by m.id desc limit :limit")
  List<MovementView> findBefore(@Param("farmId") Long farmId, @Param("beforeId") Long beforeId, @Param("limit") int limit);

  record MovementView(Long id, Long lotId, String direction, BigDecimal quantity, BigDecimal balanceAfter,
                      String reference, String notes, Instant createdAt, Long createdByUserId, String createdBy,
                      LocalDate appliedOn, BigDecimal unitCostCop, BigDecimal costCop, String adjustmentReason) {
  }
}
