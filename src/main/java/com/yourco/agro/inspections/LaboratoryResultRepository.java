package com.yourco.agro.inspections;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.yourco.agro.inspections.InspectionLaboratoryDtos.*;

interface LaboratoryResultRepository extends JpaRepository<InspectionLaboratoryResult, Long> {
  record Sample(Long id, String reference, Instant collectedAt, Instant receivedAt) {}

  String RESULT_VIEW = """
    select new com.yourco.agro.inspections.LaboratoryResultRepository$ResultView(
      r.id, r.inspectionId, r.sampleReference, r.laboratory, r.sampledOn, r.resultOn, r.outcome, r.notes,
      r.reportReference, r.createdByUserId, u.name, r.createdAt, r.sampleId, r.sampleLinkedByUserId,
      r.sampleLinkedAt, d.originalName, d.sizeBytes, d.uploadedByUserId, uploader.name, d.uploadedAt)
    from InspectionLaboratoryResult r join AppUser u on u.id = r.createdByUserId
    left join InspectionLaboratoryReport d on d.resultId = r.id
    left join AppUser uploader on uploader.id = d.uploadedByUserId
    """;

  @Query(RESULT_VIEW + " where r.inspectionId = :inspectionId order by r.resultOn desc, r.id desc")
  List<ResultView> findInspectionViews(@Param("inspectionId") Long inspectionId);

  @Query(RESULT_VIEW + " where r.sampleId = :sampleId order by r.resultOn desc, r.id desc")
  List<ResultView> findSampleViews(@Param("sampleId") Long sampleId);

  @Query(RESULT_VIEW + " where r.inspectionId = :inspectionId and r.id = :resultId")
  List<ResultView> findResultViews(@Param("inspectionId") Long inspectionId, @Param("resultId") Long resultId);

  @Query(RESULT_VIEW + " where r.inspectionId = :inspectionId and r.requestId = :requestId")
  List<ResultView> findRequestViews(@Param("inspectionId") Long inspectionId, @Param("requestId") UUID requestId);

  @Query("""
    select new com.yourco.agro.inspections.LaboratoryResultRepository$Sample(s.id, s.reference, s.collectedAt,
      e.occurredAt)
    from InspectionFocusSample s
    left join InspectionSampleCustodyEvent e on s.id = e.sampleId and e.type = 'RECEIVED'
    where s.focusId = :focusId and s.id = :sampleId
    """)
  List<Sample> findSamples(@Param("focusId") Long focusId, @Param("sampleId") Long sampleId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update InspectionLaboratoryResult r set r.sampleId = :sampleId, r.sampleLinkedByUserId = :userId,
      r.sampleLinkedAt = instant
    where r.id = :resultId
    """)
  int linkSample(@Param("resultId") Long resultId, @Param("sampleId") Long sampleId, @Param("userId") Long userId);

  // Inserted without a value for uploaded_at so the column default keeps the database clock.
  @Modifying(flushAutomatically = true)
  @Query("""
    insert into InspectionLaboratoryReport (resultId, originalName, sizeBytes, documentBytes, uploadedByUserId)
    values (:resultId, :originalName, :sizeBytes, :documentBytes, :userId)
    """)
  int insertReport(@Param("resultId") Long resultId, @Param("originalName") String originalName,
                   @Param("sizeBytes") Integer sizeBytes, @Param("documentBytes") byte[] documentBytes,
                   @Param("userId") Long userId);

  @Query("select d.documentBytes from InspectionLaboratoryReport d where d.resultId = :resultId")
  Optional<byte[]> findReportBytes(@Param("resultId") Long resultId);

  default List<LaboratoryResult> listForInspection(long inspectionId) {
    return findInspectionViews(inspectionId).stream().map(ResultView::toResult).toList();
  }

  default List<LaboratoryResult> listForSample(long sampleId) {
    return findSampleViews(sampleId).stream().map(ResultView::toResult).toList();
  }

  default Optional<LaboratoryResult> findResult(long inspectionId, long resultId) {
    return findResultViews(inspectionId, resultId).stream().findFirst().map(ResultView::toResult);
  }

  default Optional<LaboratoryResult> findRequest(long inspectionId, UUID requestId) {
    return findRequestViews(inspectionId, requestId).stream().findFirst().map(ResultView::toResult);
  }

  default Optional<Sample> findSample(long focusId, long sampleId) {
    return findSamples(focusId, sampleId).stream().findFirst();
  }

  default long insert(long inspectionId, RecordResult request, long userId) {
    var result = new InspectionLaboratoryResult();
    result.setInspectionId(inspectionId);
    result.setRequestId(request.requestId());
    result.setSampleReference(request.sampleReference());
    result.setLaboratory(request.laboratory());
    result.setSampledOn(request.sampledOn());
    result.setResultOn(request.resultOn());
    result.setOutcome(request.outcome().name());
    result.setNotes(request.notes());
    result.setReportReference(request.reportReference());
    result.setCreatedByUserId(userId);
    return saveAndFlush(result).getId();
  }

  default void storeReport(long resultId, String originalName, byte[] bytes, long userId) {
    insertReport(resultId, originalName, bytes.length, bytes, userId);
  }

  default byte[] readReport(long resultId) {
    return findReportBytes(resultId).orElse(null);
  }

  record ResultView(Long id, Long inspectionId, String sampleReference, String laboratory, LocalDate sampledOn,
                    LocalDate resultOn, String outcome, String notes, String reportReference, Long createdByUserId,
                    String createdByName, Instant createdAt, Long sampleId, Long sampleLinkedByUserId,
                    Instant sampleLinkedAt, String reportName, Integer reportSizeBytes, Long reportUploadedByUserId,
                    String reportUploadedByName, Instant reportUploadedAt) {
    LaboratoryResult toResult() {
      var report = reportUploadedAt == null ? null : new Report(reportName, reportSizeBytes, reportUploadedByUserId,
        reportUploadedByName, reportUploadedAt);
      return new LaboratoryResult(id, inspectionId, sampleReference, laboratory, sampledOn, resultOn,
        Outcome.valueOf(outcome), notes, reportReference, createdByUserId, createdByName, createdAt, sampleId,
        sampleLinkedByUserId, sampleLinkedAt, report);
    }
  }
}
