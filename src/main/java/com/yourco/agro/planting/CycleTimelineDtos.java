package com.yourco.agro.planting;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.time.LocalDate;

public final class CycleTimelineDtos {
  private CycleTimelineDtos() {}

  public enum EntryType {
    CYCLE_CREATED, SITE_ASSESSED, SITE_APPROVED, SITE_REJECTED, MATERIAL_RECEIVED, MATERIAL_ACCEPTED, MATERIAL_REJECTED,
    PLAN_CREATED, PLAN_APPROVED, PLAN_CANCELED, TASK_CREATED, PLANTING_EXECUTED, ESTABLISHMENT_CHECKED, STAGE_OBSERVED,
    RESOWING_SCHEDULED, RESOWING_EXECUTED, RESOWING_VERIFIED, RESOWING_CANCELED
  }

  public record TimelineEntry(
    EntryType type,
    @Schema(description = "Identificador del registro de origen: ciclo, evaluación, lote, plan, tarea, jornada, control, etapa o resiembra.")
    long recordId,
    @Schema(description = "Fecha de campo indicada por el usuario. Es null cuando el hecho no la tiene.") LocalDate occurredOn,
    @Schema(description = "Instante en que se guardó. Es null cuando el registro de origen no lo conserva.") Instant recordedAt,
    Long actorId, String actorName,
    @Schema(description = "Etapa registrada. Solo en STAGE_OBSERVED.") PlantingDtos.Stage stage,
    @Schema(description = "Cantidades y referencias del registro.") String detail,
    @Schema(description = "Notas o motivo de la decisión.") String notes) {}
}
