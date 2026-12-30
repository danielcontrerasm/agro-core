package com.yourco.agro.inspections;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface InspectionReviewRepository extends Repository<InspectionReview, InspectionReview.Key> {
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update PhytosanitaryInspection i set i.assessmentStatus = :assessmentStatus, i.resolved = :resolved,
      i.reviewNotes = :reviewNotes, i.reviewedByUserId = :reviewerId, i.reviewedAt = :reviewedAt,
      i.version = i.version + 1
    where i.id = :inspectionId and i.version = :version
    """)
  int updateCurrentAssessment(@Param("inspectionId") Long inspectionId, @Param("version") Long version,
                              @Param("assessmentStatus") String assessmentStatus, @Param("resolved") Boolean resolved,
                              @Param("reviewNotes") String reviewNotes, @Param("reviewerId") Long reviewerId,
                              @Param("reviewedAt") Instant reviewedAt);

  @Modifying(flushAutomatically = true)
  @Query("""
    insert into InspectionReview (inspectionId, version, assessmentStatus, resolved, reviewNotes,
      reviewedByUserId, reviewedAt)
    select i.id, i.version, i.assessmentStatus, i.resolved, i.reviewNotes, i.reviewedByUserId, i.reviewedAt
    from PhytosanitaryInspection i where i.id = :inspectionId
    """)
  int appendCurrentAssessment(@Param("inspectionId") Long inspectionId);

  @Query("""
    select new com.yourco.agro.inspections.InspectionReviewRepository$ReviewView(r.version, r.assessmentStatus,
      r.resolved, r.reviewNotes, r.reviewedByUserId, u.name, r.reviewedAt)
    from InspectionReview r left join AppUser u on u.id = r.reviewedByUserId
    where r.inspectionId = :inspectionId order by r.version desc
    """)
  List<ReviewView> findHistoryViews(@Param("inspectionId") Long inspectionId);

  default boolean updateAssessment(long inspectionId, InspectionDtos.ReviewRequest request, long reviewerId,
                                   Instant reviewedAt) {
    return updateCurrentAssessment(inspectionId, request.version(), request.assessmentStatus().name(), request.resolved(),
      request.reviewNotes(), reviewerId, reviewedAt) == 1;
  }

  default List<InspectionDtos.Review> findHistory(long inspectionId) {
    return findHistoryViews(inspectionId).stream().map(ReviewView::toReview).toList();
  }

  record ReviewView(Long version, String assessmentStatus, Boolean resolved, String reviewNotes,
                    Long reviewedByUserId, String reviewerName, Instant reviewedAt) {
    InspectionDtos.Review toReview() {
      return new InspectionDtos.Review(version, InspectionDtos.AssessmentStatus.valueOf(assessmentStatus),
        Boolean.TRUE.equals(resolved), reviewNotes, reviewedByUserId, reviewerName, reviewedAt);
    }
  }
}
