package com.yourco.agro.inspections;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;

public final class InspectionMeasurementDtos {
  private InspectionMeasurementDtos() {}

  public enum ObservationUnit { LEAVES, TRAPS, AREA }
  public enum ValueUnit { PERCENT, CAPTURES_PER_TRAP }

  public record RecordMeasurement(
    @NotNull ObservationUnit unit,
    @Schema(description = "Hojas afectadas, capturas en las trampas revisadas o hectáreas afectadas. "
      + "En trampas se omite cuando ninguna se revisó.")
    @PositiveOrZero @Digits(integer = 10, fraction = 6) BigDecimal observedAmount,
    @Schema(description = "Hojas evaluadas, trampas revisadas o hectáreas evaluadas. Sin este dato la medición queda sin evaluación.")
    @Positive @Digits(integer = 10, fraction = 6) BigDecimal evaluatedAmount,
    @Schema(description = "Trampas instaladas que quedaron sin revisión. Solo se admite con la unidad TRAPS.")
    @PositiveOrZero Integer pendingTraps,
    @NotBlank @Size(max = 250) String method) {}

  public record Measurement(long id, long inspectionId, ObservationUnit unit, BigDecimal observedAmount,
    BigDecimal evaluatedAmount, Integer pendingTraps,
    @Schema(description = "Porcentaje o capturas por trampa revisada. Null indica que la medición está sin evaluación.")
    Double value, ValueUnit valueUnit, String method, Instant measuredAt, long createdByUserId, String authorName) {}
}
