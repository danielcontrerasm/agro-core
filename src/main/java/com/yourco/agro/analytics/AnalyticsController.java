package com.yourco.agro.analytics;

import com.yourco.agro.analytics.FarmReportDtos.FarmReport;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/analytics")
public class AnalyticsController {
  private final AnalyticsService service;
  private final FarmReportService reports;

  public AnalyticsController(AnalyticsService service, FarmReportService reports) {
    this.service = service;
    this.reports = reports;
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
}
