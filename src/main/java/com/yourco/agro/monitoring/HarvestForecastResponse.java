package com.yourco.agro.monitoring;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.util.List;

public record HarvestForecastResponse(
  long farmId,
  String crop,
  String yieldUnit,
  @Schema(description = "Último domingo cerrado en Colombia, inclusive")
  LocalDate historyThrough,
  @Schema(description = "Semanas con registros consecutivos hasta historyThrough, máximo 104")
  int consecutiveWeeks,
  int requiredWeeks,
  @Schema(description = "Promedio semanal de las últimas cuatro semanas cerradas en yieldUnit. Nulo si falta historial",
    nullable = true)
  Double recentWeeklyAverage,
  @Schema(description = "Siete semanas desde el lunes actual. Vacío si falta historial consecutivo")
  List<Week> weeks
) {
  public enum Method { MOVING_AVERAGE, LAST_WEEK, SEASONAL_AVERAGE, KNN }

  public record Week(
    LocalDate weekStart,
    LocalDate weekEnd,
    @Schema(description = "Cantidad cosechada prevista para toda la semana en yieldUnit, excluye rechazo")
    double quantity,
    Method method,
    @Schema(description = "Error absoluto medio retrospectivo de selección en yieldUnit. Nulo sin validación",
      nullable = true)
    Double mae,
    int validationWeeks
  ) {}
}
