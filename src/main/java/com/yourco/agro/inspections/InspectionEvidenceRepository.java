package com.yourco.agro.inspections;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface InspectionEvidenceRepository extends JpaRepository<InspectionEvidence, Long> {
  @Query("""
    select new com.yourco.agro.inspections.InspectionEvidenceRepository$EvidenceView(
      e.id, e.inspectionId, e.treatmentId, e.kind, e.s3Key, e.contentType, e.createdByUserId, u.name, e.createdAt)
    from InspectionEvidence e join AppUser u on u.id = e.createdByUserId
    where e.inspectionId = :inspectionId order by e.createdAt desc, e.id desc
    """)
  List<EvidenceView> findViews(@Param("inspectionId") Long inspectionId);

  record EvidenceView(Long id, Long inspectionId, Long treatmentId, String kind, String s3Key, String contentType,
                      Long createdByUserId, String authorName, Instant createdAt) {
    InspectionDtos.Evidence toEvidence() {
      return new InspectionDtos.Evidence(id, inspectionId, treatmentId, InspectionDtos.EvidenceKind.valueOf(kind),
        s3Key, contentType, createdByUserId, authorName, createdAt);
    }
  }
}
