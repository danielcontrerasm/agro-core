package com.yourco.agro.analytics;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class FarmReportDtos {
  private FarmReportDtos() {}

  /** Percentages and yields are null when their denominator has no records. */
  public record FarmReport(long farmId, LocalDate from, LocalDate until, LocalDate previousFrom, LocalDate previousUntil,
                           Activity activity, Activity previousActivity, Water water, Production production,
                           Health health, List<Month> months) {}

  /** Structured records plus the field events of the same activity. */
  public record Activity(long harvests, long irrigations, long fertilizerApplications, long inspections) {}

  public record Water(BigDecimal appliedVolumeM3, BigDecimal previousAppliedVolumeM3) {}

  public record Production(List<UnitProduction> units, List<BlockProduction> blocks, List<QualityProduction> quality) {}

  /** Weights are converted to kg. Other units are kept apart. */
  public record UnitProduction(String unit, ProductionTotals current, ProductionTotals previous) {}

  public record ProductionTotals(long records, double harvested, double estimated, double rejected,
                                 Double achievementPercent, Double rejectedPercent, Double yieldPerHa) {}

  /** The block is null for harvests recorded for a whole field. */
  public record BlockProduction(Long blockId, String blockCode, String fieldName, Double areaHa, String unit,
                                ProductionTotals totals) {}

  public record QualityProduction(String grade, String unit, long records, double harvested) {}

  public record Health(HealthTotals current, HealthTotals previous, List<ProblemHealth> problems,
                       List<BlockHealth> blocks, List<OverdueVisit> overdueVisits) {}

  /** Discarded findings are counted apart and do not take part in the other values. */
  public record HealthTotals(long inspections, long discarded, long inspectedPlants, long affectedPlants,
                             Double incidencePercent, Double averageSeverityPercent) {}

  public record ProblemHealth(String problemCode, String problemName, HealthTotals totals) {}

  public record BlockHealth(long blockId, String blockCode, String fieldName, HealthTotals totals) {}

  /** Pending on the day of the query, whatever the period. */
  public record OverdueVisit(long inspectionId, long blockId, String blockCode, String problemName, LocalDate dueDate,
                             long daysOverdue) {}

  /** A calendar month of the six that end with the period. */
  public record Month(String month, long records, List<MonthProduction> production) {}

  public record MonthProduction(String unit, double harvested) {}
}
