package com.yourco.agro.inspections;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface InspectionTreatmentRepository extends JpaRepository<InspectionTreatment, Long> {
  String TREATMENT_VIEW = """
    select new com.yourco.agro.inspections.InspectionTreatmentRepository$TreatmentView(
      t.id, t.inspectionId, t.occurredAt, t.description, t.product, t.quantity, t.unit, t.createdByUserId, u.name,
      t.inventoryLotId, t.inventoryLotCode, t.inventoryMovementId, m.quantity, fu.id)
    from InspectionTreatment t join AppUser u on u.id = t.createdByUserId
    left join InventoryMovement m on m.id = t.inventoryMovementId
    left join InspectionTreatmentFollowup fu on fu.treatmentId = t.id
    """;

  @Query(TREATMENT_VIEW + " where t.inspectionId = :inspectionId order by t.occurredAt desc, t.id desc")
  List<TreatmentView> findViews(@Param("inspectionId") Long inspectionId);

  @Query(TREATMENT_VIEW + " where t.inspectionId = :inspectionId and t.operationId = :operationId")
  List<TreatmentView> findOperationViews(@Param("inspectionId") Long inspectionId,
                                         @Param("operationId") UUID operationId);

  @Query(TREATMENT_VIEW + " where t.id = :treatmentId")
  Optional<TreatmentView> findView(@Param("treatmentId") Long treatmentId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update InspectionTreatment t set t.inventoryLotId = :lotId, t.inventoryLotCode = :lotCode,
      t.inventoryMovementId = :movementId, t.financialEntryId = :expenseId
    where t.id = :treatmentId
    """)
  int linkApplication(@Param("treatmentId") Long treatmentId, @Param("lotId") Long lotId,
                      @Param("lotCode") String lotCode, @Param("movementId") Long movementId,
                      @Param("expenseId") Long expenseId);

  default Optional<TreatmentView> findOperationView(Long inspectionId, UUID operationId) {
    return findOperationViews(inspectionId, operationId).stream().findFirst();
  }

  record TreatmentView(Long id, Long inspectionId, Instant occurredAt, String description, String product,
                       Double quantity, String unit, Long createdByUserId, String authorName, Long inventoryLotId,
                       String inventoryLotCode, Long inventoryMovementId, BigDecimal inventoryQuantity,
                       Long followupId) {
    InspectionDtos.Treatment toTreatment() {
      return new InspectionDtos.Treatment(id, inspectionId, occurredAt, description, product,
        InspectionService.treatmentQuantity(inventoryQuantity, quantity), unit, createdByUserId, authorName,
        inventoryLotId, inventoryLotCode, inventoryMovementId);
    }
  }
}
