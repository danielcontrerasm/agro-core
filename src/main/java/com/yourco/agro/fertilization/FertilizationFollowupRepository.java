package com.yourco.agro.fertilization;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

interface FertilizationFollowupRepository extends JpaRepository<FertilizationFollowup, Long> {
  @Query("""
    select new com.yourco.agro.fertilization.FertilizationFollowupRepository$FollowupView(
      f.id, f.analysisId, f.observations, f.reviewedBy, f.reviewedAt)
    from FertilizationFollowup f where f.planId = :planId order by f.id desc
    """)
  List<FollowupView> findPlanFollowups(@Param("planId") long planId);

  // reviewed_at keeps the database default.
  @Modifying(flushAutomatically = true)
  @Query("""
    insert into FertilizationFollowup (planId, analysisId, observations, reviewedBy)
    values (:planId, :analysisId, :observations, :reviewedBy)
    """)
  int insertFollowup(@Param("planId") long planId, @Param("analysisId") Long analysisId,
    @Param("observations") String observations, @Param("reviewedBy") long reviewedBy);

  record FollowupView(Long id, Long analysisId, String observations, Long reviewedBy, Instant reviewedAt) {
  }
}
