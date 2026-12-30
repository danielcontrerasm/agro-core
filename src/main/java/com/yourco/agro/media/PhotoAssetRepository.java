package com.yourco.agro.media;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

interface PhotoAssetRepository extends JpaRepository<PhotoAsset, String> {
  // The listing columns leave out image_data so that listing photos does not load their bytes.
  String PHOTO_VIEW = """
    select new com.yourco.agro.media.PhotoAssetRepository$PhotoView(
      p.id, p.eventId, p.inspectionId, p.treatmentId, p.analysisId, p.originalName, p.contentType,
      p.sizeBytes, p.createdByUserId, p.createdAt)
    from PhotoAsset p
    """;
  String ORDER = " order by p.createdAt, p.id";

  @Query(PHOTO_VIEW + " where p.id = :photoId")
  List<PhotoView> findPhoto(@Param("photoId") String photoId);

  @Query(PHOTO_VIEW + " where p.eventId = :eventId" + ORDER)
  List<PhotoView> findEventPhotos(@Param("eventId") Long eventId);

  @Query(PHOTO_VIEW + " where p.analysisId = :analysisId" + ORDER)
  List<PhotoView> findAnalysisPhotos(@Param("analysisId") Long analysisId);

  @Query(PHOTO_VIEW + " where p.inspectionId = :inspectionId and p.treatmentId = :treatmentId" + ORDER)
  List<PhotoView> findTreatmentPhotos(@Param("inspectionId") Long inspectionId, @Param("treatmentId") Long treatmentId);

  @Query(PHOTO_VIEW + " where p.inspectionId = :inspectionId" + ORDER)
  List<PhotoView> findInspectionPhotos(@Param("inspectionId") Long inspectionId);

  @Query("select p.imageData from PhotoAsset p where p.id = :photoId")
  Optional<byte[]> findImageData(@Param("photoId") String photoId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select e.id from FieldEvent e where e.id = :eventId")
  Optional<Long> lockEvent(@Param("eventId") Long eventId);

  @Query("""
    select f.farm.id from PhytosanitaryInspection i join Block b on b.id = i.blockId join b.field f
    where i.id = :inspectionId
    """)
  List<Long> findInspectionFarmId(@Param("inspectionId") Long inspectionId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select i.canceledAt from PhytosanitaryInspection i where i.id = :inspectionId")
  Optional<Instant> lockInspectionCanceledAt(@Param("inspectionId") Long inspectionId);

  @Query("select count(*) from InspectionTreatment t where t.id = :treatmentId and t.inspectionId = :inspectionId")
  long countInspectionTreatments(@Param("treatmentId") Long treatmentId, @Param("inspectionId") Long inspectionId);

  @Query("""
    select new com.yourco.agro.media.PhotoAssetRepository$SampleScopeView(f.farm.id, s.createdBy)
    from SoilAnalysis s join Block b on b.id = s.blockId join b.field f
    where s.id = :analysisId
    """)
  List<SampleScopeView> findSampleScope(@Param("analysisId") Long analysisId);

  record PhotoView(String id, Long eventId, Long inspectionId, Long treatmentId, Long analysisId, String originalName,
                   String contentType, Integer sizeBytes, Long createdByUserId, Instant createdAt) {}

  record SampleScopeView(Long farmId, Long authorId) {}
}
