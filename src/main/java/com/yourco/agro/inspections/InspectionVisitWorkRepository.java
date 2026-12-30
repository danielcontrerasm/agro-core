package com.yourco.agro.inspections;

import com.yourco.agro.tasks.TaskDtos.Status;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import static com.yourco.agro.inspections.InspectionVisitWorkDtos.*;

interface InspectionVisitWorkRepository extends Repository<InspectionVisitWorkEvent, Long> {
  record VisitState(boolean sourceActive, Long followupId) {
    boolean isPending() {
      return sourceActive && followupId == null;
    }
  }

  record Task(long id, long assigneeId, String assigneeName, LocalDate date, LocalTime time, Status status) {}

  String ACTIVE_REMINDER = """
    case when e.action = 'REMIND' and e.readAt is null and e.archivedAt is null then true else false end
    """;
  String INBOX = """
    select new com.yourco.agro.inspections.InspectionVisitWorkRepository$ReminderView(e.id, e.inspectionId,
      e.focusId, e.dueDate, i.problemCode, i.blockId, e.reason, e.recordedAt, e.recordedByUserId, u.name, e.readAt,
    """ + ACTIVE_REMINDER + """
    )
    from InspectionVisitWorkEvent e join PhytosanitaryInspection i on i.id = e.inspectionId
    join AppUser u on u.id = e.recordedByUserId
    where e.farmId = :farmId and e.assigneeId = :userId and e.action = 'REMIND'
    """;

  @Lock(LockModeType.PESSIMISTIC_READ)
  @Query("select p.code from PhytosanitaryProblem p where p.code = :problemCode")
  Optional<String> lockProblem(@Param("problemCode") String problemCode);

  @Query("""
    with descendants as (
      select child.id as id, child.canceledAt as canceledAt, child.inspectedAt as inspectedAt
      from PhytosanitaryInspection child where child.parentInspectionId = :inspectionId
      union all
      select i.id as id, i.canceledAt as canceledAt, i.inspectedAt as inspectedAt from PhytosanitaryInspection i
      join descendants d on i.parentInspectionId = d.id
    )
    select new com.yourco.agro.inspections.InspectionVisitWorkRepository$VisitStateView(
      case when p.active = true and i.resolved = false and i.assessmentStatus <> 'DISCARDED' and i.canceledAt is null
        then true else false end,
      (select d.id from descendants d where d.canceledAt is null order by d.inspectedAt, d.id limit 1))
    from PhytosanitaryInspection i join PhytosanitaryProblem p on p.code = i.problemCode where i.id = :inspectionId
    """)
  Optional<VisitStateView> findVisitStateRow(@Param("inspectionId") Long inspectionId);

  @Query("""
    with ancestry as (
      select i.id as id, i.parentInspectionId as parentId from PhytosanitaryInspection i where i.id = :inspectionId
      union all
      select parent.id as id, parent.parentInspectionId as parentId from PhytosanitaryInspection parent
      join ancestry a on parent.id = a.parentId
    )
    select a.id from ancestry a
    """)
  List<Long> findAncestry(@Param("inspectionId") Long inspectionId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("""
    select i.id from PhytosanitaryInspection i
    where i.id in :inspectionIds and exists (select 1 from InspectionVisitWorkEvent e where e.inspectionId = i.id)
    order by i.id desc
    """)
  List<Long> lockTracked(@Param("inspectionIds") List<Long> inspectionIds);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("""
    select i.id from PhytosanitaryInspection i
    where i.problemCode = :problemCode and exists (select 1 from InspectionVisitWorkEvent e where e.inspectionId = i.id)
    order by i.id desc
    """)
  List<Long> findTrackedForProblem(@Param("problemCode") String problemCode);

  @Query("""
    select new com.yourco.agro.inspections.InspectionVisitWorkRepository$TaskView(t.id, t.assigneeId, u.name,
      t.scheduledDate, t.scheduledTime, t.status)
    from FarmTask t join AppUser u on u.id = t.assigneeId where t.inspectionId = :inspectionId
    """)
  List<TaskView> findTaskViews(@Param("inspectionId") Long inspectionId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("update FarmTask t set t.inspectionId = :inspectionId, t.inspectionWorkActive = true where t.id = :taskId")
  int linkTask(@Param("taskId") Long taskId, @Param("inspectionId") Long inspectionId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("update PhytosanitaryInspection i set i.scheduledVisitDate = :date where i.id = :inspectionId")
  int setEffectiveDate(@Param("inspectionId") Long inspectionId, @Param("date") LocalDate date);

  // Task and reminder timestamps use clock_timestamp(), the database wall clock of the original statements.
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update FarmTask t set t.assigneeId = :assigneeId, t.scheduledDate = :scheduledDate,
      t.scheduledTime = :scheduledTime, t.updatedAt = cast(clock_timestamp() as Instant), t.version = t.version + 1
    where t.id = :taskId and t.status in ('pending', 'progress', 'blocked') and t.inspectionWorkActive = true
    """)
  int rescheduleTask(@Param("taskId") Long taskId, @Param("assigneeId") Long assigneeId,
                     @Param("scheduledDate") LocalDate scheduledDate, @Param("scheduledTime") LocalTime scheduledTime);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update FarmTask t set t.followupInspectionId = :followupId, t.inspectionWorkActive = :active,
      t.status = case when :active = false then (case when t.status = 'completed' then 'completed' else 'blocked' end)
        when :followupId is not null then 'review' else 'pending' end,
      t.version = t.version + 1, t.updatedAt = cast(clock_timestamp() as Instant)
    where t.inspectionId = :inspectionId
      and (t.followupInspectionId is distinct from :followupId or t.inspectionWorkActive <> :active)
    """)
  int syncTask(@Param("inspectionId") Long inspectionId, @Param("followupId") Long followupId,
               @Param("active") Boolean active);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update InspectionVisitWorkEvent e set e.archivedAt = cast(clock_timestamp() as Instant)
    where e.inspectionId = :inspectionId and e.action = 'REMIND' and e.readAt is null and e.archivedAt is null
    """)
  int archiveReminders(@Param("inspectionId") Long inspectionId);

  @Query("select e.version from InspectionVisitWorkEvent e where e.inspectionId = :inspectionId and e.requestId = :requestId")
  Optional<Long> findRequestVersion(@Param("inspectionId") Long inspectionId, @Param("requestId") UUID requestId);

  // Inserted without recorded_at so the column default keeps the database clock.
  @Modifying(flushAutomatically = true)
  @Query("""
    insert into InspectionVisitWorkEvent (inspectionId, focusId, farmId, dueDate, requestId, version, action,
      assigneeId, scheduledDate, scheduledTime, reason, recordedByUserId)
    values (:inspectionId, :focusId, :farmId, :dueDate, :requestId, :version, :action, :assigneeId, :scheduledDate,
      :scheduledTime, :reason, :actorId)
    """)
  int insertEvent(@Param("inspectionId") Long inspectionId, @Param("focusId") Long focusId,
                  @Param("farmId") Long farmId, @Param("dueDate") LocalDate dueDate,
                  @Param("requestId") UUID requestId, @Param("version") Long version, @Param("action") String action,
                  @Param("assigneeId") Long assigneeId, @Param("scheduledDate") LocalDate scheduledDate,
                  @Param("scheduledTime") LocalTime scheduledTime, @Param("reason") String reason,
                  @Param("actorId") Long actorId);

  @Query("""
    select new com.yourco.agro.inspections.InspectionVisitWorkRepository$EventView(e.id, e.version, e.action,
      e.assigneeId, a.name, e.scheduledDate, e.scheduledTime, e.reason, e.recordedAt, e.recordedByUserId, u.name,
      e.readAt,
    """ + ACTIVE_REMINDER + """
    )
    from InspectionVisitWorkEvent e join AppUser a on a.id = e.assigneeId
    join AppUser u on u.id = e.recordedByUserId where e.inspectionId = :inspectionId order by e.version
    """)
  List<EventView> findEventViews(@Param("inspectionId") Long inspectionId);

  @Query(INBOX + " order by e.recordedAt desc, e.id desc")
  List<ReminderView> findInboxViews(@Param("farmId") Long farmId, @Param("userId") Long userId);

  @Query(INBOX + " and e.id = :reminderId")
  List<ReminderView> findInboxReminder(@Param("farmId") Long farmId, @Param("userId") Long userId,
                                       @Param("reminderId") Long reminderId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update InspectionVisitWorkEvent e set e.readAt = cast(clock_timestamp() as Instant)
    where e.farmId = :farmId and e.assigneeId = :userId and e.action = 'REMIND' and e.id = :reminderId
      and e.readAt is null
    """)
  int markReminderRead(@Param("farmId") Long farmId, @Param("userId") Long userId,
                       @Param("reminderId") Long reminderId);

  default VisitState findVisitState(long inspectionId) {
    return findVisitStateRow(inspectionId).map(VisitStateView::toVisitState).orElseThrow();
  }

  default List<Long> findTrackedAncestors(long inspectionId) {
    return lockTracked(findAncestry(inspectionId));
  }

  default Optional<Task> findTask(long inspectionId) {
    return findTaskViews(inspectionId).stream().findFirst().map(TaskView::toTask);
  }

  default boolean rescheduleTask(long taskId, RecordEvent request) {
    return rescheduleTask(taskId, request.assigneeId(), request.scheduledDate(), request.scheduledTime()) == 1;
  }

  default void syncTask(long inspectionId, VisitState state) {
    syncTask(inspectionId, state.followupId(), state.sourceActive());
  }

  default void appendEvent(long inspectionId, long focusId, long farmId, LocalDate dueDate, RecordEvent request,
                           long actorId) {
    insertEvent(inspectionId, focusId, farmId, dueDate, request.requestId(), request.version() + 1,
      request.action().name(), request.assigneeId(), request.scheduledDate(), request.scheduledTime(),
      request.reason(), actorId);
  }

  default List<Event> findHistory(long inspectionId) {
    return findEventViews(inspectionId).stream().map(EventView::toEvent).toList();
  }

  default List<Reminder> findInbox(long farmId, long userId) {
    return findInboxViews(farmId, userId).stream().map(ReminderView::toReminder).toList();
  }

  default Optional<Reminder> markRead(long farmId, long userId, long reminderId) {
    markReminderRead(farmId, userId, reminderId);
    return findInboxReminder(farmId, userId, reminderId).stream().findFirst().map(ReminderView::toReminder);
  }

  record VisitStateView(Boolean sourceActive, Long followupId) {
    VisitState toVisitState() {
      return new VisitState(Boolean.TRUE.equals(sourceActive), followupId);
    }
  }

  record TaskView(Long id, Long assigneeId, String assigneeName, LocalDate date, LocalTime time, String status) {
    Task toTask() {
      return new Task(id, assigneeId, assigneeName, date, time, Status.valueOf(status));
    }
  }

  record EventView(Long id, Long version, String action, Long assigneeId, String assigneeName,
                   LocalDate scheduledDate, LocalTime scheduledTime, String reason, Instant recordedAt,
                   Long recordedByUserId, String recordedByName, Instant readAt, Boolean active) {
    Event toEvent() {
      return new Event(id, version, Action.valueOf(action), assigneeId, assigneeName, scheduledDate, scheduledTime,
        reason, recordedAt, recordedByUserId, recordedByName, readAt, Boolean.TRUE.equals(active));
    }
  }

  record ReminderView(Long id, Long inspectionId, Long focusId, LocalDate dueDate, String problemCode, Long blockId,
                      String message, Instant recordedAt, Long recordedByUserId, String recordedByName,
                      Instant readAt, Boolean active) {
    Reminder toReminder() {
      return new Reminder(id, inspectionId, focusId, dueDate, problemCode, blockId, message, recordedAt,
        recordedByUserId, recordedByName, readAt, Boolean.TRUE.equals(active));
    }
  }
}
