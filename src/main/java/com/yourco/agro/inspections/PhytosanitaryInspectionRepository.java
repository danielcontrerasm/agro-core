package com.yourco.agro.inspections;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface PhytosanitaryInspectionRepository extends JpaRepository<PhytosanitaryInspection, Long> {
  String INSPECTION_VIEW = """
    select new com.yourco.agro.inspections.PhytosanitaryInspectionRepository$InspectionView(
      i.id, f.farm.id, i.blockId, i.rowId, i.problemCode, p.name, i.inspectedAt, i.inspectedPlants,
      i.affectedPlants, i.affectedAreaHa, i.symptoms, i.severityPercent, i.severityMethod, i.assessmentStatus,
      i.resolved, i.nextVisit, i.createdByUserId, u.name, i.reviewedByUserId, i.reviewNotes, i.reviewedAt,
      i.version, i.canceledAt, i.canceledByUserId, i.cancellationReason, i.parentInspectionId, i.scheduledVisitDate)
    from PhytosanitaryInspection i join Block b on b.id = i.blockId join Field f on f.id = b.field.id
    join PhytosanitaryProblem p on p.code = i.problemCode join AppUser u on u.id = i.createdByUserId
    """;

  @Query(INSPECTION_VIEW + " where i.id = :inspectionId")
  Optional<InspectionView> findView(@Param("inspectionId") Long inspectionId);

  // An absent filter is a null parameter. PostgreSQL cannot infer the type of a null instant on its own.
  @Query(INSPECTION_VIEW + """
     where f.farm.id = :farmId
      and (:blockId is null or i.blockId = :blockId)
      and (:problemCode is null or i.problemCode = :problemCode)
      and (cast(:from as Instant) is null or i.inspectedAt >= :from)
      and (cast(:to as Instant) is null or i.inspectedAt <= :to)
    order by i.inspectedAt desc, i.id desc
    """)
  List<InspectionView> findFarmViews(@Param("farmId") Long farmId, @Param("blockId") Long blockId,
                                     @Param("problemCode") String problemCode, @Param("from") Instant from,
                                     @Param("to") Instant to);

  @Query("""
    select new com.yourco.agro.inspections.PhytosanitaryInspectionRepository$HealthVisit(
      i.id, i.blockId, i.parentInspectionId, i.inspectedAt, i.nextVisit, i.affectedPlants, i.assessmentStatus,
      i.resolved, i.canceledAt)
    from PhytosanitaryInspection i where i.blockId in :blockIds order by i.inspectedAt, i.id
    """)
  List<HealthVisit> findHealthVisits(@Param("blockIds") Collection<Long> blockIds);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select i.id from PhytosanitaryInspection i where i.id = :inspectionId")
  Optional<Long> lockInspection(@Param("inspectionId") Long inspectionId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update PhytosanitaryInspection i set i.canceledAt = :canceledAt, i.canceledByUserId = :userId,
      i.cancellationReason = :reason, i.version = i.version + 1
    where i.id = :inspectionId and i.version = :version and i.canceledAt is null
    """)
  int cancel(@Param("inspectionId") Long inspectionId, @Param("version") Long version,
             @Param("canceledAt") Instant canceledAt, @Param("userId") Long userId, @Param("reason") String reason);

  @Query("select r.block.id from RowLine r where r.id = :rowId")
  Optional<Long> findRowBlockId(@Param("rowId") Long rowId);

  @Query("select b.areaHa from Block b where b.id = :blockId")
  Optional<Double> findBlockAreaHa(@Param("blockId") Long blockId);

  record HealthVisit(Long id, Long blockId, Long parentInspectionId, Instant inspectedAt, LocalDate nextVisit,
                     Integer affectedPlants, String assessmentStatus, Boolean resolved, Instant canceledAt) {}

  record InspectionView(Long id, Long farmId, Long blockId, Long rowId, String problemCode, String problemName,
                        Instant inspectedAt, Integer inspectedPlants, Integer affectedPlants, Double affectedAreaHa,
                        String symptoms, Double severityPercent, String severityMethod, String assessmentStatus,
                        Boolean resolved, LocalDate nextVisit, Long createdByUserId, String inspectorName,
                        Long reviewedByUserId, String reviewNotes, Instant reviewedAt, Long version,
                        Instant canceledAt, Long canceledByUserId, String cancellationReason,
                        Long parentInspectionId, LocalDate scheduledVisitDate) {
    InspectionDtos.Inspection toInspection() {
      int inspected = inspectedPlants;
      int affected = affectedPlants;
      return new InspectionDtos.Inspection(id, farmId, blockId, rowId, problemCode, problemName, inspectedAt,
        inspected, affected, affectedAreaHa, InspectionDtos.calculateIncidencePercent(inspected, affected), symptoms,
        severityPercent, severityMethod, InspectionDtos.AssessmentStatus.valueOf(assessmentStatus),
        Boolean.TRUE.equals(resolved), nextVisit, createdByUserId, inspectorName, reviewedByUserId, reviewNotes,
        reviewedAt, version, canceledAt, canceledByUserId, cancellationReason, parentInspectionId,
        scheduledVisitDate == null ? nextVisit : scheduledVisitDate);
    }
  }
}
