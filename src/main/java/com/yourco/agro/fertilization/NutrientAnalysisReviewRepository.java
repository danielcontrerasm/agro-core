package com.yourco.agro.fertilization;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

interface NutrientAnalysisReviewRepository extends JpaRepository<NutrientAnalysisReview, Long> {
  @Query("""
    select new com.yourco.agro.fertilization.NutrientAnalysisReviewRepository$ReviewView(
      r.analysisId, r.decision, r.notes, r.reviewedBy, r.reviewedAt)
    from NutrientAnalysisReview r where r.analysisId in :analysisIds
    """)
  List<ReviewView> findReviews(@Param("analysisIds") Collection<Long> analysisIds);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update NutrientAnalysisReview r set r.decision = :decision, r.notes = :notes, r.reviewedBy = :reviewedBy,
      r.reviewedAt = instant
    where r.analysisId = :analysisId
    """)
  int updateReview(@Param("analysisId") long analysisId, @Param("decision") String decision,
    @Param("notes") String notes, @Param("reviewedBy") long reviewedBy);

  // reviewed_at keeps the database default, as with the update above.
  @Modifying(flushAutomatically = true)
  @Query("""
    insert into NutrientAnalysisReview (analysisId, decision, notes, reviewedBy)
    values (:analysisId, :decision, :notes, :reviewedBy)
    """)
  int insertReview(@Param("analysisId") long analysisId, @Param("decision") String decision,
    @Param("notes") String notes, @Param("reviewedBy") long reviewedBy);

  record ReviewView(Long analysisId, String decision, String notes, Long reviewedBy, Instant reviewedAt) {
  }
}
