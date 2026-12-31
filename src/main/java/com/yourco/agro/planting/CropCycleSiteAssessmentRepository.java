package com.yourco.agro.planting;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

interface CropCycleSiteAssessmentRepository
  extends JpaRepository<CropCycleSiteAssessment, Long>, PlantingRecordReload<CropCycleSiteAssessment> {
  Optional<CropCycleSiteAssessment> findByCycleId(Long cycleId);

  List<CropCycleSiteAssessment> findByCycleIdIn(Collection<Long> cycleIds);

  boolean existsByCycleId(Long cycleId);

  @Query("select a.status from CropCycleSiteAssessment a where a.cycleId = :cycleId")
  Optional<String> findStatus(@Param("cycleId") Long cycleId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select a from CropCycleSiteAssessment a where a.cycleId = :cycleId")
  Optional<CropCycleSiteAssessment> lockByCycleId(@Param("cycleId") Long cycleId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update CropCycleSiteAssessment a set a.status = :status, a.version = a.version + 1, a.approvedBy = :userId,
      a.approvedAt = instant, a.decisionReason = :reason
    where a.id = :assessmentId
    """)
  int decide(@Param("assessmentId") Long assessmentId, @Param("status") String status,
             @Param("userId") Long userId, @Param("reason") String reason);
}
