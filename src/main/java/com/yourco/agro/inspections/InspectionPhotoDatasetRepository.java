package com.yourco.agro.inspections;

import java.time.Instant;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

interface InspectionPhotoDatasetRepository extends Repository<PhytosanitaryInspection, Long> {
  // Only photos of the visit itself: treatment photos show the application, not the symptoms. The view leaves out
  // the image bytes, free-text notes and reviewer identity.
  @Query("""
    select new com.yourco.agro.inspections.InspectionPhotoDatasetRepository$LabeledPhotoView(
      p.id, p.contentType, p.sizeBytes, p.createdAt, i.id, i.parentInspectionId, f.farm.id, f.id, i.blockId,
      i.rowId, b.crop, b.variety, i.problemCode, pr.name, pr.category, i.assessmentStatus, i.inspectedAt,
      i.reviewedAt, i.inspectedPlants, i.affectedPlants, i.severityPercent, i.severityMethod)
    from PhotoAsset p join PhytosanitaryInspection i on i.id = p.inspectionId
    join Block b on b.id = i.blockId join Field f on f.id = b.field.id
    join PhytosanitaryProblem pr on pr.code = i.problemCode
    where f.farm.id = :farmId and p.treatmentId is null and i.canceledAt is null and i.reviewedAt is not null
      and i.assessmentStatus in ('CONFIRMED', 'DISCARDED')
    order by i.inspectedAt, i.id, p.createdAt, p.id
    """)
  // A Slice reads one row past the page to tell whether another follows, without counting the collection.
  Slice<LabeledPhotoView> findLabeledPhotos(@Param("farmId") Long farmId, Pageable page);

  record LabeledPhotoView(String photoId, String contentType, Integer sizeBytes, Instant uploadedAt,
                          Long inspectionId, Long parentInspectionId, Long farmId, Long fieldId, Long blockId,
                          Long rowId, String crop, String variety, String problemCode, String problemName,
                          String problemCategory, String assessmentStatus, Instant inspectedAt, Instant reviewedAt,
                          Integer inspectedPlants, Integer affectedPlants, Double severityPercent,
                          String severityMethod) {
    InspectionPhotoDatasetDtos.LabeledPhoto toLabeledPhoto() {
      return new InspectionPhotoDatasetDtos.LabeledPhoto(photoId, "/api/v1/photos/" + photoId + "/content",
        contentType, sizeBytes, uploadedAt, inspectionId, parentInspectionId, farmId, fieldId, blockId, rowId,
        crop, variety, problemCode, problemName, problemCategory,
        InspectionDtos.AssessmentStatus.valueOf(assessmentStatus), inspectedAt, reviewedAt, inspectedPlants,
        affectedPlants, severityPercent, severityMethod);
    }
  }
}
