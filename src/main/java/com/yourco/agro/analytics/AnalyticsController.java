package com.yourco.agro.analytics;

import com.yourco.agro.analytics.BlockSheetDtos.BlockSheet;
import com.yourco.agro.analytics.FarmReportDtos.FarmReport;
import com.yourco.agro.analytics.InputReportDtos.InventoryReport;
import com.yourco.agro.analytics.InputReportDtos.NutritionReport;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/analytics")
public class AnalyticsController {
  private final AnalyticsService service;
  private final FarmReportService reports;
  private final BlockSheetService blockSheets;
  private final InputReportService inputs;

  public AnalyticsController(AnalyticsService service, FarmReportService reports, BlockSheetService blockSheets,
                             InputReportService inputs) {
    this.service = service;
    this.reports = reports;
    this.blockSheets = blockSheets;
    this.inputs = inputs;
  }

  @GetMapping("/map")
  public Map<String, Object> map(@RequestParam(required = false) Long farmId, @RequestParam(required = false) String layer) { return service.map(farmId, layer); }

  @GetMapping("/dashboard")
  public Map<String, Object> dashboard(@RequestParam Long farmId) { return service.dashboard(farmId); }

  @GetMapping("/water-usage")
  public Map<String, Object> waterUsage(@RequestParam Long farmId, @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate until) {
    return service.waterUsage(farmId, from, until);
  }

  @GetMapping("/farm-report")
  public FarmReport farmReport(@RequestParam Long farmId, @RequestParam(required = false) LocalDate from,
                               @RequestParam(required = false) LocalDate until, @RequestParam(required = false) Long fieldId,
                               @RequestParam(required = false) Long blockId) {
    return reports.report(farmId, from, until, fieldId, blockId);
  }

  @GetMapping("/block-sheet")
  @Operation(summary = "Consultar la ficha de un bloque", description = """
    Requiere pertenecer a la finca. Responde 404 si el bloque es de otra finca. Reúne los datos actuales del bloque:
    área en hectáreas, surcos, plantas estimadas, ciclos, estado sanitario, humedad por sector y último análisis de suelo.
    """)
  public BlockSheet blockSheet(@RequestParam Long farmId, @RequestParam Long blockId) {
    return blockSheets.sheet(farmId, blockId);
  }

  @GetMapping("/nutrition-report")
  @Operation(summary = "Sumar el fertilizante aplicado", description = """
    Suma en kg o L la cantidad vigente de cada aplicación, con sus correcciones, por producto y por bloque. Usa la fecha
    de la aplicación en Colombia. Sin fechas abarca los últimos 30 días y compara con el periodo anterior de igual duración.
    """)
  public NutritionReport nutritionReport(@RequestParam Long farmId,
                                         @RequestParam(required = false) LocalDate from,
                                         @RequestParam(required = false) LocalDate until,
                                         @RequestParam(required = false) Long fieldId, @RequestParam(required = false) Long blockId) {
    return inputs.nutrition(farmId, from, until, fieldId, blockId);
  }

  @GetMapping("/inventory-report")
  @Operation(summary = "Sumar entradas y salidas del inventario", description = """
    Suma los movimientos del periodo por producto, en la unidad del producto, junto a las existencias de hoy. Abarca toda
    la finca. Las salidas por aplicaciones cuentan el día de la aplicación y los demás movimientos, el día del registro.
    Corregir una aplicación crea un movimiento por la diferencia, que también cuenta el día en que se registra.
    """)
  public InventoryReport inventoryReport(@RequestParam Long farmId,
                                         @RequestParam(required = false) LocalDate from,
                                         @RequestParam(required = false) LocalDate until) {
    return inputs.inventory(farmId, from, until);
  }
}
