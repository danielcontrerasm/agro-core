package com.yourco.agro.preventive;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

interface PreventiveMeasureEvidenceRepository extends JpaRepository<PreventiveMeasureEvidence, Long> {
  @Query("""
    select new com.yourco.agro.preventive.PreventiveMeasureEvidenceRepository$EvidenceView(
      e.id, e.assignmentId, e.kind, e.s3Key, e.contentType, e.createdByUserId, u.name, e.createdAt)
    from PreventiveMeasureEvidence e join AppUser u on u.id = e.createdByUserId
    where e.assignmentId in :assignmentIds
    order by e.createdAt desc, e.id desc
    """)
  List<EvidenceView> findEvidence(@Param("assignmentIds") Collection<Long> assignmentIds);

  record EvidenceView(Long id, Long assignmentId, String kind, String s3Key, String contentType,
                      Long createdByUserId, String authorName, Instant createdAt) {}
}
