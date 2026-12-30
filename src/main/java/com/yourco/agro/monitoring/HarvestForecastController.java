package com.yourco.agro.monitoring;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HarvestForecastController {
  private final HarvestForecastService service;

  public HarvestForecastController(HarvestForecastService service) {
    this.service = service;
  }

  @GetMapping("/api/v1/analytics/harvest-forecasts")
  @Operation(summary = "Proyectar la cosecha semanal de una finca", description = """
    Requiere pertenecer a la finca. Usa la cantidad cosechada, sin sumar el rechazo, de las últimas
    104 semanas cerradas en Colombia (lunes a domingo). Las fechas se expresan como AAAA-MM-DD.
    Proyecta siete semanas desde el lunes de la semana en curso. Una semana sin registros interrumpe
    el historial consecutivo. Con menos de cuatro semanas consecutivas, weeks queda vacío.
    Las cantidades y el error absoluto medio (mae) se expresan en la unidad solicitada.
    Si no hay suficientes observaciones para comparar métodos, mae es nulo y validationWeeks es cero.
    """)
  public HarvestForecastResponse forecast(
    @RequestParam @Positive long farmId,
    @Parameter(description = "Banano (banana) o Plátano (platano, plantain)", example = "Banano")
    @RequestParam @NotBlank String crop,
    @Parameter(description = "Unidad registrada, sin conversiones. Admite g, kg, t, lb, cajas, racimos y unidades.",
      example = "kg")
    @RequestParam @NotBlank String yieldUnit) {
    return service.forecast(farmId, crop, yieldUnit);
  }
}
