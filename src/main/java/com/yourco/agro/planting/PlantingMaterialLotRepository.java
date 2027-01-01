package com.yourco.agro.planting;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

interface PlantingMaterialLotRepository
  extends JpaRepository<PlantingMaterialLot, Long>, PlantingRecordReload<PlantingMaterialLot> {
  @Query("""
    select new com.yourco.agro.planting.PlantingMaterialLotRepository$LotScope(l.farmId, l.cycleId)
    from PlantingMaterialLot l where l.id = :lotId
    """)
  Optional<LotScope> findScope(@Param("lotId") Long lotId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select l from PlantingMaterialLot l where l.id = :lotId")
  Optional<PlantingMaterialLot> lockLot(@Param("lotId") Long lotId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select l from PlantingMaterialLot l where l.id = :lotId and l.farmId = :farmId")
  Optional<PlantingMaterialLot> lockFarmLot(@Param("lotId") Long lotId, @Param("farmId") Long farmId);

  // Projections are read from the view on every call, so stock changed in this transaction is visible.
  @Query("""
    select new com.yourco.agro.planting.PlantingMaterialLotRepository$BalanceView(
      b.quantityAccepted, b.quantityReserved, b.quantityConsumed)
    from PlantingMaterialBalance b where b.materialLotId = :lotId
    """)
  Optional<BalanceView> findBalance(@Param("lotId") Long lotId);

  @Query("""
    select new com.yourco.agro.planting.PlantingMaterialLotRepository$LotWithBalance(
      l, b.quantityAccepted, b.quantityReserved, b.quantityConsumed)
    from PlantingMaterialLot l join PlantingMaterialBalance b on b.materialLotId = l.id
    where l.farmId = :farmId order by l.id desc
    """)
  List<LotWithBalance> findFarmLots(@Param("farmId") Long farmId);

  @Query("select l from PlantingMaterialLot l where l.cycleId = :cycleId or l.id in :usedLotIds order by l.id")
  List<PlantingMaterialLot> findCycleLots(@Param("cycleId") Long cycleId, @Param("usedLotIds") Collection<Long> usedLotIds);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update PlantingMaterialLot l set l.status = :status, l.quantityAccepted = :accepted, l.quantityRejected = :rejected,
      l.version = l.version + 1, l.decidedBy = :userId, l.decidedAt = instant, l.decisionReason = :reason
    where l.id = :lotId
    """)
  int decide(@Param("lotId") Long lotId, @Param("status") String status, @Param("accepted") BigDecimal accepted,
             @Param("rejected") BigDecimal rejected, @Param("userId") Long userId, @Param("reason") String reason);

  record LotScope(Long farmId, Long cycleId) {}

  record BalanceView(BigDecimal accepted, BigDecimal reserved, BigDecimal consumed) {
    MaterialBalance toBalance() {
      return new MaterialBalance(accepted, reserved.longValue(), consumed.longValue());
    }
  }

  record LotWithBalance(PlantingMaterialLot lot, BigDecimal accepted, BigDecimal reserved, BigDecimal consumed) {
    MaterialBalance balance() {
      return new BalanceView(accepted, reserved, consumed).toBalance();
    }
  }

  record MaterialBalance(BigDecimal accepted, long reserved, long consumed) {
    BigDecimal remaining() {
      return accepted.subtract(BigDecimal.valueOf(consumed));
    }

    BigDecimal available() {
      return remaining().subtract(BigDecimal.valueOf(reserved)).max(BigDecimal.ZERO);
    }
  }
}
