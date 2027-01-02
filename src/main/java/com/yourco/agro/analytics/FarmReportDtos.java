package com.yourco.agro.analytics;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class FarmReportDtos {
  private FarmReportDtos() {}

  /** Percentages and yields are null when their denominator has no records. */
  public record FarmReport(long farmId, LocalDate from, LocalDate until, LocalDate previousFrom, LocalDate previousUntil,
                           Activity activity, Activity previousActivity, Water water, Production production,
                           Health health, List<Month> months, Work tasks, Work prevention) {}

  /** Structured records plus the field events of the same activity. */
  public record Activity(long harvests, long irrigations, long fertilizerApplications, long inspections) {}

  public record Water(BigDecimal appliedVolumeM3, BigDecimal previousAppliedVolumeM3) {}

  public record Production(List<UnitProduction> units, List<BlockProduction> blocks, List<QualityProduction> quality) {}

  /** Weights are converted to kg. Other units are kept apart. */
  public record UnitProduction(String unit, ProductionTotals current, ProductionTotals previous) {}

  public record ProductionTotals(long records, double harvested, double estimated, double rejected,
                                 Double achievementPercent, Double rejectedPercent, Double yieldPerHa) {}

  /** Places harvested in the period or in the previous one. The block is null for harvests recorded for a whole field. */
  public record BlockProduction(Long blockId, String blockCode, String fieldName, Double areaHa, String unit,
                                ProductionTotals totals, ProductionTotals previous) {}

  public record QualityProduction(String grade, String unit, long records, double harvested) {}

  public record Health(HealthTotals current, HealthTotals previous, List<ProblemHealth> problems,
                       List<BlockHealth> blocks, List<OverdueVisit> overdueVisits) {}

  /** Discarded findings are counted apart and do not take part in the other values. */
  public record HealthTotals(long inspections, long discarded, long confirmed, long inspectedPlants, long affectedPlants,
                             Double incidencePercent, Double averageSeverityPercent) {}

  /** Problems inspected in the period, in the previous one or in the months of the trend. */
  public record ProblemHealth(String problemCode, String problemName, String category, HealthTotals totals,
                              HealthTotals previous, List<MonthIncidence> months) {}

  public record BlockHealth(long blockId, String blockCode, String fieldName, HealthTotals totals, HealthTotals previous,
                            List<MonthIncidence> months) {}

  /** The percentage is null in a month without inspected plants. */
  public record MonthIncidence(String month, long inspectedPlants, long affectedPlants, Double incidencePercent) {}

  /** Pending on the day of the query, whatever the period. */
  public record OverdueVisit(long inspectionId, long blockId, String blockCode, String problemName, LocalDate dueDate,
                             long daysOverdue) {}

  /** A calendar month of the twelve that end with the period. The last one only reaches the end of the period. */
  public record Month(String month, long records, List<MonthProduction> production, HealthTotals health, WorkTotals tasks,
                      WorkTotals prevention) {}

  public record MonthProduction(String unit, double harvested, ProductionTotals totals) {}

  /** Work by its scheduled date. Canceled and withdrawn work does not count. */
  public record Work(WorkTotals current, WorkTotals previous, List<BlockWork> blocks) {}

  /** Started work includes the tasks that wait for a review. */
  public record WorkTotals(long scheduled, long completed, long started, long pending, long blocked,
                           Double completedPercent) {}

  public record BlockWork(long blockId, String blockCode, String fieldName, WorkTotals totals, WorkTotals previous) {}
}
