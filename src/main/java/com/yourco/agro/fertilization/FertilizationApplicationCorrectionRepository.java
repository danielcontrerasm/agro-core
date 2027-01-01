package com.yourco.agro.fertilization;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface FertilizationApplicationCorrectionRepository extends JpaRepository<FertilizationApplicationCorrection, Long> {
  Optional<FertilizationApplicationCorrection> findByApplicationIdAndOperationId(Long applicationId, UUID operationId);

  List<FertilizationApplicationCorrection> findByApplicationIdInOrderByIdDesc(Collection<Long> applicationIds);

  @Query("""
    select new com.yourco.agro.fertilization.FertilizationApplicationCorrectionRepository$RecordedApplication(
      a.quantity, a.version, a.details, a.eventId, a.inventoryLotId, a.inventoryMovementId, m.unitCostCop,
      a.financialEntryId, e.amount)
    from FertilizationApplication a
    left join InventoryMovement m on m.id = a.inventoryMovementId
    left join FarmFinancialEntry e on e.id = a.financialEntryId
    where a.id = :applicationId
    """)
  Optional<RecordedApplication> findRecordedApplication(@Param("applicationId") long applicationId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update FertilizationApplication a set a.quantity = :quantity, a.details = :details, a.version = a.version + 1
    where a.id = :applicationId
    """)
  int updateApplication(@Param("applicationId") long applicationId, @Param("quantity") BigDecimal quantity,
    @Param("details") String details);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("update FieldEvent e set e.notes = concat(e.notes, :note) where e.id = :eventId")
  int appendEventNote(@Param("eventId") long eventId, @Param("note") String note);

  record RecordedApplication(BigDecimal quantity, Long version, String details, Long eventId, Long inventoryLotId,
    Long inventoryMovementId, BigDecimal unitCostCop, Long financialEntryId, BigDecimal costCop) {
  }
}
