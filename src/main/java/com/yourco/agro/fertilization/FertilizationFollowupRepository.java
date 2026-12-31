package com.yourco.agro.fertilization;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

interface FertilizationFollowupRepository extends JpaRepository<FertilizationFollowup, Long> {
  @Query("""
    select new com.yourco.agro.fertilization.FertilizationFollowupRepository$PlanFollowup(
      f.planId, f.id, f.analysisId, f.observations, f.reviewedBy, f.reviewedAt)
    from FertilizationFollowup f where f.planId in :planIds order by f.id desc
    """)
  List<PlanFollowup> findPlanFollowups(@Param("planIds") Collection<Long> planIds);

  // reviewed_at keeps the database default.
  @Modifying(flushAutomatically = true)
  @Query("""
    insert into FertilizationFollowup (planId, analysisId, observations, reviewedBy)
    values (:planId, :analysisId, :observations, :reviewedBy)
    """)
  int insertFollowup(@Param("planId") long planId, @Param("analysisId") Long analysisId,
    @Param("observations") String observations, @Param("reviewedBy") long reviewedBy);

  record PlanFollowup(Long planId, Long id, Long analysisId, String observations, Long reviewedBy, Instant reviewedAt) {
    FollowupView view() {
      return new FollowupView(id, analysisId, observations, reviewedBy, reviewedAt);
    }
  }

  record FollowupView(Long id, Long analysisId, String observations, Long reviewedBy, Instant reviewedAt) {
  }
}
