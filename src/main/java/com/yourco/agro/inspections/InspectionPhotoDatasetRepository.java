package com.yourco.agro.inspections;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

interface InspectionPhotoDatasetRepository extends Repository<PhytosanitaryInspection, Long> {
  // Only photos of the visit itself, uploaded by the time of the latest review: treatment photos show the
  // application, and later uploads were never seen by the reviewer. The view leaves out the image bytes,
  // free-text notes and reviewer identity.
  String LABELED_PHOTOS = """
    select new com.yourco.agro.inspections.InspectionPhotoDatasetRepository$LabeledPhotoView(
      p.id, p.contentType, p.sizeBytes, p.createdAt, i.id, i.parentInspectionId, f.farm.id, f.id, i.blockId,
      i.rowId, b.crop, b.variety, i.problemCode, pr.name, pr.category, i.assessmentStatus, i.inspectedAt,
      i.reviewedAt, i.inspectedPlants, i.affectedPlants, i.severityPercent, i.severityMethod)
    from PhotoAsset p join PhytosanitaryInspection i on i.id = p.inspectionId
    join Block b on b.id = i.blockId join Field f on f.id = b.field.id
    join PhytosanitaryProblem pr on pr.code = i.problemCode
    where f.farm.id = :farmId and p.treatmentId is null and i.canceledAt is null and i.reviewedAt is not null
      and p.createdAt <= i.reviewedAt and i.assessmentStatus in ('CONFIRMED', 'DISCARDED')
    """;
  // A review moves its photos to the end, so a client that resumes from its cursor also receives re-reviews.
  String REVIEW_ORDER = " order by i.reviewedAt, p.id";

  // A Slice reads one row past the page to tell whether another follows, without counting the collection.
  @Query(LABELED_PHOTOS + REVIEW_ORDER)
  Slice<LabeledPhotoView> findLabeledPhotos(@Param("farmId") Long farmId, Pageable page);

  @Query(LABELED_PHOTOS + """
      and (i.reviewedAt > :reviewedAt or (i.reviewedAt = :reviewedAt and p.id > :photoId))
    """ + REVIEW_ORDER)
  Slice<LabeledPhotoView> findLabeledPhotosAfter(@Param("farmId") Long farmId, @Param("reviewedAt") Instant reviewedAt,
                                                 @Param("photoId") String photoId, Pageable page);

  @Query("""
    select new com.yourco.agro.inspections.InspectionPhotoDatasetRepository$CycleView(
      c.blockId, c.rowId, c.crop, c.variety, c.plantedOn, c.closedOn)
    from CropCycle c
    where c.blockId in :blockIds and c.plantedOn is not null and c.status <> 'CANCELED'
    """)
  List<CycleView> findPlantedCycles(@Param("blockIds") Collection<Long> blockIds);

  record CycleView(Long blockId, Long rowId, String crop, String variety, LocalDate plantedOn, LocalDate closedOn) {
    boolean isGrowingOn(LocalDate day) {
      return !plantedOn.isAfter(day) && (closedOn == null || !closedOn.isBefore(day));
    }
  }

  record LabeledPhotoView(String photoId, String contentType, Integer sizeBytes, Instant uploadedAt,
                          Long inspectionId, Long parentInspectionId, Long farmId, Long fieldId, Long blockId,
                          Long rowId, String blockCrop, String blockVariety, String problemCode, String problemName,
                          String problemCategory, String assessmentStatus, Instant inspectedAt, Instant reviewedAt,
                          Integer inspectedPlants, Integer affectedPlants, Double severityPercent,
                          String severityMethod) {}
}
