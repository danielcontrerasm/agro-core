package com.yourco.agro.planting;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;

import java.time.LocalDate;

public final class ResowingDtos {
  private ResowingDtos() {}

  public enum Status { SCHEDULED, EXECUTED, VERIFIED, CANCELED }

  public record ScheduleRequest(
    @NotNull @Min(1) Long responsibleId,
    @NotNull @Schema(description = "Fecha prevista, igual o posterior al control de mortalidad.") LocalDate scheduledOn,
    @NotNull @Min(1) Long materialLotId,
    @NotNull @Min(1) Integer plannedPlants) {}

  public record ExecutionRequest(
    @NotNull @PastOrPresent LocalDate executedOn,
    @NotNull @Min(1) Integer replantedPlants) {}

  public record VerificationRequest(
    @NotNull @PastOrPresent LocalDate verifiedOn,
    @NotNull @Min(0) @Schema(description = "Plantas que prendieron entre las efectivamente resembradas.") Integer establishedPlants) {}

  public record Resowing(long id, long cycleId, long checkId, long rowId, long materialLotId, long taskId,
                         long responsibleId, LocalDate scheduledOn, int plannedPlants, Status status,
                         LocalDate executedOn, Integer replantedPlants, LocalDate verifiedOn, Integer establishedPlants) {}
}
