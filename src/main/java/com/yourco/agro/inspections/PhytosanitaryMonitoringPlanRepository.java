package com.yourco.agro.inspections;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface PhytosanitaryMonitoringPlanRepository extends JpaRepository<PhytosanitaryMonitoringPlan, Long> {
  String PLAN_VIEW = """
    select new com.yourco.agro.inspections.PhytosanitaryMonitoringPlanRepository$PlanView(
      p.id, f.farm.id, p.blockId, p.problemCode, p.startDate, p.intervalDays, p.incidenceThresholdPercent,
      p.active, p.version, problem.active, i.id, i.inspectedAt)
    from PhytosanitaryMonitoringPlan p
    join PhytosanitaryProblem problem on problem.code = p.problemCode
    join Block b on b.id = p.blockId
    join Field f on f.id = b.field.id
    left join PhytosanitaryInspection i on i.id = (
      select visit.id from PhytosanitaryInspection visit
      where visit.blockId = p.blockId and visit.problemCode = p.problemCode and visit.canceledAt is null
      order by visit.inspectedAt desc, visit.id desc limit 1
    )
    """;

  @Query(PLAN_VIEW + " where f.farm.id = :farmId order by p.blockId, p.problemCode")
  List<PlanView> findFarmViews(@Param("farmId") Long farmId);

  @Query(PLAN_VIEW + " where p.id = :planId")
  Optional<PlanView> findView(@Param("planId") Long planId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update PhytosanitaryMonitoringPlan p
    set p.startDate = :startDate, p.intervalDays = :intervalDays,
      p.incidenceThresholdPercent = :threshold, p.version = p.version + 1
    where p.id = :planId and p.version = :version
    """)
  int updateSchedule(@Param("planId") Long planId, @Param("version") Long version,
                     @Param("startDate") LocalDate startDate, @Param("intervalDays") Integer intervalDays,
                     @Param("threshold") Double threshold);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update PhytosanitaryMonitoringPlan p set p.active = :active, p.version = p.version + 1
    where p.id = :planId and p.version = :version
    """)
  int updateActive(@Param("planId") Long planId, @Param("version") Long version, @Param("active") Boolean active);

  record PlanView(Long id, Long farmId, Long blockId, String problemCode, LocalDate startDate, Integer intervalDays,
                  Double incidenceThresholdPercent, Boolean active, Long version, Boolean problemActive,
                  Long lastInspectionId, Instant lastInspectedAt) {
  }
}
