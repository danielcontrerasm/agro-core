package com.yourco.agro.tasks;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

interface FarmTaskRepository extends JpaRepository<FarmTask, Long> {
  String TASK_VIEW = """
    select new com.yourco.agro.tasks.FarmTaskRepository$TaskView(
      t.id, t.farmId, t.fieldId, t.blockId, t.assigneeId, u.name, t.title, t.activity,
      t.scheduledDate, t.scheduledTime, t.priority, t.status, t.instructions, t.notes, t.version,
      mortality.cycleId, r.checkId, r.status, t.inspectionId, t.followupInspectionId,
      t.inspectionWorkActive, t.fertilizationCanceled, t.canceled,
      case when c.id is not null then (case when c.status in ('CLOSED', 'CANCELED') then true else false end) end,
      case when p.id is not null then (
        case when exists (select 1 from PlantingExecution e where e.planId = p.id) then true else false end
      ) end)
    from FarmTask t
    join AppUser u on u.id = t.assigneeId
    left join PlantingResowing r on r.taskId = t.id
    left join PlantingEstablishmentCheck mortality on mortality.id = r.checkId
    left join PlantingPlan p on p.taskId = t.id
    left join PlantingPreparationTask preparation on preparation.taskId = t.id
    left join CropCycle c on c.id = coalesce(p.cycleId, preparation.cycleId)
    """;
  // An OR here made PostgreSQL underestimate manager results and probe each planting table per task.
  String VISIBLE = """
    join FarmMembership m on m.farmId = t.farmId and m.userId = :userId and m.status = 'ACTIVE'
    where case when m.role in ('ADMIN', 'SUPERVISOR', 'AGRONOMIST') then 1
               when t.assigneeId = m.userId then 1 else 0 end = 1
    """;
  String ORDER = " order by t.scheduledDate, t.scheduledTime, t.id";

  @Query("""
    select new com.yourco.agro.tasks.TaskDtos$Assignee(u.id, u.name)
    from FarmMembership m join AppUser u on u.id = m.userId
    where m.farmId = :farmId and m.status = 'ACTIVE' order by u.name, u.id
    """)
  List<TaskDtos.Assignee> findAssignees(@Param("farmId") Long farmId);

  @Query(TASK_VIEW + VISIBLE + ORDER)
  List<TaskView> findVisibleTasks(@Param("userId") Long userId);

  @Query(TASK_VIEW + VISIBLE + " and t.farmId = :farmId" + ORDER)
  List<TaskView> findVisibleFarmTasks(@Param("userId") Long userId, @Param("farmId") Long farmId);

  @Query(TASK_VIEW + " where t.id = :taskId")
  Optional<TaskView> findTaskView(@Param("taskId") Long taskId);

  @Query("select u.name from AppUser u where u.id = :userId")
  String findAssigneeName(@Param("userId") Long userId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update FarmTask t set t.status = :status, t.notes = :notes, t.version = t.version + 1, t.updatedAt = instant
    where t.id = :taskId and t.version = :version
    """)
  int updateStatus(@Param("taskId") Long taskId, @Param("version") Long version,
                   @Param("status") String status, @Param("notes") String notes);

  // These workflows keep their own date, assignee and location, so the task alone must not drift from them.
  @Query("""
    select count(t) > 0 from FarmTask t where t.id = :taskId and (t.inspectionId is not null
      or exists (select 1 from PlantingPlan p where p.taskId = t.id)
      or exists (select 1 from PlantingPreparationTask q where q.taskId = t.id)
      or exists (select 1 from PlantingResowing r where r.taskId = t.id)
      or exists (select 1 from FertilizationPlan f where f.taskId = t.id)
      or exists (select 1 from FertilizationPlanTask o where o.taskId = t.id)
      or exists (select 1 from IrrigationPlan i where i.taskId = t.id)
      or exists (select 1 from IrrigationMaintenance m where m.taskId = t.id))
    """)
  boolean belongsToPlan(@Param("taskId") Long taskId);

  @Query("select f.name from Field f where f.id = :fieldId")
  String findFieldLabel(@Param("fieldId") Long fieldId);

  @Query("select concat(f.name, ' · ', b.code) from Block b join b.field f where b.id = :blockId")
  String findBlockLabel(@Param("blockId") Long blockId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update FarmTask t set t.scheduledDate = :date, t.scheduledTime = :time, t.assigneeId = :assigneeId,
      t.fieldId = :fieldId, t.blockId = :blockId, t.version = t.version + 1, t.updatedAt = instant
    where t.id = :taskId and t.version = :version
    """)
  int replan(@Param("taskId") Long taskId, @Param("version") Long version, @Param("date") LocalDate date,
             @Param("time") LocalTime time, @Param("assigneeId") Long assigneeId,
             @Param("fieldId") Long fieldId, @Param("blockId") Long blockId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update FarmTask t set t.canceled = true, t.status = 'blocked', t.version = t.version + 1, t.updatedAt = instant
    where t.id = :taskId and t.version = :version
    """)
  int cancel(@Param("taskId") Long taskId, @Param("version") Long version);

  static TaskDtos.Task toCreatedTask(FarmTask task, String assignee) {
    // At this point the originating workflow has not yet linked the new task.
    return new TaskView(task.getId(), task.getFarmId(), task.getFieldId(), task.getBlockId(), task.getAssigneeId(),
      assignee, task.getTitle(), task.getActivity(), task.getScheduledDate(), task.getScheduledTime(),
      task.getPriority(), task.getStatus(), task.getInstructions(), task.getNotes(), task.getVersion(),
      null, null, null, null, null, null, null, null, null, null).toTask();
  }

  record TaskView(Long id, Long farmId, Long fieldId, Long blockId, Long assigneeId, String assignee,
                  String title, String activity, LocalDate scheduledDate, LocalTime scheduledTime,
                  String priority, String status, String instructions, String notes, Long version,
                  Long resowingCycleId, Long resowingCheckId, String resowingStatus,
                  Long inspectionId, Long followupInspectionId, Boolean inspectionWorkActive,
                  Boolean fertilizationCanceled, Boolean canceled, Boolean plantingClosed, Boolean plantingHasExecution) {
    TaskDtos.Task toTask() {
      return new TaskDtos.Task(String.valueOf(id), farmId, fieldId, blockId, assigneeId, assignee, title,
        TaskDtos.Activity.valueOf(activity), scheduledDate, scheduledTime, TaskDtos.Priority.valueOf(priority),
        TaskDtos.Status.valueOf(status), instructions, notes, version, resowingCycleId, resowingCheckId,
        resowingStatus, inspectionId, followupInspectionId, inspectionWorkActive,
        Boolean.TRUE.equals(fertilizationCanceled) ? Boolean.TRUE : null,
        Boolean.TRUE.equals(canceled) ? Boolean.TRUE : null, plantingClosed, plantingHasExecution);
    }
  }
}
