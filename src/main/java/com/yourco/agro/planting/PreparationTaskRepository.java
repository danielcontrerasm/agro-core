package com.yourco.agro.planting;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

import static com.yourco.agro.planting.PreparationDtos.*;

interface PreparationTaskRepository extends JpaRepository<PlantingPreparationTask, Long> {
  @Query("""
    select new com.yourco.agro.planting.PreparationDtos$PreparationTask(
      p.taskId, p.calendarId, p.seasonName, p.preparationLeadDays, t.scheduledDate, t.assigneeId, u.name, t.status)
    from PlantingPreparationTask p join FarmTask t on t.id = p.taskId join AppUser u on u.id = t.assigneeId
    where p.cycleId = :cycleId
    """)
  Optional<PreparationTask> findCycleTask(@Param("cycleId") Long cycleId);

  @Query("select p.taskId from PlantingPreparationTask p where p.cycleId = :cycleId")
  Optional<Long> findTaskId(@Param("cycleId") Long cycleId);
}
