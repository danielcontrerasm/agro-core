package com.yourco.agro.inventory;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

interface InventoryLotRepository extends JpaRepository<InventoryLot, Long> {
  // Projections are read from the database, so a balance changed by another transaction is visible after locking.
  String LOT_VIEW = """
    select new com.yourco.agro.inventory.InventoryLotRepository$LotView(
      l.id, l.productId, l.code, l.expiresOn, l.balance, l.unitCostCop)
    from InventoryLot l
    where l.farmId = :farmId
    """;

  @Query(LOT_VIEW + " order by l.expiresOn nulls last, l.id")
  List<LotView> findLots(@Param("farmId") Long farmId);

  @Query(LOT_VIEW + " and l.id = :lotId")
  Optional<LotView> findLot(@Param("farmId") Long farmId, @Param("lotId") Long lotId);

  // Holds the lot until commit so concurrent movements apply to the latest balance.
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(LOT_VIEW + " and l.id = :lotId")
  Optional<LotView> lockLot(@Param("farmId") Long farmId, @Param("lotId") Long lotId);

  @Modifying(flushAutomatically = true)
  @Query("update InventoryLot l set l.unitCostCop = :unitCostCop where l.farmId = :farmId and l.id = :lotId")
  int updateUnitCost(@Param("farmId") Long farmId, @Param("lotId") Long lotId, @Param("unitCostCop") BigDecimal unitCostCop);

  @Modifying(flushAutomatically = true)
  @Query("update InventoryLot l set l.balance = :balance where l.farmId = :farmId and l.id = :lotId")
  int updateBalance(@Param("farmId") Long farmId, @Param("lotId") Long lotId, @Param("balance") BigDecimal balance);

  record LotView(Long id, Long productId, String code, LocalDate expiresOn, BigDecimal balance, BigDecimal unitCostCop) {
  }
}
