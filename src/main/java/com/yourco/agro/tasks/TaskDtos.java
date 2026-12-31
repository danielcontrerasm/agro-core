package com.yourco.agro.tasks;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.time.LocalTime;

public class TaskDtos {
  public enum Activity { fertilization, irrigation, scouting, planting, harvest }
  public enum Priority { Alta, Media, Baja }
  public enum Status { pending, progress, review, completed, blocked }

  public record CreateRequest(
    @NotNull Long farmId, Long fieldId, Long blockId, @NotNull Long assigneeId,
    @NotBlank @Size(max = 150) String title, @NotNull Activity activity,
    @NotNull LocalDate date, @NotNull LocalTime time, @NotNull Priority priority,
    @NotBlank @Size(max = 4000) String instructions) {}

  public record UpdateRequest(@NotNull Status status, @Size(max = 4000) String notes,
    @NotNull @Min(0) Long version) {}

  public record Assignee(long userId, String name) {}

  public record Task(String id, Long farmId, Long fieldId, Long blockId, Long assigneeId,
    String assignee, String title, Activity activity, LocalDate date, LocalTime time,
    Priority priority, Status status, String instructions, String notes, long version,
    Long resowingCycleId, Long resowingCheckId, String resowingStatus,
    Long inspectionId, Long followupInspectionId, Boolean inspectionWorkActive,
    @JsonInclude(JsonInclude.Include.NON_NULL) Boolean fertilizationCanceled,
    @Schema(description = "Solo para tareas de plan de siembra y de preparación. El ciclo está cerrado o cancelado.")
    @JsonInclude(JsonInclude.Include.NON_NULL) Boolean plantingClosed,
    @Schema(description = "Solo para tareas de plan de siembra. Existe al menos una jornada registrada.")
    @JsonInclude(JsonInclude.Include.NON_NULL) Boolean plantingHasExecution) {}
}
