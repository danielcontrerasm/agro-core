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

interface InspectionTreatmentFollowupRepository extends JpaRepository<InspectionTreatmentFollowup, Long> {
  String FOLLOWUP_VIEW = """
    select new com.yourco.agro.inspections.InspectionTreatmentFollowupRepository$FollowupView(
      f.id, f.inspectionId, f.description, f.product, f.inventoryProductId, f.authorizedByUserId, a.name,
      f.authorizedAt, f.treatmentId, t.createdByUserId, e.name, t.occurredAt, f.productLot, m.quantity, t.quantity,
      t.unit, t.product, t.inventoryLotId, t.inventoryMovementId, f.verifiedByUserId, v.name, f.verifiedAt,
      f.outcome, f.verificationNotes, f.version)
    from InspectionTreatmentFollowup f
    join AppUser a on a.id = f.authorizedByUserId
    left join InspectionTreatment t on t.id = f.treatmentId
    left join InventoryMovement m on m.id = t.inventoryMovementId
    left join AppUser e on e.id = t.createdByUserId
    left join AppUser v on v.id = f.verifiedByUserId
    """;

  @Query(FOLLOWUP_VIEW + " where f.inspectionId = :inspectionId order by f.authorizedAt desc, f.id desc")
  List<FollowupView> findViews(@Param("inspectionId") Long inspectionId);

  @Query(FOLLOWUP_VIEW + " where f.inspectionId = :inspectionId and f.requestId = :requestId")
  List<FollowupView> findRequestViews(@Param("inspectionId") Long inspectionId, @Param("requestId") UUID requestId);

  @Query(FOLLOWUP_VIEW + " where f.inspectionId = :inspectionId and f.id = :followupId")
  List<FollowupView> findFollowupViews(@Param("inspectionId") Long inspectionId,
                                       @Param("followupId") Long followupId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update InspectionTreatmentFollowup f set f.treatmentId = :treatmentId, f.productLot = :productLot,
      f.inventoryProductId = :productId, f.version = f.version + 1
    where f.id = :followupId
    """)
  int recordExecution(@Param("followupId") Long followupId, @Param("treatmentId") Long treatmentId,
                      @Param("productLot") String productLot, @Param("productId") Long productId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update InspectionTreatmentFollowup f set f.verifiedByUserId = :userId, f.verifiedAt = :verifiedAt,
      f.outcome = :outcome, f.verificationNotes = :notes, f.version = f.version + 1
    where f.id = :followupId
    """)
  int recordVerification(@Param("followupId") Long followupId, @Param("userId") Long userId,
                         @Param("verifiedAt") Instant verifiedAt, @Param("outcome") String outcome,
                         @Param("notes") String notes);

  default Optional<TreatmentFollowupDtos.Followup> findRequest(long inspectionId, UUID requestId) {
    return findRequestViews(inspectionId, requestId).stream().findFirst().map(FollowupView::toFollowup);
  }

  default Optional<TreatmentFollowupDtos.Followup> findFollowup(long inspectionId, long followupId) {
    return findFollowupViews(inspectionId, followupId).stream().findFirst().map(FollowupView::toFollowup);
  }

  record FollowupView(Long id, Long inspectionId, String description, String product, Long inventoryProductId,
                      Long authorizedByUserId, String authorizedByName, Instant authorizedAt, Long treatmentId,
                      Long executedByUserId, String executedByName, Instant executedAt, String productLot,
                      BigDecimal inventoryQuantity, Double quantity, String unit, String appliedProduct,
                      Long inventoryLotId, Long inventoryMovementId, Long verifiedByUserId, String verifiedByName,
                      Instant verifiedAt, String outcome, String verificationNotes, Long version) {
    TreatmentFollowupDtos.Followup toFollowup() {
      var status = TreatmentFollowupDtos.Status.AUTHORIZED;
      if (treatmentId != null) {
        status = TreatmentFollowupDtos.Status.EXECUTED;
      }
      if (verifiedAt != null) {
        status = TreatmentFollowupDtos.Status.VERIFIED;
      }
      return new TreatmentFollowupDtos.Followup(id, inspectionId, status, description, product, inventoryProductId,
        authorizedByUserId, authorizedByName, authorizedAt, treatmentId, executedByUserId, executedByName, executedAt,
        productLot, InspectionService.treatmentQuantity(inventoryQuantity, quantity), unit, appliedProduct,
        inventoryLotId, inventoryMovementId, verifiedByUserId, verifiedByName, verifiedAt,
        outcome == null ? null : TreatmentFollowupDtos.Outcome.valueOf(outcome), verificationNotes, version);
    }
  }
}
