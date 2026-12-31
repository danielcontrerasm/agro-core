package com.yourco.agro.irrigation;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yourco.agro.auth.FarmAccess;
import com.yourco.agro.events.entity.EventType;
import com.yourco.agro.events.entity.FieldEvent;
import com.yourco.agro.farm.FarmBusinessDate;
import com.yourco.agro.irrigation.IrrigationExecutionRepository.SectorExecution;
import com.yourco.agro.irrigation.IrrigationMoistureReadingRepository.ManualReading;
import com.yourco.agro.irrigation.IrrigationMoistureReadingRepository.MoistureReading;
import com.yourco.agro.irrigation.IrrigationPlanRepository.ExecutedTotals;
import com.yourco.agro.irrigation.IrrigationPlanRepository.GeneratedTotals;
import com.yourco.agro.irrigation.IrrigationPlanRepository.Occurrence;
import com.yourco.agro.irrigation.IrrigationRecurringScheduleHistoryRepository.HistoryCount;
import com.yourco.agro.irrigation.IrrigationTaskRepository.TaskStatus;
import com.yourco.agro.tasks.FarmTask;
import com.yourco.agro.tasks.TaskDtos;
import com.yourco.agro.tasks.TaskService;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.math.*;
import java.time.*;
import java.util.*;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import static com.yourco.agro.irrigation.IrrigationDtos.*;

@Service
public class IrrigationService {
  private static final String DUPLICATE_BALANCE = "Ya existe un balance para ese sector y fecha";
  private static final String DUPLICATE_ASSET = "Ya existe otro activo con ese código en la finca";
  private static final String UNIQUE_VIOLATION = "23505";

  private final FarmAccess access;
  private final TaskService tasks;
  private final ObjectMapper json;
  private final IrrigationMoistureReadingRepository moistureReadings;
  private final IrrigationRepositories records;

  public IrrigationService(FarmAccess access, TaskService tasks, ObjectMapper json,
                           IrrigationMoistureReadingRepository moistureReadings, IrrigationRepositories records) {
    this.access=access; this.tasks=tasks; this.json=json;
    this.moistureReadings = moistureReadings;
    this.records = records;
  }
  private ResponseStatusException bad(String detail) { return new ResponseStatusException(HttpStatus.BAD_REQUEST,detail); }
  private ResponseStatusException conflict(String detail) { return new ResponseStatusException(HttpStatus.CONFLICT,detail); }
  private ResponseStatusException notFound() { return new ResponseStatusException(HttpStatus.NOT_FOUND,"Registro de riego no encontrado"); }
  private void requireVersion(Long currentVersion,Long version,String message) {
    if (currentVersion.longValue()!=version) throw conflict(message);
  }
  /** Turns a unique violation into a conflict. Any other integrity failure stays a server error. */
  private <T> T rejectDuplicate(String detail, Supplier<T> write) {
    try {
      return write.get();
    } catch (DataIntegrityViolationException failure) {
      if (failure.getCause() instanceof ConstraintViolationException constraint && UNIQUE_VIOLATION.equals(constraint.getSQLState())) {
        throw new ResponseStatusException(HttpStatus.CONFLICT, detail, failure);
      }
      throw failure;
    }
  }
  private String encode(Object value) {
    try { return json.writeValueAsString(value); } catch (Exception exception) { throw new IllegalStateException(exception); }
  }
  private Map<String,Object> decode(String value) {
    try {
      return json.readerFor(new TypeReference<LinkedHashMap<String,Object>>() {})
        .with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).readValue(value);
    }
    catch (Exception exception) { throw new IllegalStateException(exception); }
  }
  private BigDecimal decimal(Object value) { return new BigDecimal(value.toString()); }
  // Checks access with a scalar read so the sector is loaded, and locked when asked, only afterwards.
  private void requireSectorAccess(long id,boolean manage) {
    long blockId=records.sectors().findBlockId(id).orElseThrow(this::notFound);
    access.require(access.blockFarm(blockId),manage);
  }
  private IrrigationSector sector(long id,boolean manage,boolean lock) {
    requireSectorAccess(id,manage);
    var sectors=records.sectors();
    return (lock ? sectors.lockById(id) : sectors.findById(id)).orElseThrow(this::notFound);
  }
  private IrrigationPlan plan(long id,boolean manage,boolean lock) {
    long sectorId=records.plans().findSectorId(id).orElseThrow(this::notFound); requireSectorAccess(sectorId,manage);
    var plans=records.plans();
    return (lock ? plans.lockById(id) : plans.findById(id)).orElseThrow(this::notFound);
  }
  private Map<String,Object> present(String details,Long id,Long createdBy,Instant createdAt) {
    var value=decode(details); value.put("id",id); value.put("createdBy",createdBy); value.put("createdAt",createdAt.toString()); return value;
  }
  private Map<String,Object> presentSector(IrrigationSector sector) {
    var value=present(sector.getDetails(),sector.getId(),sector.getCreatedBy(),sector.getCreatedAt()); value.put("version",sector.getVersion()); return value;
  }
  private Map<String,Object> presentManualMeasurement(ManualReading reading) {
    var measurement = decode(reading.details());
    measurement.put("id", reading.id());
    measurement.put("createdBy", reading.createdBy());
    measurement.put("createdAt", reading.createdAt());
    measurement.put("source", "MANUAL");
    return measurement;
  }
  private double maxSensorMoisture(Map<String,Object> config) {
    return "KPA".equals(config.get("unit")) ? Double.MAX_VALUE : 100;
  }
  private Map<String,Object> presentSensorMeasurement(MoistureReading reading, Map<String,Object> config) {
    var measurement = new LinkedHashMap<String,Object>();
    measurement.put("id", "sensor-" + reading.sectorId() + "-" + reading.id());
    measurement.put("sectorId", reading.sectorId());
    measurement.put("recordedAt", reading.recordedAt().toString());
    measurement.put("value", reading.moisture());
    measurement.put("source", "SENSOR");
    measurement.put("unit", config.get("unit"));
    measurement.put("depthCm", config.get("depthCm"));
    measurement.put("instrument", "Sensor #" + config.get("sensorDeviceId"));
    if (reading.calibrationFailed()) {
      measurement.put("calibrationFailed", true);
    }
    return measurement;
  }
  private Map<Long,Double> maxMoistureBySector(List<IrrigationSector> sectors) {
    return sectors.stream().filter(sector -> sector.getSensorDeviceId() != null)
      .collect(Collectors.toMap(IrrigationSector::getId, sector -> maxSensorMoisture(decode(sector.getDetails()))));
  }
  private List<Map<String,Object>> measurements(List<IrrigationSector> sectors) {
    var manualBySector = moistureReadings.findRecentManual(sectors.stream().map(IrrigationSector::getId).toList(), 200);
    var sensorBySector = moistureReadings.findRecent(maxMoistureBySector(sectors));
    var newestFirst = Comparator.comparing((Map<String,Object> value) -> Instant.parse(value.get("recordedAt").toString())).reversed();
    var result = new ArrayList<Map<String,Object>>();
    for (var sector : sectors) {
      var sectorMeasurements = new ArrayList<Map<String,Object>>();
      for (var reading : manualBySector.getOrDefault(sector.getId(), List.of())) {
        sectorMeasurements.add(presentManualMeasurement(reading));
      }
      var config = decode(sector.getDetails());
      for (var reading : sensorBySector.getOrDefault(sector.getId(), List.of())) {
        sectorMeasurements.add(presentSensorMeasurement(reading, config));
      }
      sectorMeasurements.sort(newestFirst);
      result.addAll(sectorMeasurements);
    }
    return result;
  }
  public static String condition(Map<String,Object> config,Map<String,Object> latest,Instant now) {
    if (latest==null) return "NO_DATA";
    if (Instant.parse(latest.get("recordedAt").toString()).plusSeconds(((Number) config.get("maxAgeHours")).longValue()*3600).isBefore(now)) return "STALE";
    if (config.get("lowerBound")==null || config.get("upperBound")==null) return "UNCONFIGURED";
    BigDecimal value=new BigDecimal(latest.get("value").toString());
    return value.compareTo(new BigDecimal(config.get("lowerBound").toString()))<0 ? "BELOW_RANGE" : value.compareTo(new BigDecimal(config.get("upperBound").toString()))>0 ? "ABOVE_RANGE" : "IN_RANGE";
  }
  private Map<String,Object> sectorStatus(IrrigationSector sector) { return sectorStatuses(List.of(sector)).get(0); }
  private List<Map<String,Object>> sectorStatuses(List<IrrigationSector> sectors) {
    var manualBySector = moistureReadings.findRecentManual(sectors.stream().map(IrrigationSector::getId).toList(), 1);
    var reliableBySector = moistureReadings.findLatestReliable(maxMoistureBySector(sectors));
    Instant now = Instant.now();
    return sectors.stream().map(sector -> {
      var manual = manualBySector.getOrDefault(sector.getId(), List.of()).stream().findFirst().orElse(null);
      return sectorStatus(sector, manual, reliableBySector.get(sector.getId()), now);
    }).toList();
  }
  private Map<String,Object> sectorStatus(IrrigationSector sector, ManualReading manual, MoistureReading reliable, Instant now) {
    var config = presentSector(sector);
    var latest = manual == null ? null : presentManualMeasurement(manual);
    if (sector.getSensorDeviceId() != null) {
      var sensorMeasurement = reliable == null ? null : presentSensorMeasurement(reliable, config);
      config.put("sensorCondition", condition(config, sensorMeasurement, now));
      if (reliable != null && (latest == null || reliable.recordedAt().isAfter(Instant.parse(latest.get("recordedAt").toString())))) {
        latest = sensorMeasurement;
      }
    }
    config.put("latest", latest);
    config.put("condition", condition(config, latest, now));
    return config;
  }
  /** The sectors of each block with their current moisture. The caller must have checked access to the blocks. */
  public Map<Long,List<Map<String,Object>>> sectorsByBlock(Collection<Long> blockIds) {
    var sectors = records.sectors().findByBlockIdInOrderByIdAsc(blockIds);
    var statuses = sectorStatuses(sectors);
    var byBlock = new HashMap<Long,List<Map<String,Object>>>();
    for (int index = 0; index < sectors.size(); index++) {
      byBlock.computeIfAbsent(sectors.get(index).getBlockId(), ignored -> new ArrayList<>()).add(statuses.get(index));
    }
    return byBlock;
  }
  private Map<String,Object> presentPlan(IrrigationPlan plan) { return presentPlans(List.of(plan)).get(0); }
  /** The snapshot of the sector is the largest part of a plan and only its detail shows it. */
  List<Map<String,Object>> presentPlansWithoutSnapshot(List<IrrigationPlan> plans) {
    var presented = presentPlans(plans);
    presented.forEach(plan -> plan.remove("sectorSnapshot"));
    return presented;
  }
  public Map<String,Object> requirePlan(long id) { return presentPlan(plan(id, false, false)); }
  private List<Map<String,Object>> presentPlans(List<IrrigationPlan> plans) {
    var planIds = plans.stream().map(IrrigationPlan::getId).toList();
    var taskIds = plans.stream().map(IrrigationPlan::getTaskId).filter(Objects::nonNull).toList();
    var totalsByPlan = records.plans().sumExecutions(planIds).stream()
      .collect(Collectors.toMap(ExecutedTotals::planId, Function.identity()));
    var statusByTask = records.tasks().findStatuses(taskIds).stream()
      .collect(Collectors.toMap(TaskStatus::taskId, TaskStatus::status));
    return plans.stream()
      .map(plan -> presentPlan(plan, totalsByPlan.get(plan.getId()), statusByTask.get(plan.getTaskId()))).toList();
  }
  private Map<String,Object> presentPlan(IrrigationPlan plan,ExecutedTotals executed,String taskStatus) {
    var value=present(plan.getDetails(),plan.getId(),plan.getCreatedBy(),plan.getCreatedAt()); value.put("version",plan.getVersion()); value.put("taskId",plan.getTaskId()); value.put("status",plan.getStatus());
    value.put("recurringScheduleId",plan.getRecurringScheduleId()); value.put("occurrenceOn",plan.getOccurrenceOn());
    value.put("canceledBy",plan.getCanceledBy()); value.put("cancelReason",plan.getCancelReason()); value.put("canceledAt",plan.getCanceledAt());
    value.put("actualVolumeM3",executed==null?BigDecimal.ZERO:executed.volumeM3());
    value.put("actualDurationMinutes",executed==null?BigDecimal.ZERO:executed.durationMinutes());
    if (plan.getTaskId()!=null) value.put("taskStatus",taskStatus);
    return value;
  }
  private long scheduleFarm(IrrigationRecurringSchedule schedule) {
    return records.sectors().findFarmId(schedule.getSectorId()).orElseThrow(this::notFound);
  }
  private IrrigationRecurringSchedule recurringSchedule(long id,boolean manage,boolean lock) {
    var schedules=records.recurringSchedules();
    long sectorId=schedules.findSectorId(id).orElseThrow(this::notFound);
    access.require(records.sectors().findFarmId(sectorId).orElseThrow(this::notFound),manage);
    return (lock ? schedules.lockById(id) : schedules.findById(id)).orElseThrow(this::notFound);
  }
  private IrrigationRecurringSchedule requireRecurringSchedule(long id) {
    return records.recurringSchedules().findById(id).orElseThrow(this::notFound);
  }
  private LocalDate localDate(Object value) {
    if (value instanceof LocalDate date) return date;
    return LocalDate.parse(value.toString());
  }
  private LocalTime localTime(Object value) {
    if (value instanceof LocalTime time) return time;
    return LocalTime.parse(value.toString());
  }
  private void validateRecurringDates(LocalDate startDate,LocalDate endDate) {
    if (endDate.isBefore(startDate)) throw bad("La fecha final debe ser igual o posterior a la fecha inicial");
    if (startDate.plusDays(730).isBefore(endDate)) throw bad("La recurrencia no puede superar dos años");
  }
  private void validateRecurringWindow(LocalDate from,LocalDate until) {
    if (until.isBefore(from)) throw bad("El final de la ventana debe ser posterior al inicio");
    if (from.plusDays(366).isBefore(until)) throw bad("La ventana de generación no puede superar 366 días");
  }
  private void validateAssignee(long farmId,long assigneeId) {
    if (records.memberships().findRole(farmId,assigneeId).isEmpty()) throw bad("El responsable debe pertenecer a la finca");
  }
  private LocalDate nextDate(IrrigationRecurringSchedule schedule,LocalDate date) {
    int interval=schedule.getRecurrenceInterval();
    return "WEEKLY".equals(schedule.getRecurrenceUnit()) ? date.plusWeeks(interval) : date.plusDays(interval);
  }
  private List<LocalDate> occurrenceDates(IrrigationRecurringSchedule schedule,LocalDate from,LocalDate until) {
    if (until.isBefore(from)) return List.of();
    LocalDate start=schedule.getStartDate(); LocalDate end=schedule.getEndDate();
    LocalDate cursor=start; while (cursor.isBefore(from) && !cursor.isAfter(end)) cursor=nextDate(schedule,cursor);
    var dates=new ArrayList<LocalDate>();
    while (!cursor.isAfter(until) && !cursor.isAfter(end)) { if (!cursor.isBefore(from)) dates.add(cursor); cursor=nextDate(schedule,cursor); }
    return dates;
  }
  private List<Map<String,Object>> preview(IrrigationRecurringSchedule schedule,LocalDate from,LocalDate until) {
    return preview(schedule,from,until,records.plans().findOccurrences(List.of(schedule.getId()),from,until));
  }
  private List<Map<String,Object>> preview(IrrigationRecurringSchedule schedule,LocalDate from,LocalDate until,List<Occurrence> occurrences) {
    var generatedByDate=new HashMap<LocalDate,Occurrence>();
    for (var occurrence: occurrences) generatedByDate.putIfAbsent(occurrence.occurrenceOn(),occurrence);
    var result=new ArrayList<Map<String,Object>>();
    for (var date: occurrenceDates(schedule,from,until)) {
      var value=new LinkedHashMap<String,Object>(); value.put("date",date.toString());
      var generated=generatedByDate.get(date);
      value.put("generated",generated!=null); value.put("planId",generated==null?null:generated.id()); value.put("taskId",generated==null?null:generated.taskId()); value.put("status",generated==null?null:generated.status()); result.add(value);
    }
    return result;
  }
  private Map<String,Object> presentRecurringSchedule(IrrigationRecurringSchedule schedule) { return presentRecurringSchedules(List.of(schedule)).get(0); }
  private List<Map<String,Object>> presentRecurringSchedules(List<IrrigationRecurringSchedule> schedules) {
    var ids = schedules.stream().map(IrrigationRecurringSchedule::getId).toList();
    LocalDate today = FarmBusinessDate.today();
    LocalDate horizon = today.plusDays(30);
    var occurrencesBySchedule = records.plans().findOccurrences(ids, today, horizon).stream()
      .collect(Collectors.groupingBy(Occurrence::scheduleId));
    var generatedBySchedule = records.plans().countGenerated(ids).stream()
      .collect(Collectors.toMap(GeneratedTotals::scheduleId, Function.identity()));
    var changesBySchedule = records.scheduleHistory().countChanges(ids).stream()
      .collect(Collectors.toMap(HistoryCount::scheduleId, HistoryCount::changes));
    return schedules.stream().map(schedule -> {
      long id = schedule.getId();
      var upcoming = preview(schedule, today, horizon, occurrencesBySchedule.getOrDefault(id, List.of()));
      return presentRecurringSchedule(schedule, upcoming, generatedBySchedule.get(id), changesBySchedule.getOrDefault(id, 0L));
    }).toList();
  }
  private Map<String,Object> presentRecurringSchedule(IrrigationRecurringSchedule schedule,List<Map<String,Object>> upcoming,GeneratedTotals generated,long changes) {
    var value=new LinkedHashMap<String,Object>();
    value.put("id",schedule.getId()); value.put("sectorId",schedule.getSectorId()); value.put("startDate",schedule.getStartDate()); value.put("endDate",schedule.getEndDate());
    value.put("scheduledTime",schedule.getScheduledTime()); value.put("recurrenceUnit",schedule.getRecurrenceUnit()); value.put("recurrenceInterval",schedule.getRecurrenceInterval());
    value.put("durationMinutes",schedule.getDurationMinutes()); value.put("volumeM3",schedule.getVolumeM3()); value.put("assigneeId",schedule.getAssigneeId());
    value.put("justification",schedule.getJustification()); value.put("instructions",schedule.getInstructions()); value.put("status",schedule.getStatus()); value.put("version",schedule.getVersion());
    value.put("createdBy",schedule.getCreatedBy()); value.put("createdAt",schedule.getCreatedAt()); value.put("cancelReason",schedule.getCancelReason()); value.put("canceledAt",schedule.getCanceledAt());
    value.put("upcoming",upcoming);
    value.put("nextOccurrence",upcoming.stream().filter(item -> !Boolean.TRUE.equals(item.get("generated"))).map(item -> item.get("date")).findFirst().orElse(null));
    value.put("generatedCount",generated==null?0:Math.toIntExact(generated.planCount()));
    value.put("taskCount",generated==null?0:Math.toIntExact(generated.taskCount()));
    value.put("historyCount",Math.toIntExact(changes));
    return value;
  }
  private void history(long scheduleId,String action,String details,long userId) {
    var entry=new IrrigationRecurringScheduleHistory();
    entry.setScheduleId(scheduleId); entry.setAction(action); entry.setDetails(details); entry.setCreatedBy(userId);
    records.scheduleHistory().save(entry);
  }
  private long recurringTask(IrrigationRecurringSchedule schedule,IrrigationSector sector,LocalDate date) {
    long farmId=scheduleFarm(schedule); long blockId=sector.getBlockId(); validateAssignee(farmId,schedule.getAssigneeId());
    var config=decode(sector.getDetails()); String name=Objects.toString(config.get("name"),"Sector "+blockId);
    String title="Riego recurrente #"+schedule.getId()+" · "+name; String instructions="Programación recurrente #"+schedule.getId()+". Duración: "+schedule.getDurationMinutes()+" min. Volumen: "+schedule.getVolumeM3()+" m³. "+schedule.getInstructions()+". Justificación: "+schedule.getJustification();
    // Generated turns run without a signed-in user, so the task belongs to the schedule author.
    var task=new FarmTask();
    task.setFarmId(farmId); task.setBlockId(blockId); task.setAssigneeId(schedule.getAssigneeId()); task.setTitle(title);
    task.setActivity("irrigation"); task.setScheduledDate(date); task.setScheduledTime(schedule.getScheduledTime()); task.setPriority("Media");
    task.setInstructions(instructions); task.setCreatedByUserId(schedule.getCreatedBy());
    return records.tasks().save(task).getId();
  }
  private int generateLocked(IrrigationRecurringSchedule schedule,LocalDate from,LocalDate until,long actorId) {
    if (!"ACTIVE".equals(schedule.getStatus())) throw bad("La recurrencia debe estar activa para generar tareas");
    validateRecurringWindow(from,until); int created=0; var planIds=new ArrayList<Long>();
    for (var date: occurrenceDates(schedule,from,until)) {
      if (records.plans().countByRecurringScheduleIdAndOccurrenceOn(schedule.getId(),date)>0) continue;
      var sector=records.sectors().findById(schedule.getSectorId()).orElseThrow(this::notFound);
      var plan=new Plan(sector.getId(),date,schedule.getScheduledTime(),decimal(schedule.getDurationMinutes()),decimal(schedule.getVolumeM3()),schedule.getAssigneeId(),Objects.toString(schedule.getJustification()),Objects.toString(schedule.getInstructions()));
      var details=json.convertValue(plan,new TypeReference<LinkedHashMap<String,Object>>() {}); details.put("sectorSnapshot",sectorStatus(sector));
      var generated=new IrrigationPlan();
      generated.setSectorId(sector.getId()); generated.setDetails(encode(details)); generated.setScheduledOn(date); generated.setRecurringScheduleId(schedule.getId()); generated.setOccurrenceOn(date); generated.setCreatedBy(schedule.getCreatedBy());
      generated=records.plans().save(generated);
      long taskId=recurringTask(schedule,sector,date); generated.setTaskId(taskId); generated.setVersion(generated.getVersion()+1);
      planIds.add(generated.getId()); created++;
    }
    if (created>0) { var details=new LinkedHashMap<String,Object>(); details.put("from",from); details.put("until",until); details.put("planIds",planIds); history(schedule.getId(),"GENERATED",encode(details),actorId); }
    return created;
  }
  private Map<String,Object> presentExecution(IrrigationExecution execution) {
    var value=present(execution.getDetails(),execution.getId(),execution.getCreatedBy(),execution.getCreatedAt()); value.put("planId",execution.getPlanId()); value.put("eventId",execution.getEventId()); value.put("volumeM3",execution.getVolumeM3()); value.put("durationMinutes",execution.getDurationMinutes()); return value;
  }
  Map<String,Object> presentExecution(SectorExecution item) {
    var value = presentExecution(item.execution());
    value.put("sectorId", item.sectorId());
    return value;
  }
  private List<Map<String,Object>> listing(List<Map<String,Object>> rows,List<String> columns) {
    return rows.stream().map(row -> IrrigationRecordColumns.listing(row,columns)).toList();
  }
  public Map<String,Object> list(long farmId) {
    return list(farmId, EnumSet.allOf(IrrigationSection.class));
  }
  /** Reads only the given sections. The others are absent from the result. */
  public Map<String,Object> list(long farmId, Set<IrrigationSection> sections) {
    return list(farmId, sections, null);
  }
  /**
   * With a summary date, plans and executions contain only the records that the summary of that day needs instead of
   * the whole history.
   */
  @Transactional(readOnly = true)
  public Map<String,Object> list(long farmId, Set<IrrigationSection> sections, LocalDate summaryDate) {
    access.require(farmId, false);
    if (summaryDate != null && (summaryDate.getYear() < 1 || summaryDate.getYear() > 9999)) {
      throw bad("summaryDate debe estar entre los años 1 y 9999");
    }
    var sectors = records.sectors().findFarmSectors(farmId);
    var result = new LinkedHashMap<String,Object>();
    for (var section : IrrigationSection.values()) {
      if (sections.contains(section)) {
        result.put(section.field(), summaryDate == null
          ? listSection(section, farmId, sectors) : listSummarySection(section, farmId, sectors, summaryDate));
      }
    }
    return result;
  }
  private List<Map<String,Object>> listSummarySection(IrrigationSection section, long farmId,
                                                      List<IrrigationSector> sectors, LocalDate summaryDate) {
    var sectorIds = sectors.stream().map(IrrigationSector::getId).toList();
    return switch (section) {
      case PLANS -> presentPlansWithoutSnapshot(summaryPlans(sectorIds, summaryDate));
      case EXECUTIONS -> summaryExecutions(sectorIds, summaryDate).stream().map(this::presentExecution).toList();
      default -> listSection(section, farmId, sectors);
    };
  }
  private List<IrrigationPlan> summaryPlans(List<Long> sectorIds, LocalDate summaryDate) {
    var today = FarmBusinessDate.today();
    var plansById = new TreeMap<Long,IrrigationPlan>(Comparator.reverseOrder());
    for (var found : List.of(records.plans().findDueAndOnDays(sectorIds, Set.copyOf(List.of(summaryDate, today)), today),
        records.plans().findNextBySector(sectorIds, today), records.plans().findExceeded(sectorIds))) {
      found.forEach(plan -> plansById.put(plan.getId(), plan));
    }
    return List.copyOf(plansById.values());
  }
  private Collection<SectorExecution> summaryExecutions(List<Long> sectorIds, LocalDate summaryDate) {
    var executions = new LinkedHashSet<>(records.executions().findEndedBetween(sectorIds,
      FarmBusinessDate.startOf(summaryDate), FarmBusinessDate.startOf(summaryDate.plusDays(1))));
    executions.addAll(records.executions().findLatestBySector(sectorIds));
    return executions.stream().sorted(Comparator.comparing((SectorExecution item) -> item.execution().getEndedAt())
      .thenComparing(item -> item.execution().getId()).reversed()).toList();
  }
  private List<Map<String,Object>> listSection(IrrigationSection section, long farmId, List<IrrigationSector> sectors) {
    return switch (section) {
      case SECTORS -> sectorStatuses(sectors);
      case MEASUREMENTS -> measurements(sectors);
      case PLANS -> presentPlans(records.plans().findFarmPlans(farmId));
      case EXECUTIONS -> records.executions().findFarmExecutions(farmId).stream().map(this::presentExecution).toList();
      case RECURRING_SCHEDULES -> presentRecurringSchedules(records.recurringSchedules().findFarmSchedules(farmId));
      case WATER_SOURCES -> listing(records.waterSources().findByFarmIdOrderByNameAsc(farmId).stream()
        .map(IrrigationRecordColumns::of).toList(), IrrigationRecordColumns.WATER_SOURCE_LISTING);
      case WATER_QUALITY -> listing(records.waterQuality().findFarmQuality(farmId).stream()
        .map(IrrigationRecordColumns::of).toList(), IrrigationRecordColumns.WATER_QUALITY_LISTING);
      case INFRASTRUCTURE -> listing(records.infrastructure().findByFarmIdOrderByCodeAsc(farmId).stream()
        .map(IrrigationRecordColumns::of).toList(), IrrigationRecordColumns.INFRASTRUCTURE_LISTING);
      case WATER_BALANCES -> presentBalances(records.waterBalances().findFarmBalances(farmId), sectors);
      case MAINTENANCE -> listing(records.maintenance().findFarmMaintenance(farmId).stream()
        .map(IrrigationRecordColumns::of).toList(), IrrigationRecordColumns.MAINTENANCE_LISTING);
      case SENSOR_CHECKS -> listing(records.sensorChecks().findFarmChecks(farmId).stream()
        .map(IrrigationRecordColumns::of).toList(), IrrigationRecordColumns.SENSOR_CHECK_LISTING);
    };
  }

  @Transactional public Map<String,Object> createRecurringSchedule(RecurringSchedule request) {
    var sector=sector(request.sectorId(),true,false); long farmId=access.blockFarm(sector.getBlockId()); validateRecurringDates(request.startDate(),request.endDate()); validateAssignee(farmId,request.assigneeId());
    var schedule=new IrrigationRecurringSchedule();
    schedule.setSectorId(request.sectorId()); schedule.setStartDate(request.startDate()); schedule.setEndDate(request.endDate()); schedule.setScheduledTime(request.scheduledTime());
    schedule.setRecurrenceUnit(request.recurrenceUnit().name()); schedule.setRecurrenceInterval(request.recurrenceInterval()); schedule.setDurationMinutes(request.durationMinutes()); schedule.setVolumeM3(request.volumeM3());
    schedule.setAssigneeId(request.assigneeId()); schedule.setJustification(request.justification().trim()); schedule.setInstructions(request.instructions().trim()); schedule.setCreatedBy(access.userId());
    var current=records.recurringSchedules().insertAndReload(schedule); long id=current.getId(); history(id,"CREATED",encode(request),access.userId());
    if (!request.endDate().isBefore(FarmBusinessDate.today())) generateLocked(current,FarmBusinessDate.today(),FarmBusinessDate.today().plusDays(30),access.userId());
    return presentRecurringSchedule(requireRecurringSchedule(id));
  }
  @Transactional public Map<String,Object> updateRecurringSchedule(long id,RecurringScheduleUpdate request) {
    var current=recurringSchedule(id,true,true); if ("CANCELED".equals(current.getStatus())) throw bad("La recurrencia está anulada");
    var target=sector(request.sectorId(),true,false); long currentFarm=scheduleFarm(current); if (access.blockFarm(target.getBlockId())!=currentFarm) throw bad("El sector no pertenece a la finca");
    validateRecurringDates(request.startDate(),request.endDate()); validateAssignee(currentFarm,request.assigneeId()); requireVersion(current.getVersion(),request.version(),"La recurrencia cambió; actualiza la vista");
    int changed=records.recurringSchedules().updateDefinition(id,request.version(),request.sectorId(),request.startDate(),request.endDate(),request.scheduledTime(),request.recurrenceUnit().name(),request.recurrenceInterval(),request.durationMinutes(),request.volumeM3(),request.assigneeId(),request.justification().trim(),request.instructions().trim());
    if (changed==0) throw conflict("La recurrencia cambió; actualiza la vista"); history(id,"UPDATED",encode(request),access.userId()); return presentRecurringSchedule(requireRecurringSchedule(id));
  }
  @Transactional public Map<String,Object> generateRecurringSchedule(long id,LocalDate from,LocalDate until) {
    var current=recurringSchedule(id,true,true); LocalDate start=from==null?FarmBusinessDate.today():from; LocalDate end=until==null?start.plusDays(30):until; int created=generateLocked(current,start,end,access.userId());
    var result=presentRecurringSchedule(requireRecurringSchedule(id)); result.put("generatedNow",created); return result;
  }
  @Transactional public Map<String,Object> changeRecurringScheduleStatus(long id,String status,RecurringScheduleAction request) {
    var current=recurringSchedule(id,true,true); requireVersion(current.getVersion(),request.version(),"La recurrencia cambió; actualiza la vista"); String previous=Objects.toString(current.getStatus());
    if ("CANCELED".equals(previous) || previous.equals(status)) throw bad("El estado de la recurrencia no permite ese cambio");
    if ("CANCELED".equals(status) && (request.reason()==null || request.reason().isBlank())) throw bad("Documenta el motivo de anulación");
    String reason="CANCELED".equals(status)?request.reason().trim():null; int changed=records.recurringSchedules().updateStatus(id,request.version(),status,reason,"CANCELED".equals(status)?Instant.now():null);
    if (changed==0) throw conflict("La recurrencia cambió; actualiza la vista"); history(id,"PAUSED".equals(status)?"PAUSED":"ACTIVE".equals(status)?"RESUMED":"CANCELED",encode(request),access.userId()); return presentRecurringSchedule(requireRecurringSchedule(id));
  }
  public List<Map<String,Object>> previewRecurringSchedule(long id,LocalDate from,LocalDate until) {
    var current=recurringSchedule(id,false,false); LocalDate start=from==null?FarmBusinessDate.today():from; LocalDate end=until==null?start.plusDays(30):until; validateRecurringWindow(start,end); return preview(current,start,end);
  }
  public List<Map<String,Object>> recurringScheduleHistory(long id) {
    recurringSchedule(id,false,false);
    return listing(records.scheduleHistory().findByScheduleIdOrderByCreatedAtDescIdDesc(id).stream().map(IrrigationRecordColumns::of).toList(),IrrigationRecordColumns.SCHEDULE_HISTORY_LISTING);
  }
  public List<Long> activeRecurringScheduleIds() { return records.recurringSchedules().findActiveIds(FarmBusinessDate.today()); }
  @Transactional public void generateRecurringAutomatically(long id,LocalDate from,LocalDate until) {
    var current=records.recurringSchedules().lockById(id).orElseThrow(this::notFound); if ("ACTIVE".equals(current.getStatus())) generateLocked(current,from,until,current.getCreatedBy());
  }

  private IrrigationWaterSource waterSource(long id) { return records.waterSources().findById(id).orElseThrow(this::notFound); }
  private IrrigationInfrastructure infrastructure(long id) { return records.infrastructure().findById(id).orElseThrow(this::notFound); }
  @Transactional public Map<String,Object> createWaterSource(WaterSource request) {
    access.require(request.farmId(),true);
    var source=new IrrigationWaterSource();
    source.setFarmId(request.farmId()); source.setName(request.name().trim()); source.setSourceType(request.sourceType().name()); source.setLatitude(request.latitude());
    source.setLongitude(request.longitude()); source.setCapacityM3(request.capacityM3()); source.setNotes(request.notes()); source.setCreatedBy(access.userId());
    return IrrigationRecordColumns.of(records.waterSources().insertAndReload(source));
  }
  @Transactional public Map<String,Object> updateWaterSource(long id,WaterSourceUpdate request) {
    var current=waterSource(id); access.require(current.getFarmId(),true);
    requireVersion(current.getVersion(),request.version(),"La fuente de agua cambió; actualiza la vista");
    int changed=records.waterSources().updateSource(id,request.version(),
      request.name().trim(),request.sourceType().name(),request.latitude(),request.longitude(),request.capacityM3(),request.active(),request.notes());
    if (changed==0) throw conflict("La fuente de agua cambió; actualiza la vista");
    return IrrigationRecordColumns.of(waterSource(id));
  }
  @Transactional public Map<String,Object> addWaterQuality(long sourceId,WaterQuality request) {
    var source=waterSource(sourceId); access.require(source.getFarmId(),true);
    var quality=new IrrigationWaterQuality();
    quality.setSourceId(sourceId); quality.setSampledOn(request.sampledOn()); quality.setPh(request.ph()); quality.setConductivityDsM(request.conductivityDsM()); quality.setSalinityPpm(request.salinityPpm());
    quality.setSuspendedSolidsMgL(request.suspendedSolidsMgL()); quality.setLaboratoryReference(request.laboratoryReference()); quality.setNotes(request.notes()); quality.setCreatedBy(access.userId());
    return IrrigationRecordColumns.of(records.waterQuality().insertAndReload(quality));
  }
  @Transactional public Map<String,Object> updateWaterQuality(long id,WaterQualityUpdate request) {
    var current=records.waterQuality().findById(id).orElseThrow(this::notFound); var currentSource=waterSource(current.getSourceId());
    access.require(currentSource.getFarmId(),true);
    var source=waterSource(request.sourceId());
    if (source.getFarmId().longValue()!=currentSource.getFarmId()) throw bad("La fuente no pertenece a la finca");
    requireVersion(current.getVersion(),request.version(),"El análisis de calidad cambió; actualiza la vista");
    int changed=records.waterQuality().updateQuality(id,request.version(),
      request.sourceId(),request.sampledOn(),request.ph(),request.conductivityDsM(),request.salinityPpm(),request.suspendedSolidsMgL(),request.laboratoryReference(),request.notes());
    if (changed==0) throw conflict("El análisis de calidad cambió; actualiza la vista");
    return IrrigationRecordColumns.of(records.waterQuality().findById(id).orElseThrow(this::notFound));
  }
  @Transactional public Map<String,Object> createInfrastructure(Infrastructure request) {
    access.require(request.farmId(),true);
    if (request.blockId()!=null && !Objects.equals(access.blockFarm(request.blockId()),request.farmId())) throw bad("El bloque no pertenece a la finca");
    if (request.sourceId()!=null && waterSource(request.sourceId()).getFarmId().longValue()!=request.farmId()) throw bad("La fuente no pertenece a la finca");
    var asset=new IrrigationInfrastructure();
    asset.setFarmId(request.farmId()); asset.setBlockId(request.blockId()); asset.setSourceId(request.sourceId()); asset.setAssetType(request.assetType().name()); asset.setCode(request.code().trim());
    asset.setLatitude(request.latitude()); asset.setLongitude(request.longitude()); asset.setStatus(request.status().name()); asset.setNotes(request.notes()); asset.setCreatedBy(access.userId());
    return IrrigationRecordColumns.of(rejectDuplicate(DUPLICATE_ASSET, () -> records.infrastructure().insertAndReload(asset)));
  }
  @Transactional public Map<String,Object> updateInfrastructure(long id,InfrastructureUpdate request) {
    var current=infrastructure(id); long farmId=current.getFarmId(); access.require(farmId,true);
    if (request.blockId()!=null && access.blockFarm(request.blockId())!=farmId) throw bad("El bloque no pertenece a la finca");
    if (request.sourceId()!=null && waterSource(request.sourceId()).getFarmId()!=farmId) throw bad("La fuente no pertenece a la finca");
    if (records.infrastructure().existsByFarmIdAndCodeAndIdNot(farmId,request.code().trim(),id)) throw conflict(DUPLICATE_ASSET);
    requireVersion(current.getVersion(),request.version(),"La infraestructura cambió; actualiza la vista");
    int changed=rejectDuplicate(DUPLICATE_ASSET, () -> records.infrastructure().updateInfrastructure(id,request.version(),
      request.blockId(),request.sourceId(),request.assetType().name(),request.code().trim(),request.latitude(),request.longitude(),request.status().name(),request.notes()));
    if (changed==0) throw conflict("La infraestructura cambió; actualiza la vista");
    return IrrigationRecordColumns.of(infrastructure(id));
  }
  @Transactional public Map<String,Object> addBalance(WaterBalance request) {
    var sector=sector(request.sectorId(),true,false);
    BigDecimal deficitMm = resolveDeficitMm(sector, request.deficitMm(), request.requiredVolumeM3(), request.appliedVolumeM3());
    var balance=new IrrigationWaterBalance();
    balance.setSectorId(request.sectorId()); balance.setBalanceDate(request.balanceDate()); balance.setRainfallMm(request.rainfallMm()); balance.setEt0Mm(request.et0Mm()); balance.setCropCoefficient(request.cropCoefficient());
    balance.setRootDepthCm(request.rootDepthCm()); balance.setAvailableWaterMm(request.availableWaterMm()); balance.setRequiredVolumeM3(request.requiredVolumeM3()); balance.setAppliedVolumeM3(request.appliedVolumeM3());
    balance.setDeficitMm(deficitMm); balance.setNotes(request.notes()); balance.setCreatedBy(access.userId());
    return IrrigationRecordColumns.of(rejectDuplicate(DUPLICATE_BALANCE, () -> records.waterBalances().insertAndReload(balance)));
  }
  @Transactional public Map<String,Object> updateBalance(long id,WaterBalanceUpdate request) {
    var current=records.waterBalances().findById(id).orElseThrow(this::notFound); var currentSector=sector(current.getSectorId(),true,false);
    var targetSector=sector(request.sectorId(),true,false);
    if (!Objects.equals(access.blockFarm(currentSector.getBlockId()),access.blockFarm(targetSector.getBlockId()))) throw bad("El sector no pertenece a la finca");
    if (records.waterBalances().existsBySectorIdAndBalanceDateAndIdNot(request.sectorId(),request.balanceDate(),id)) throw conflict(DUPLICATE_BALANCE);
    requireVersion(current.getVersion(),request.version(),"El balance hídrico cambió; actualiza la vista");
    BigDecimal deficitMm = resolveDeficitMm(targetSector, request.deficitMm(), request.requiredVolumeM3(), request.appliedVolumeM3());
    int changed=rejectDuplicate(DUPLICATE_BALANCE, () -> records.waterBalances().updateBalance(id,request.version(),
      request.sectorId(),request.balanceDate(),request.rainfallMm(),request.et0Mm(),request.cropCoefficient(),request.rootDepthCm(),request.availableWaterMm(),request.requiredVolumeM3(),request.appliedVolumeM3(),deficitMm,request.notes()));
    if (changed==0) throw conflict("El balance hídrico cambió; actualiza la vista");
    return IrrigationRecordColumns.of(records.waterBalances().findById(id).orElseThrow(this::notFound));
  }
  private List<Map<String,Object>> presentBalances(List<IrrigationWaterBalance> balances, List<IrrigationSector> sectors) {
    var areaBySector = new HashMap<Long, BigDecimal>();
    for (var sector : sectors) {
      areaBySector.put(sector.getId(), decimal(decode(sector.getDetails()).get("areaHa")));
    }
    return balances.stream().map(balance -> {
      var row = IrrigationRecordColumns.listing(IrrigationRecordColumns.of(balance), IrrigationRecordColumns.WATER_BALANCE_LISTING);
      row.put("deficitNeedsReview", looksLikeVolume(balance, areaBySector.get(balance.getSectorId())));
      return row;
    }).toList();
  }
  // Older versions stored the difference in m³ as millimetres. The stored value stays as it is, because a person
  // may also have entered that same number as a depth.
  private static boolean looksLikeVolume(IrrigationWaterBalance balance, BigDecimal areaHa) {
    if (balance.getDeficitMm() == null || balance.getRequiredVolumeM3() == null || balance.getAppliedVolumeM3() == null) {
      return false;
    }
    BigDecimal differenceM3 = balance.getRequiredVolumeM3().subtract(balance.getAppliedVolumeM3()).setScale(3, RoundingMode.HALF_UP);
    boolean unitsCoincide = areaHa.multiply(BigDecimal.TEN).compareTo(BigDecimal.ONE) == 0;
    return differenceM3.signum() != 0 && !unitsCoincide && balance.getDeficitMm().compareTo(differenceM3) == 0;
  }
  private BigDecimal resolveDeficitMm(IrrigationSector sector, BigDecimal deficitMm,
                                      BigDecimal requiredVolumeM3, BigDecimal appliedVolumeM3) {
    if (deficitMm != null || requiredVolumeM3 == null || appliedVolumeM3 == null) {
      return deficitMm;
    }
    BigDecimal areaHa = decimal(decode(sector.getDetails()).get("areaHa"));
    // One millimetre spread over a hectare equals ten cubic metres.
    BigDecimal volumePerMm = areaHa.multiply(BigDecimal.TEN);
    BigDecimal calculatedMm = requiredVolumeM3.subtract(appliedVolumeM3).divide(volumePerMm, 3, RoundingMode.HALF_UP);
    if (calculatedMm.precision() > 12) {
      throw bad("El déficit calculado supera la capacidad del balance; revisa los volúmenes y el área del sector");
    }
    return calculatedMm;
  }
  private long sectorFarm(long sectorId) {
    return access.blockFarm(records.sectors().findBlockId(sectorId).orElseThrow(this::notFound));
  }
  private void validateMaintenanceDates(LocalDate scheduledOn, LocalDate completedOn) {
    if (scheduledOn.getYear() > 9999) {
      throw bad("La fecha programada está fuera de rango");
    }
    if (completedOn != null && completedOn.isBefore(scheduledOn)) {
      throw bad("La fecha de finalización no puede ser anterior a la programada");
    }
  }
  @Transactional public Map<String,Object> addMaintenance(Maintenance request) {
    if ((request.sectorId()==null)==(request.infrastructureId()==null)) throw bad("Selecciona un sector o una infraestructura");
    long farmId;
    if (request.sectorId()!=null) farmId=sectorFarm(request.sectorId());
    else farmId=infrastructure(request.infrastructureId()).getFarmId();
    access.require(farmId,true);
    validateMaintenanceDates(request.scheduledOn(), request.completedOn());
    var maintenance=new IrrigationMaintenance();
    maintenance.setSectorId(request.sectorId()); maintenance.setInfrastructureId(request.infrastructureId()); maintenance.setMaintenanceType(request.maintenanceType().name()); maintenance.setScheduledOn(request.scheduledOn());
    maintenance.setCompletedOn(request.completedOn()); maintenance.setStatus(request.status().name()); maintenance.setPressureKpa(request.pressureKpa()); maintenance.setFlowM3h(request.flowM3h());
    maintenance.setNotes(request.notes()); maintenance.setCreatedBy(access.userId());
    return IrrigationRecordColumns.of(records.maintenance().insertAndReload(maintenance));
  }
  @Transactional public Map<String,Object> updateMaintenance(long id,MaintenanceUpdate request) {
    if ((request.sectorId()==null)==(request.infrastructureId()==null)) throw bad("Selecciona un sector o una infraestructura");
    var current=records.maintenance().findById(id).orElseThrow(this::notFound); long currentFarm;
    if (current.getSectorId()!=null) currentFarm=sectorFarm(current.getSectorId());
    else currentFarm=infrastructure(current.getInfrastructureId()).getFarmId();
    access.require(currentFarm,true);
    if (request.sectorId()!=null) {
      var targetSector=sector(request.sectorId(),true,false);
      if (access.blockFarm(targetSector.getBlockId())!=currentFarm) throw bad("El sector no pertenece a la finca");
    } else if (infrastructure(request.infrastructureId()).getFarmId()!=currentFarm) throw bad("La infraestructura no pertenece a la finca");
    validateMaintenanceDates(request.scheduledOn(), request.completedOn());
    requireVersion(current.getVersion(),request.version(),"El mantenimiento cambió; actualiza la vista");
    int changed=records.maintenance().updateMaintenance(id,request.version(),
      request.sectorId(),request.infrastructureId(),request.maintenanceType().name(),request.scheduledOn(),request.completedOn(),request.status().name(),request.pressureKpa(),request.flowM3h(),request.notes());
    if (changed==0) throw conflict("El mantenimiento cambió; actualiza la vista");
    return IrrigationRecordColumns.of(records.maintenance().findById(id).orElseThrow(this::notFound));
  }
  private IrrigationSectorRepository.SensorDeviceScope sensorDevice(long id) {
    return records.sectors().findSensorDevice(id).orElseThrow(this::notFound);
  }
  @Transactional public Map<String,Object> addSensorCheck(SensorCheck request) {
    var sector=sector(request.sectorId(),true,false);
    var sensor=sensorDevice(request.sensorDeviceId());
    if (!request.sensorDeviceId().equals(sector.getSensorDeviceId()) || sensor.farmId().longValue()!=access.blockFarm(sector.getBlockId())) throw bad("El sensor no está asociado al sector y finca");
    var check=new IrrigationSensorCheck();
    check.setSectorId(request.sectorId()); check.setSensorDeviceId(request.sensorDeviceId()); check.setCheckedOn(request.checkedOn()); check.setCalibrationStatus(request.calibrationStatus().name());
    check.setReferenceValue(request.referenceValue()); check.setObservedValue(request.observedValue()); check.setTechnician(request.technician()); check.setNotes(request.notes()); check.setCreatedBy(access.userId());
    return IrrigationRecordColumns.of(records.sensorChecks().insertAndReload(check));
  }
  @Transactional public Map<String,Object> updateSensorCheck(long id,SensorCheckUpdate request) {
    var current=records.sensorChecks().findById(id).orElseThrow(this::notFound); var currentSector=sector(current.getSectorId(),true,false);
    var targetSector=sector(request.sectorId(),true,false); var sensor=sensorDevice(request.sensorDeviceId());
    if (!Objects.equals(access.blockFarm(currentSector.getBlockId()),access.blockFarm(targetSector.getBlockId()))) throw bad("El sector no pertenece a la finca");
    if (!request.sensorDeviceId().equals(targetSector.getSensorDeviceId()) || sensor.farmId().longValue()!=access.blockFarm(targetSector.getBlockId())) throw bad("El sensor no está asociado al sector y finca");
    requireVersion(current.getVersion(),request.version(),"La verificación del sensor cambió; actualiza la vista");
    int changed=records.sensorChecks().updateCheck(id,request.version(),
      request.sectorId(),request.sensorDeviceId(),request.checkedOn(),request.calibrationStatus().name(),request.referenceValue(),request.observedValue(),request.technician(),request.notes());
    if (changed==0) throw conflict("La verificación del sensor cambió; actualiza la vista");
    return IrrigationRecordColumns.of(records.sensorChecks().findById(id).orElseThrow(this::notFound));
  }
  private void bounds(MoistureUnit unit,BigDecimal lower,BigDecimal upper) {
    if ((lower==null)!=(upper==null) || (lower!=null && (lower.compareTo(upper)>=0 || (unit!=MoistureUnit.KPA && upper.compareTo(BigDecimal.valueOf(100))>0)))) throw bad("Define ambos límites en orden creciente y en la unidad del sector");
  }
  @Transactional public Map<String,Object> createSector(Sector request) {
    long farmId=access.blockFarm(request.blockId()); access.require(farmId,true); bounds(request.unit(),request.lowerBound(),request.upperBound());
    Double blockArea=records.sectors().findBlockAreaHa(request.blockId());
    var area=blockArea==null ? null : new BigDecimal(blockArea.toString());
    if (area!=null && request.areaHa().compareTo(area)>0) throw bad("El área del sector supera el bloque");
    if (request.sensorDeviceId()!=null) {
      var device=sensorDevice(request.sensorDeviceId());
      if (device.farmId()!=farmId || device.blockId()==null || device.blockId().longValue()!=request.blockId() || !Boolean.TRUE.equals(device.active())) throw bad("El sensor debe estar activo y pertenecer al bloque y finca");
      if (records.sectors().existsBySensorDeviceId(request.sensorDeviceId())) throw new ResponseStatusException(HttpStatus.CONFLICT,"El sensor ya está asociado a otro sector");
    }
    var sector=new IrrigationSector();
    sector.setBlockId(request.blockId()); sector.setSensorDeviceId(request.sensorDeviceId()); sector.setDetails(encode(request)); sector.setCreatedBy(access.userId());
    long id=records.sectors().insertAndReload(sector).getId(); return sectorStatus(sector(id,true,false));
  }
  @Transactional public Map<String,Object> thresholds(long id,Thresholds request) {
    var sector=sector(id,true,true); var config=decode(sector.getDetails());
    if (sector.getVersion().longValue()!=request.version()) throw new ResponseStatusException(HttpStatus.CONFLICT,"La configuración cambió; actualiza la vista");
    bounds(MoistureUnit.valueOf(config.get("unit").toString()),request.lowerBound(),request.upperBound());
    var revision=new IrrigationSectorRevision();
    revision.setSectorId(id); revision.setDetails(encode(config)); revision.setReason(request.technicalBasis()); revision.setCreatedBy(access.userId());
    records.sectorRevisions().save(revision);
    config.put("lowerBound",request.lowerBound()); config.put("upperBound",request.upperBound()); config.put("maxAgeHours",request.maxAgeHours()); config.put("technicalBasis",request.technicalBasis());
    // The sector row is locked, so the managed entity carries the update.
    sector.setDetails(encode(config)); sector.setVersion(sector.getVersion()+1);
    return sectorStatus(sector(id,true,false));
  }
  @Transactional public Map<String,Object> measure(Measurement request) {
    var sector=sector(request.sectorId(),false,false); var config=decode(sector.getDetails());
    if (!request.unit().name().equals(config.get("unit")) || request.depthCm()!=((Number) config.get("depthCm")).intValue()) throw bad("La unidad y profundidad deben coincidir con el sector");
    if (request.unit()!=MoistureUnit.KPA && request.value().compareTo(BigDecimal.valueOf(100))>0) throw bad("El porcentaje debe estar entre 0 y 100");
    var measurement=new IrrigationMeasurement();
    measurement.setSectorId(request.sectorId()); measurement.setRecordedAt(request.recordedAt()); measurement.setDetails(encode(request)); measurement.setCreatedBy(access.userId());
    var stored=records.measurements().insertAndReload(measurement);
    var result=present(stored.getDetails(),stored.getId(),stored.getCreatedBy(),stored.getCreatedAt()); result.put("source","MANUAL"); return result;
  }
  @Transactional public Map<String,Object> schedule(Plan request) {
    var sector=sector(request.sectorId(),true,false); long farmId=access.blockFarm(sector.getBlockId());
    if (request.scheduledOn().getYear() > 9999) {
      throw bad("La fecha programada no puede superar el año 9999.");
    }
    if (records.memberships().findRole(farmId,request.assigneeId()).isEmpty()) throw bad("El responsable debe pertenecer a la finca");
    var details=json.convertValue(request,new TypeReference<LinkedHashMap<String,Object>>() {}); details.put("sectorSnapshot",sectorStatus(sector));
    var plan=new IrrigationPlan();
    plan.setSectorId(request.sectorId()); plan.setDetails(encode(details)); plan.setScheduledOn(request.scheduledOn()); plan.setCreatedBy(access.userId());
    long id=records.plans().insertAndReload(plan).getId(); return presentPlan(plan(id,true,false));
  }
  @Transactional public Map<String,Object> task(long id) {
    var current=plan(id,true,true);
    if (!"SCHEDULED".equals(current.getStatus())) throw bad("La programación está anulada");
    if (current.getTaskId()==null) {
      var plan=json.convertValue(decode(current.getDetails()),Plan.class); var sector=sector(plan.sectorId(),true,false); var config=decode(sector.getDetails());
      var created=tasks.create(new TaskDtos.CreateRequest(access.blockFarm(sector.getBlockId()),null,sector.getBlockId(),plan.assigneeId(),"Riego #"+id+" · "+config.get("name"),TaskDtos.Activity.irrigation,plan.scheduledOn(),plan.scheduledTime(),TaskDtos.Priority.Media,
        "Programación #"+id+". Sector: "+config.get("name")+". Duración: "+plan.durationMinutes()+" min. Volumen: "+plan.volumeM3()+" m³. "+plan.instructions()+". Justificación: "+plan.justification()));
      // The plan row is locked, so the managed entity carries the link to the new task.
      current.setTaskId(Long.valueOf(created.id())); current.setVersion(current.getVersion()+1);
    }
    return presentPlan(plan(id,true,false));
  }
  @Transactional public Map<String,Object> cancel(long id,Cancel request) {
    var current=plan(id,true,true);
    if (current.getVersion().longValue()!=request.version() || !"SCHEDULED".equals(current.getStatus())) throw new ResponseStatusException(HttpStatus.CONFLICT,"La programación cambió");
    if (current.getTaskId()!=null) throw bad("Con una tarea generada, bloquéala y documenta la novedad sin borrar la programación");
    records.plans().cancelPlan(id,access.userId(),request.reason()); return presentPlan(plan(id,true,false));
  }

  @Transactional
  public PlanReschedule reschedulePlan(long planId, ReschedulePlan request) {
    var current = plan(planId, true, true);
    requireVersion(current.getVersion(), request.version(), "El turno cambió. Actualiza la programación.");
    if (!"SCHEDULED".equals(current.getStatus()) || records.executions().existsByPlanId(planId)) {
      throw conflict("Solo se puede reprogramar un turno vigente sin ejecuciones.");
    }
    var details = decode(current.getDetails());
    LocalDate previousDate = localDate(details.get("scheduledOn"));
    LocalTime previousTime = localTime(details.get("scheduledTime"));
    var newTurn = LocalDateTime.of(request.scheduledOn(), request.scheduledTime());
    if (newTurn.getYear() > 9999 || !newTurn.isAfter(FarmBusinessDate.now())) {
      throw bad("Selecciona una fecha y hora futuras en la hora de Colombia.");
    }
    if (previousDate.equals(request.scheduledOn()) && previousTime.equals(request.scheduledTime())) {
      throw bad("La nueva fecha u hora debe diferir de la programación vigente.");
    }
    if (request.scheduledTime().getNano() % 1000 != 0) {
      throw bad("La hora admite hasta seis decimales de segundo.");
    }
    if (current.getTaskId() != null
      && records.tasks().rescheduleOpenTask(current.getTaskId(), request.scheduledOn(), request.scheduledTime().toString()) != 1) {
      throw conflict("La tarea debe estar pendiente, en progreso o bloqueada para reprogramar el turno.");
    }
    details.put("scheduledOn", request.scheduledOn());
    details.put("scheduledTime", request.scheduledTime());
    // occurrence_on keeps identifying the generated turn when the recurring schedule runs again.
    current.setDetails(encode(details));
    current.setScheduledOn(request.scheduledOn());
    current.setVersion(current.getVersion() + 1);
    var change = new IrrigationPlanReschedule();
    change.setPlanId(planId);
    change.setPreviousScheduledOn(previousDate);
    change.setPreviousScheduledTime(previousTime);
    change.setScheduledOn(request.scheduledOn());
    change.setScheduledTime(request.scheduledTime());
    change.setReason(request.reason().strip());
    change.setChangedBy(access.userId());
    return records.reschedules().findChange(records.reschedules().saveAndFlush(change).getId());
  }

  @Transactional(readOnly = true)
  public List<PlanReschedule> listPlanReschedules(long planId) {
    plan(planId, false, false);
    return records.reschedules().findChanges(planId);
  }
  public static BigDecimal duration(Execution request) {
    return BigDecimal.valueOf(Duration.between(request.startedAt(),request.endedAt()).toMillis()).divide(BigDecimal.valueOf(60000),6,RoundingMode.HALF_UP).subtract(request.interruptionMinutes());
  }
  public static BigDecimal volume(Execution request) {
    return (request.volumeMode()==VolumeMode.METER ? request.meterEnd().subtract(request.meterStart()).divide(request.meterUnit()==VolumeUnit.L?BigDecimal.valueOf(1000):BigDecimal.ONE,6,RoundingMode.HALF_UP) : request.flowM3h().multiply(duration(request)).divide(BigDecimal.valueOf(60),6,RoundingMode.HALF_UP));
  }
  @Transactional public Map<String,Object> execute(long id,Execution request) {
    var current=plan(id,false,true); var sector=sector(current.getSectorId(),false,true);
    if (!"SCHEDULED".equals(current.getStatus()) || current.getTaskId()==null) throw bad("Genera una tarea desde una programación vigente");
    var planned=json.convertValue(decode(current.getDetails()),Plan.class);
    var task=records.tasks().lockAssignment(current.getTaskId()).orElseThrow(this::notFound);
    if (task.assigneeId().longValue()!=access.userId()) access.require(access.blockFarm(sector.getBlockId()),true);
    if (!Set.of("pending","progress").contains(task.status())) throw bad("La tarea debe estar pendiente o en progreso");
    if (!request.endedAt().isAfter(request.startedAt()) || Duration.between(request.startedAt(),request.endedAt()).compareTo(Duration.ofDays(30))>0 || duration(request).signum()<=0) throw bad("Revisa inicio, fin e interrupciones; cada ejecución admite un máximo de 30 días");
    if (request.volumeMode()==VolumeMode.METER) {
      if (request.meterStart()==null || request.meterEnd()==null || request.meterUnit()==null || request.flowM3h()!=null || request.meterEnd().compareTo(request.meterStart())<0) throw bad("El contador requiere unidad y lecturas crecientes, sin caudal estimado");
    } else if (request.flowM3h()==null || request.meterStart()!=null || request.meterEnd()!=null || request.meterUnit()!=null) throw bad("La estimación requiere caudal y no debe incluir lecturas de contador");
    BigDecimal volume=volume(request); if (volume.compareTo(BigDecimal.valueOf(1000000000))>0) throw bad("Volumen fuera de rango");
    if (records.executions().countOverlapping(planned.sectorId(),request.startedAt(),request.endedAt())>0) throw bad("Ya existe una ejecución en ese intervalo para el sector");
    var summary=presentPlan(current);
    if ((decimal(summary.get("actualVolumeM3")).add(volume).compareTo(planned.volumeM3())>0 || decimal(summary.get("actualDurationMinutes")).add(duration(request)).compareTo(planned.durationMinutes())>0) && (request.varianceReason()==null || request.varianceReason().isBlank())) throw bad("Documenta la razón de superar el volumen o duración programados");
    var event=new FieldEvent();
    event.setEventType(EventType.IRRIGATION_EVENT); event.setOccurredAt(request.startedAt()); event.setCreatedByUserId(access.userId()); event.setBlock(records.blocks().getReferenceById(sector.getBlockId()));
    event.setNotes("Riego #"+id+" · "+volume+" m³ · "+request.volumeMode()+" · "+Objects.toString(request.notes(),""));
    long eventId=records.events().save(event).getId();
    var execution=new IrrigationExecution();
    execution.setPlanId(id); execution.setEventId(eventId); execution.setStartedAt(request.startedAt()); execution.setEndedAt(request.endedAt()); execution.setVolumeM3(volume);
    execution.setDurationMinutes(duration(request)); execution.setVolumeMode(request.volumeMode().name()); execution.setDetails(encode(request)); execution.setCreatedBy(access.userId());
    var stored=records.executions().insertAndReload(execution);
    records.tasks().startPendingTask(current.getTaskId()); return presentExecution(stored);
  }
}
