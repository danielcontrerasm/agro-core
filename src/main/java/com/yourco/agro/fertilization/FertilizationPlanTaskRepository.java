package com.yourco.agro.fertilization;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

interface FertilizationPlanTaskRepository extends JpaRepository<FertilizationPlanTask, Long> {
  @Query("select o.taskId from FertilizationPlanTask o where o.planId = :planId and o.occurrenceOn = :occurrenceOn")
  List<Long> findTaskIds(@Param("planId") long planId, @Param("occurrenceOn") LocalDate occurrenceOn);

  boolean existsByPlanIdAndTaskId(Long planId, Long taskId);

  @Modifying(flushAutomatically = true)
  @Query("""
    insert into FertilizationPlanTask (planId, taskId, occurrenceOn) values (:planId, :taskId, :occurrenceOn)
    """)
  int linkTask(@Param("planId") long planId, @Param("taskId") long taskId,
    @Param("occurrenceOn") LocalDate occurrenceOn);
}
