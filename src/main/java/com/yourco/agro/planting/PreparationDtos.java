package com.yourco.agro.planting;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;
import java.util.List;

public final class PreparationDtos {
  private PreparationDtos() {}

  public record PreparationRequest(
    @NotNull @Min(1) @Schema(description = "Regla del calendario regional que fija la fecha.") Long calendarId,
    @NotNull @Min(1) Long responsibleId) {}

  public record PreparationOption(long calendarId, String seasonName, int preparationLeadDays,
    @Schema(description = "Inicio previsto de la siembra menos los días de preparación de la regla.") LocalDate scheduledOn) {}

  public record PreparationTask(
    long taskId, @Schema(description = "Es null si la regla de origen se eliminó.") Long calendarId,
    String seasonName, int preparationLeadDays, LocalDate scheduledOn, long responsibleId, String responsibleName,
    String status) {}

  public record Preparation(
    @Schema(description = "Tarea generada. Es null mientras no exista.") PreparationTask task,
    @Schema(description = "Reglas activas con días de preparación que aplican a la ventana del ciclo.")
    List<PreparationOption> options) {}
}
