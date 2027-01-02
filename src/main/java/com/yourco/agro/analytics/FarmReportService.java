package com.yourco.agro.analytics;

import com.yourco.agro.analytics.FarmReportDtos.*;
import com.yourco.agro.analytics.FarmReportRepository.*;
import com.yourco.agro.events.entity.EventType;
import com.yourco.agro.farm.FarmBusinessDate;
import com.yourco.agro.farm.ReportPeriod;
import com.yourco.agro.monitoring.MonitoringRecordType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
public class FarmReportService {
  private static final int TREND_MONTHS = 12;
  private static final String WEIGHT_UNIT = "kg";
  private static final Map<String, Double> KG_BY_UNIT = Map.of("g", 0.001, "kg", 1.0, "t", 1000.0, "lb", 0.45359237);

  // Weight goes first and records without a unit go last.
  private static final Comparator<String> UNIT_ORDER = Comparator.comparing((String unit) -> !WEIGHT_UNIT.equals(unit))
    .thenComparing(Comparator.nullsLast(Comparator.naturalOrder()));

  private final FarmReportRepository records;
  private final ReportAccess access;

  public FarmReportService(FarmReportRepository records, ReportAccess access) {
    this.records = records;
    this.access = access;
  }

  @Transactional(readOnly = true)
  public FarmReport report(Long farmId, LocalDate from, LocalDate until, Long fieldId, Long blockId) {
    access.require(farmId, fieldId, blockId);
    var period = ReportPeriod.of(from, until);
    var previous = period.previous();
    var months = Stream.iterate(YearMonth.from(period.until()).minusMonths(TREND_MONTHS - 1), month -> month.plusMonths(1))
      .limit(TREND_MONTHS).toList();
    var trendStart = months.get(0).atDay(1);
    var history = new ReportPeriod(trendStart.isBefore(previous.from()) ? trendStart : previous.from(), period.until());

    var blocks = records.findBlocks(farmId, fieldId, blockId);
    var blocksById = blocks.stream().collect(Collectors.toMap(BlockRow::id, Function.identity()));
    var harvests = records.findHarvests(farmId, fieldId, blockId, history.from(), history.until(), history.start(), history.end())
      .stream().map(FarmReportService::harvest).toList();
    var inspections = records.findInspections(farmId).stream().filter(row -> blocksById.containsKey(row.blockId())).toList();
    var visits = inspections.stream().filter(row -> row.canceledAt() == null).toList();
    var visitsInHistory = visits.stream().filter(row -> history.contains(row.inspectedOn())).toList();
    var fieldRecords = fieldRecords(farmId, fieldId, blockId, history, harvests, visitsInHistory);
    var tasks = records.findTasks(farmId, access.userId(), fieldId, blockId, history.from(), history.until());
    var prevention = records.findPreventiveWork(farmId, fieldId, blockId, history.from(), history.until());

    var water = new Water(records.sumAppliedWater(farmId, fieldId, blockId, period.start(), period.end()),
      records.sumAppliedWater(farmId, fieldId, blockId, previous.start(), previous.end()));
    return new FarmReport(farmId, period.from(), period.until(), previous.from(), previous.until(),
      activity(fieldRecords, period), activity(fieldRecords, previous), water,
      production(harvests, period, previous, blocksById), health(inspections, visitsInHistory, period, previous, blocks, months),
      months(months, harvests, fieldRecords, visitsInHistory, tasks, prevention, blocksById),
      work(tasks, period, previous, blocks), work(prevention, period, previous, blocks));
  }

  private List<FieldRecord> fieldRecords(Long farmId, Long fieldId, Long blockId, ReportPeriod history,
                                         List<Harvest> harvests, List<InspectionRow> visits) {
    var result = new ArrayList<FieldRecord>();
    harvests.forEach(row -> result.add(new FieldRecord(row.date(), RecordKind.HARVEST)));
    visits.forEach(row -> result.add(new FieldRecord(row.inspectedOn(), RecordKind.INSPECTION)));
    records.findOtherMonitoring(farmId, fieldId, blockId, history.start(), history.end())
      .forEach(row -> result.add(new FieldRecord(FarmBusinessDate.from(row.recordedAt()), kind(row.type()))));
    records.findEvents(farmId, fieldId, blockId, history.start(), history.end())
      .forEach(row -> result.add(new FieldRecord(FarmBusinessDate.from(row.occurredAt()), kind(row.type()))));
    return result;
  }

  private static RecordKind kind(MonitoringRecordType type) {
    return switch (type) {
      case HARVEST -> RecordKind.HARVEST;
      case IRRIGATION -> RecordKind.IRRIGATION;
      case FERTILIZER_APPLICATION -> RecordKind.FERTILIZER_APPLICATION;
      case HEALTH_OBSERVATION -> RecordKind.INSPECTION;
      case CROP_CYCLE, SOIL_SAMPLE -> RecordKind.OTHER;
    };
  }

  private static RecordKind kind(EventType type) {
    return switch (type) {
      case HARVEST_EVENT -> RecordKind.HARVEST;
      case IRRIGATION_EVENT -> RecordKind.IRRIGATION;
      case FERTILIZER_APPLICATION -> RecordKind.FERTILIZER_APPLICATION;
      case SCOUTING_OBSERVATION -> RecordKind.INSPECTION;
      default -> RecordKind.OTHER;
    };
  }

  private static Activity activity(List<FieldRecord> fieldRecords, ReportPeriod period) {
    var counts = fieldRecords.stream().filter(row -> period.contains(row.date()))
      .collect(Collectors.groupingBy(FieldRecord::kind, Collectors.counting()));
    return new Activity(counts.getOrDefault(RecordKind.HARVEST, 0L), counts.getOrDefault(RecordKind.IRRIGATION, 0L),
      counts.getOrDefault(RecordKind.FERTILIZER_APPLICATION, 0L), counts.getOrDefault(RecordKind.INSPECTION, 0L));
  }

  private static Harvest harvest(HarvestRow row) {
    double toReportUnit = row.unit() == null ? 1 : KG_BY_UNIT.getOrDefault(row.unit(), 1.0);
    String unit = row.unit() != null && KG_BY_UNIT.containsKey(row.unit()) ? WEIGHT_UNIT : row.unit();
    var date = row.harvestDate() == null ? FarmBusinessDate.from(row.recordedAt()) : row.harvestDate();
    return new Harvest(date, row.blockId(), row.fieldName(), unit, amount(row.harvested()) * toReportUnit,
      amount(row.estimated()) * toReportUnit, amount(row.rejected()) * toReportUnit, row.qualityGrade());
  }

  /** The database accepts older rows with missing or invalid quantities, which add nothing to a total. */
  private static double amount(Double value) {
    return value == null || !Double.isFinite(value) || value < 0 ? 0 : value;
  }

  private static Production production(List<Harvest> harvests, ReportPeriod period, ReportPeriod previous,
                                       Map<Long, BlockRow> blocks) {
    var current = harvests.stream().filter(row -> period.contains(row.date())).toList();
    var former = harvests.stream().filter(row -> previous.contains(row.date())).toList();
    var units = Stream.concat(current.stream(), former.stream()).map(Harvest::unit).distinct()
      .sorted(UNIT_ORDER)
      .map(unit -> new UnitProduction(unit, productionTotals(ofUnit(current, unit), blocks),
        productionTotals(ofUnit(former, unit), blocks))).toList();

    var currentByPlace = current.stream().collect(Collectors.groupingBy(Harvest::place));
    var formerByPlace = former.stream().collect(Collectors.groupingBy(Harvest::place));
    // A place harvested only in the previous period stays in the list, so that its fall is visible.
    var blockRows = Stream.concat(current.stream(), former.stream()).map(Harvest::place).distinct().map(place -> {
      var block = place.blockId() == null ? null : blocks.get(place.blockId());
      return new BlockProduction(place.blockId(), block == null ? null : block.code(), place.fieldName(),
        block == null ? null : block.areaHa(), place.unit(),
        productionTotals(currentByPlace.getOrDefault(place, List.of()), blocks),
        productionTotals(formerByPlace.getOrDefault(place, List.of()), blocks));
    }).sorted(Comparator.comparing(BlockProduction::unit, UNIT_ORDER)
      .thenComparing(row -> row.totals().harvested(), Comparator.reverseOrder())).toList();

    var byGrade = new HashMap<QualityKey, List<Harvest>>();
    for (var row : current) {
      byGrade.computeIfAbsent(new QualityKey(row.unit(), row.qualityGrade()), ignored -> new ArrayList<>()).add(row);
    }
    var quality = byGrade.entrySet().stream()
      .map(entry -> new QualityProduction(entry.getKey().grade(), entry.getKey().unit(), entry.getValue().size(),
        entry.getValue().stream().mapToDouble(Harvest::harvested).sum()))
      .sorted(Comparator.comparing(QualityProduction::unit, UNIT_ORDER)
        .thenComparing(QualityProduction::harvested, Comparator.reverseOrder())).toList();
    return new Production(units, blockRows, quality);
  }

  private static List<Harvest> ofUnit(List<Harvest> harvests, String unit) {
    return harvests.stream().filter(row -> Objects.equals(row.unit(), unit)).toList();
  }

  private static ProductionTotals productionTotals(List<Harvest> harvests, Map<Long, BlockRow> blocks) {
    double harvested = 0;
    double estimated = 0;
    double rejected = 0;
    double cutWithEstimate = 0;
    double harvestedWithArea = 0;
    var areaByBlock = new HashMap<Long, Double>();
    for (var row : harvests) {
      harvested += row.harvested();
      estimated += row.estimated();
      rejected += row.rejected();
      if (row.estimated() > 0) cutWithEstimate += row.harvested() + row.rejected();
      var block = row.blockId() == null ? null : blocks.get(row.blockId());
      if (block != null && block.areaHa() != null && block.areaHa() > 0) {
        harvestedWithArea += row.harvested();
        areaByBlock.put(block.id(), block.areaHa());
      }
    }
    double area = areaByBlock.values().stream().mapToDouble(Double::doubleValue).sum();
    return new ProductionTotals(harvests.size(), harvested, estimated, rejected, percent(cutWithEstimate, estimated),
      percent(rejected, harvested + rejected), area == 0 ? null : harvestedWithArea / area);
  }

  private static Health health(List<InspectionRow> inspections, List<InspectionRow> visits, ReportPeriod period,
                               ReportPeriod previous, List<BlockRow> blocks, List<YearMonth> months) {
    var current = visitsIn(visits, period);
    var former = visitsIn(visits, previous);
    var problems = visits.stream().collect(Collectors.groupingBy(InspectionRow::problemCode)).entrySet().stream()
      .map(entry -> new ProblemHealth(entry.getKey(), entry.getValue().get(0).problemName(),
        entry.getValue().get(0).problemCategory(), healthTotals(visitsIn(entry.getValue(), period)), healthTotals(visitsIn(entry.getValue(), previous)),
        monthlyIncidence(entry.getValue(), months)))
      .sorted(Comparator.comparing((ProblemHealth row) -> row.totals().incidencePercent(),
        Comparator.nullsLast(Comparator.reverseOrder())).thenComparing(ProblemHealth::problemName)).toList();
    var visitsByBlock = visits.stream().collect(Collectors.groupingBy(InspectionRow::blockId));
    var blockRows = blocks.stream().map(block -> {
      var blockVisits = visitsByBlock.getOrDefault(block.id(), List.of());
      return new BlockHealth(block.id(), block.code(), block.fieldName(), healthTotals(visitsIn(blockVisits, period)),
        healthTotals(visitsIn(blockVisits, previous)), monthlyIncidence(blockVisits, months));
    }).toList();
    return new Health(healthTotals(current), healthTotals(former), problems, blockRows, overdueVisits(inspections, blocks));
  }

  private static List<InspectionRow> visitsIn(List<InspectionRow> visits, ReportPeriod period) {
    return visits.stream().filter(row -> period.contains(row.inspectedOn())).toList();
  }

  private static List<MonthIncidence> monthlyIncidence(List<InspectionRow> visits, List<YearMonth> months) {
    var visitsByMonth = visits.stream().collect(Collectors.groupingBy(row -> YearMonth.from(row.inspectedOn())));
    return months.stream().map(month -> {
      var totals = healthTotals(visitsByMonth.getOrDefault(month, List.of()));
      return new MonthIncidence(month.toString(), totals.inspectedPlants(), totals.affectedPlants(), totals.incidencePercent());
    }).toList();
  }

  private static HealthTotals healthTotals(List<InspectionRow> visits) {
    var assessed = visits.stream().filter(Predicate.not(FarmReportService::isDiscarded)).toList();
    long inspected = assessed.stream().mapToLong(InspectionRow::inspectedPlants).sum();
    long affected = assessed.stream().mapToLong(InspectionRow::affectedPlants).sum();
    var severity = assessed.stream().mapToDouble(InspectionRow::severityPercent).average();
    long confirmed = assessed.stream().filter(row -> "CONFIRMED".equals(row.assessmentStatus())).count();
    return new HealthTotals(visits.size(), visits.size() - assessed.size(), confirmed, inspected, affected,
      percent(affected, inspected), severity.isPresent() ? severity.getAsDouble() : null);
  }

  private static boolean isDiscarded(InspectionRow row) {
    return "DISCARDED".equals(row.assessmentStatus());
  }

  private static List<OverdueVisit> overdueVisits(List<InspectionRow> inspections, List<BlockRow> blocks) {
    var byId = inspections.stream().collect(Collectors.toMap(InspectionRow::id, Function.identity()));
    var visited = new HashSet<Long>();
    for (var row : inspections) {
      if (row.canceledAt() != null) continue;
      var parentId = row.parentId();
      while (parentId != null && visited.add(parentId)) {
        var parent = byId.get(parentId);
        parentId = parent == null ? null : parent.parentId();
      }
    }
    var codes = blocks.stream().collect(Collectors.toMap(BlockRow::id, BlockRow::code));
    var today = FarmBusinessDate.today();
    return inspections.stream()
      .filter(row -> row.canceledAt() == null && !row.resolved() && !isDiscarded(row) && row.problemActive())
      .filter(row -> !visited.contains(row.id()) && row.dueDate().isBefore(today))
      .sorted(Comparator.comparing(InspectionRow::dueDate).thenComparing(InspectionRow::id))
      .map(row -> new OverdueVisit(row.id(), row.blockId(), codes.get(row.blockId()), row.problemName(), row.dueDate(),
        ChronoUnit.DAYS.between(row.dueDate(), today))).toList();
  }

  private static Work work(List<WorkRow> rows, ReportPeriod period, ReportPeriod previous, List<BlockRow> blocks) {
    var current = rows.stream().filter(row -> period.contains(row.date())).toList();
    var former = rows.stream().filter(row -> previous.contains(row.date())).toList();
    var blockRows = blocks.stream().map(block -> new BlockWork(block.id(), block.code(), block.fieldName(),
      workTotals(ofBlock(current, block)), workTotals(ofBlock(former, block)))).toList();
    return new Work(workTotals(current), workTotals(former), blockRows);
  }

  private static List<WorkRow> ofBlock(List<WorkRow> rows, BlockRow block) {
    return rows.stream().filter(row -> block.id().equals(row.blockId())).toList();
  }

  /** Tasks and preventive measures name their states differently. */
  private static WorkTotals workTotals(List<WorkRow> rows) {
    long completed = 0;
    long started = 0;
    long blocked = 0;
    for (var row : rows) {
      switch (row.status()) {
        case "completed", "COMPLETED" -> completed++;
        case "progress", "review", "IN_PROGRESS" -> started++;
        case "blocked" -> blocked++;
        default -> { }
      }
    }
    return new WorkTotals(rows.size(), completed, started, rows.size() - completed - started - blocked, blocked,
      percent(completed, rows.size()));
  }

  private static List<Month> months(List<YearMonth> months, List<Harvest> harvests, List<FieldRecord> fieldRecords,
                                    List<InspectionRow> visits, List<WorkRow> tasks, List<WorkRow> prevention,
                                    Map<Long, BlockRow> blocks) {
    var harvestsByMonth = harvests.stream().collect(Collectors.groupingBy(row -> YearMonth.from(row.date())));
    var recordsByMonth = fieldRecords.stream()
      .collect(Collectors.groupingBy(row -> YearMonth.from(row.date()), Collectors.counting()));
    var visitsByMonth = visits.stream().collect(Collectors.groupingBy(row -> YearMonth.from(row.inspectedOn())));
    var tasksByMonth = tasks.stream().collect(Collectors.groupingBy(row -> YearMonth.from(row.date())));
    var preventionByMonth = prevention.stream().collect(Collectors.groupingBy(row -> YearMonth.from(row.date())));
    return months.stream().map(month -> {
      var monthHarvests = harvestsByMonth.getOrDefault(month, List.of());
      var production = monthHarvests.stream().map(Harvest::unit).distinct().sorted(UNIT_ORDER)
        .map(unit -> {
          var totals = productionTotals(ofUnit(monthHarvests, unit), blocks);
          return new MonthProduction(unit, totals.harvested(), totals);
        }).toList();
      return new Month(month.toString(), recordsByMonth.getOrDefault(month, 0L), production,
        healthTotals(visitsByMonth.getOrDefault(month, List.of())), workTotals(tasksByMonth.getOrDefault(month, List.of())),
        workTotals(preventionByMonth.getOrDefault(month, List.of())));
    }).toList();
  }

  private static Double percent(double part, double total) {
    return total == 0 ? null : part * 100 / total;
  }

  private enum RecordKind { HARVEST, IRRIGATION, FERTILIZER_APPLICATION, INSPECTION, OTHER }

  private record FieldRecord(LocalDate date, RecordKind kind) {}

  private record Harvest(LocalDate date, Long blockId, String fieldName, String unit, double harvested, double estimated,
                         double rejected, String qualityGrade) {
    HarvestPlace place() {
      return new HarvestPlace(blockId, fieldName, unit);
    }
  }

  private record HarvestPlace(Long blockId, String fieldName, String unit) {}

  private record QualityKey(String unit, String grade) {}
}
