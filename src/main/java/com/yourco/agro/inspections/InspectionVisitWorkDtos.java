package com.yourco.agro.inspections;

import com.yourco.agro.tasks.TaskDtos.Status;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

public final class InspectionVisitWorkDtos {
  private InspectionVisitWorkDtos() {}

  public enum Action { ASSIGN, RESCHEDULE, REMIND }

  public record RecordEvent(@NotNull UUID requestId, @NotNull @Min(0) Long version, @NotNull Action action,
    @NotNull @Positive Long assigneeId, LocalDate scheduledDate,
    @Schema(description = "Hora local de la finca en horas y minutos.") LocalTime scheduledTime,
    @Size(max = 2000) String reason) {}

  public record Assignee(long id, String name) {}

  public record Event(long id, long version, Action action, long assigneeId, String assigneeName,
    LocalDate scheduledDate, LocalTime scheduledTime, String reason, Instant recordedAt,
    long recordedByUserId, String recordedByName, Instant readAt, boolean active) {}

  public record VisitWork(long inspectionId, long focusId, LocalDate dueDate, LocalDate effectiveDueDate,
    boolean pending, boolean overdue, long version, Long taskId, Long assigneeId, String assigneeName,
    LocalDate scheduledDate, LocalTime scheduledTime, Status taskStatus, Long followupInspectionId, List<Event> events) {}

  public record Reminder(long id, long inspectionId, long focusId, LocalDate dueDate, String problemCode,
    long blockId, String message, Instant recordedAt, long recordedByUserId, String recordedByName,
    Instant readAt, boolean active) {}
}
