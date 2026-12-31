package com.yourco.agro;

import com.yourco.agro.auth.*;
import com.yourco.agro.events.service.EventService;
import org.springframework.web.server.ResponseStatusException;
import com.yourco.agro.farm.FarmBusinessDate;
import com.yourco.agro.irrigation.IrrigationHistoryService;
import com.yourco.agro.irrigation.IrrigationSection;
import com.yourco.agro.irrigation.IrrigationService;
import com.yourco.agro.irrigation.IrrigationDtos.*;
import com.yourco.agro.analytics.AnalyticsService;
import com.yourco.agro.persistence.JpaSql;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest @Transactional
class IrrigationPostgresTest {
  @Autowired IrrigationService service; @Autowired AnalyticsService analytics;
  @Autowired IrrigationHistoryService history;
  @Autowired UserService users; @Autowired JpaSql queries; @Autowired EventService events;

  @Test void reschedulingOneRecurringTurnMovesItsTaskAndPreservesTheOriginalOccurrence() {
    var user = users.register(new AuthDtos.RegisterRequest("Supervisor de riego", "turno-" + UUID.randomUUID() + "@test.local", "Password123!"));
    SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, List.of()));
    try {
      long farmId = queries.insert("INSERT INTO farm(name) VALUES ('Turnos de riego')");
      queries.execute("INSERT INTO farm_membership VALUES (?,?,'SUPERVISOR')", farmId, user.id());
      long fieldId = queries.insert("""
        INSERT INTO field(farm_id,name,geom)
        VALUES (?,'Campo QA',ST_GeomFromText('POLYGON((-75 4,-74.9 4,-74.9 4.1,-75 4.1,-75 4))',4326))
        """, farmId);
      long blockId = queries.insert("INSERT INTO block(field_id,code,geom,area_ha) SELECT id,'TUR',geom,2 FROM field WHERE id=?", fieldId);
      var sector = service.createSector(new Sector(blockId, "Sector sur", BigDecimal.ONE, "Goteo", "Reservorio", null,
        MoistureUnit.KPA, 20, null, null, null, 24, "Turnos de prueba"));
      long sectorId = ((Number) sector.get("id")).longValue();
      LocalDate originalDate = FarmBusinessDate.today().minusDays(1);
      LocalDate otherDate = originalDate.plusDays(1);
      LocalTime plannedTime = LocalTime.of(6, 0);
      var schedule = service.createRecurringSchedule(new RecurringSchedule(sectorId, originalDate, otherDate,
        plannedTime, RecurrenceUnit.DAILY, 1, BigDecimal.TEN, BigDecimal.ONE, user.id(), "Revisión de humedad", "Medir caudal"));
      long scheduleId = ((Number) schedule.get("id")).longValue();
      service.generateRecurringSchedule(scheduleId, originalDate, otherDate);
      var turn = queries.row("SELECT id,task_id,version FROM irrigation_plan WHERE recurring_schedule_id=? AND occurrence_on=?",
        scheduleId, originalDate);
      long planId = ((Number) turn.get("id")).longValue();
      long taskId = ((Number) turn.get("task_id")).longValue();
      long planVersion = ((Number) turn.get("version")).longValue();
      queries.execute("UPDATE farm_task SET status='progress' WHERE id=?", taskId);
      LocalDate newDate = otherDate.plusDays(2);
      LocalTime newTime = LocalTime.of(9, 15);
      String reason = "Lluvia durante el turno del sector sur";
      assertThat(plannedTurns(farmId, originalDate)).isEqualTo(1);
      assertThat(plannedTurns(farmId, newDate)).isZero();
      service.reschedulePlan(planId, new ReschedulePlan(newDate, newTime, reason, planVersion));
      service.generateRecurringSchedule(scheduleId, originalDate, otherDate);

      assertThat(queries.value("SELECT COUNT(*) FROM irrigation_plan WHERE recurring_schedule_id=?", Long.class, scheduleId)).isEqualTo(2);
      assertThat(queries.value("SELECT occurrence_on FROM irrigation_plan WHERE id=? AND task_id=?", LocalDate.class, planId, taskId))
        .isEqualTo(originalDate);
      assertThat(plannedTurns(farmId, originalDate)).isZero();
      assertThat(plannedTurns(farmId, otherDate)).isEqualTo(1);
      assertThat(plannedTurns(farmId, newDate)).isEqualTo(1);
      assertThat(queries.value("SELECT scheduled_date FROM farm_task WHERE id=?", LocalDate.class, taskId)).isEqualTo(newDate);
      assertThat(queries.value("SELECT scheduled_time FROM farm_task WHERE id=?", LocalTime.class, taskId)).isEqualTo(newTime);
      assertThat(queries.value("SELECT status FROM farm_task WHERE id=?", String.class, taskId)).isEqualTo("progress");
      assertThat(queries.value("""
        SELECT t.scheduled_date FROM farm_task t JOIN irrigation_plan p ON p.task_id=t.id
        WHERE p.recurring_schedule_id=? AND p.occurrence_on=?
        """, LocalDate.class, scheduleId, otherDate)).isEqualTo(otherDate);
      assertThat(service.listPlanReschedules(planId)).singleElement().satisfies(change -> {
        assertThat(change.previousScheduledOn()).isEqualTo(originalDate);
        assertThat(change.scheduledOn()).isEqualTo(newDate);
        assertThat(change.reason()).isEqualTo(reason);
        assertThat(change.changedBy()).isEqualTo(user.id());
      });
    } finally {
      SecurityContextHolder.clearContext();
    }
  }

  private long plannedTurns(long farmId, LocalDate date) {
    var summary = (Map<?,?>) analytics.waterUsage(farmId, date, date).get("summary");
    return ((Number) summary.get("plannedPlanCount")).longValue();
  }

  @Test void reschedulingKeepsMicrosecondsInTheTaskAndTheChangeHistory() {
    var user = users.register(new AuthDtos.RegisterRequest("Turno preciso", "precision-" + UUID.randomUUID() + "@test.local", "Password123!"));
    SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, List.of()));
    try {
      long farmId = queries.insert("INSERT INTO farm(name) VALUES ('Turnos precisos')");
      queries.execute("INSERT INTO farm_membership VALUES (?,?,'SUPERVISOR')", farmId, user.id());
      long fieldId = queries.insert("""
        INSERT INTO field(farm_id,name,geom)
        VALUES (?,'Campo QA',ST_GeomFromText('POLYGON((-75 4,-74.9 4,-74.9 4.1,-75 4.1,-75 4))',4326))
        """, farmId);
      long blockId = queries.insert("INSERT INTO block(field_id,code,geom,area_ha) SELECT id,'MIC',geom,2 FROM field WHERE id=?", fieldId);
      var sector = service.createSector(new Sector(blockId, "Sector preciso", BigDecimal.ONE, "Goteo", "Reservorio", null,
        MoistureUnit.KPA, 20, null, null, null, 24, "Turnos de prueba"));
      long sectorId = ((Number) sector.get("id")).longValue();
      var plan = service.schedule(new Plan(sectorId, FarmBusinessDate.today(), LocalTime.of(6, 0), BigDecimal.TEN, BigDecimal.ONE,
        user.id(), "Revisión de humedad", "Medir caudal"));
      long planId = ((Number) plan.get("id")).longValue();
      service.task(planId);
      long taskId = queries.value("SELECT task_id FROM irrigation_plan WHERE id=?", Long.class, planId);
      LocalTime preciseTime = LocalTime.of(9, 15, 30, 123_456_000);

      var change = service.reschedulePlan(planId, new ReschedulePlan(FarmBusinessDate.today().plusDays(3), preciseTime, "Lluvia", 1L));

      assertThat(change.scheduledTime()).isEqualTo(preciseTime);
      assertThat(change.previousScheduledTime()).isEqualTo(LocalTime.of(6, 0));
      assertThat(queries.value("SELECT CAST(scheduled_time AS VARCHAR) FROM irrigation_plan_reschedule WHERE id=?", String.class, change.id()))
        .isEqualTo("09:15:30.123456");
      assertThat(queries.value("SELECT CAST(scheduled_time AS VARCHAR) FROM farm_task WHERE id=?", String.class, taskId))
        .isEqualTo("09:15:30.123456");
      assertThat(service.listPlanReschedules(planId)).singleElement()
        .satisfies(saved -> assertThat(saved.scheduledTime()).isEqualTo(preciseTime));
    } finally {
      SecurityContextHolder.clearContext();
    }
  }

  @Test void waterUsageExcludesReadingsFromTheFailedCalibrationPeriod() {
    var user = users.register(new AuthDtos.RegisterRequest("Sensor QA", "sensor-" + UUID.randomUUID() + "@test.local", "Password123!"));
    SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, List.of()));
    try {
      long farmId = queries.insert("INSERT INTO farm(name) VALUES ('Calibración de riego')");
      queries.execute("INSERT INTO farm_membership VALUES (?,?,'ADMIN')", farmId, user.id());
      long fieldId = queries.insert("""
        INSERT INTO field(farm_id,name,geom)
        VALUES (?,'Campo QA',ST_GeomFromText('POLYGON((-75 4,-74.9 4,-74.9 4.1,-75 4.1,-75 4))',4326))
        """, farmId);
      long blockId = queries.insert("INSERT INTO block(field_id,code,geom,area_ha) SELECT id,'CAL',geom,2 FROM field WHERE id=?", fieldId);
      long deviceId = queries.insert("INSERT INTO sensor_device(farm_id,block_id,name,device_key) VALUES (?,?,'Sensor QA',?)",
        farmId, blockId, UUID.randomUUID().toString());
      var sector = service.createSector(new Sector(blockId, "Sector QA", BigDecimal.ONE, "Goteo", "Reservorio", null,
        MoistureUnit.VWC_PERCENT, 20, deviceId, null, null, 24, "Prueba de calibración"));
      long sectorId = ((Number) sector.get("id")).longValue();
      queries.execute("UPDATE irrigation_sector SET created_at=? WHERE id=?", Instant.parse("2025-01-01T00:00:00Z"), sectorId);

      LocalDate failedOn = LocalDate.of(2025, 1, 3);
      service.addSensorCheck(new SensorCheck(sectorId, deviceId, failedOn, CalibrationStatus.FAILED, null, null, "QA", null));
      service.addSensorCheck(new SensorCheck(sectorId, deviceId, failedOn.plusDays(1), CalibrationStatus.VALID, null, null, "QA", null));
      queries.execute("""
        INSERT INTO sensor_reading(device_id,recorded_at,soil_moisture) VALUES
          (?, '2025-01-02T23:59:59Z', 10), (?, '2025-01-03T00:00:00Z', 90), (?, '2025-01-04T00:00:00Z', 30)
        """, deviceId, deviceId, deviceId);
      service.measure(new Measurement(sectorId, Instant.parse("2025-01-03T09:00:00Z"), BigDecimal.valueOf(20),
        MoistureUnit.VWC_PERCENT, 20, "Equipo manual", null, null, null));

      var report = analytics.waterUsage(farmId, failedOn.minusDays(1), failedOn.plusDays(1));
      var results = (Collection<?>) report.get("sectors");
      assertThat(results).hasSize(1);
      var sectorUsage = (Map<?, ?>) results.iterator().next();
      assertThat(sectorUsage.get("moistureReadingCount")).isEqualTo(3L);
      assertThat((BigDecimal) sectorUsage.get("moistureAverage")).isEqualByComparingTo("20");
      var layer = (List<?>) analytics.map(farmId, "moisture").get("features");
      var properties = (Map<?, ?>) ((Map<?, ?>) layer.get(0)).get("properties");
      assertThat(((Number) properties.get("soilMoisture")).doubleValue()).isEqualTo(30);
    } finally {
      SecurityContextHolder.clearContext();
    }
  }

  @Test void theSummaryKeepsWhatEachDayNeedsAndLeavesOutTheRestOfTheHistory() {
    var user = users.register(new AuthDtos.RegisterRequest("Resumen de riego", "resumen-" + UUID.randomUUID() + "@test.local", "Password123!"));
    SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, List.of()));
    try {
      long farmId = queries.insert("INSERT INTO farm(name) VALUES ('Resumen de riego')");
      queries.execute("INSERT INTO farm_membership VALUES (?,?,'ADMIN')", farmId, user.id());
      long fieldId = queries.insert("""
        INSERT INTO field(farm_id,name,geom)
        VALUES (?,'Campo QA',ST_GeomFromText('POLYGON((-75 4,-74.9 4,-74.9 4.1,-75 4.1,-75 4))',4326))
        """, farmId);
      long blockId = queries.insert("INSERT INTO block(field_id,code,geom,area_ha) SELECT id,'RES',geom,2 FROM field WHERE id=?", fieldId);
      long north = summarySector(blockId, "Sector norte");
      long south = summarySector(blockId, "Sector sur");
      var today = FarmBusinessDate.today();
      var day = today.minusDays(400);

      long finished = summaryPlan(north, day.minusDays(30), user.id(), "completed");
      long oldExecution = summaryExecution(finished, day.minusDays(30), 5);
      long exceeded = summaryPlan(north, day.minusDays(20), user.id(), "completed");
      summaryExecution(exceeded, day.minusDays(20), 11);
      long exact = summaryPlan(north, day.minusDays(10), user.id(), "completed");
      summaryExecution(exact, day.minusDays(10), 10);
      long overdue = summaryPlan(south, day.minusDays(25), user.id(), "blocked");
      long overdueWithoutTask = summaryPlan(south, day.minusDays(24), user.id(), null);
      long inReview = summaryPlan(south, day.minusDays(23), user.id(), "review");
      long canceled = summaryPlan(south, day, user.id(), null);
      queries.execute("UPDATE irrigation_plan SET status='CANCELED' WHERE id=?", canceled);
      long ofTheDay = summaryPlan(north, day, user.id(), "progress");
      long dayExecution = summaryExecution(ofTheDay, day, 4);
      long partialToday = summaryPlan(north, today, user.id(), "progress");
      long latestNorth = summaryExecution(partialToday, today.minusDays(1), 2);
      long latestSouth = summaryExecution(inReview, day.minusDays(23), 1);
      long appliedInAdvance = summaryPlan(south, today.plusDays(1), user.id(), "progress");
      queries.execute("UPDATE irrigation_plan SET details=REPLACE(details,'\"volumeM3\":10','\"volumeM3\":1') WHERE id=?", appliedInAdvance);
      summaryExecution(appliedInAdvance, day.minusDays(40), 1);
      long nextSouth = summaryPlan(south, today.plusDays(2), user.id(), "pending");
      long nextNorth = summaryPlan(north, today.plusDays(3), user.id(), null);
      long laterNorth = summaryPlan(north, today.plusDays(4), user.id(), null);

      var sections = EnumSet.of(IrrigationSection.PLANS, IrrigationSection.EXECUTIONS);
      var summary = service.list(farmId, sections, day);
      assertThat(ids(summary, "plans")).containsExactly(nextNorth, nextSouth, partialToday, ofTheDay, overdueWithoutTask,
        overdue, exceeded).doesNotContain(laterNorth, finished, exact);
      assertThat(ids(summary, "executions")).containsExactly(latestNorth, dayExecution, latestSouth).doesNotContain(oldExecution);
      assertThat((List<Map<String,Object>>) summary.get("plans")).allSatisfy(plan -> assertThat(plan)
        .doesNotContainKey("sectorSnapshot").containsKeys("scheduledTime", "volumeM3", "actualVolumeM3", "version"));
      assertThat((List<Map<String,Object>>) summary.get("executions")).extracting(item -> item.get("sectorId"))
        .containsExactly(north, north, south);
      assertThat(ids(service.list(farmId, sections), "plans")).hasSize(13);
      assertThat(service.requirePlan(finished).get("sectorSnapshot")).isNotNull();

      var plannedAmounts = "SELECT COUNT(*) FROM irrigation_plan WHERE id=? AND planned_volume_m3=10 AND planned_duration_minutes=60";
      assertThat(queries.value(plannedAmounts, Long.class, finished)).isEqualTo(1);
      queries.execute("UPDATE irrigation_plan SET details=REPLACE(details,'\"volumeM3\":10','\"volumeM3\":\"\"') WHERE id=?", laterNorth);
      assertThat(queries.value("SELECT COUNT(*) FROM irrigation_plan WHERE id=? AND planned_volume_m3 IS NULL", Long.class, laterNorth))
        .isEqualTo(1);

      var firstPlans = history.plans(farmId, null, null, 12);
      assertThat(firstPlans.total()).isEqualTo(13);
      assertThat(history.plans(farmId, null, firstPlans.nextCursor(), 12).items()).extracting(item -> item.get("id"))
        .containsExactly(finished);
      var executionIds = new ArrayList<Object>();
      String cursor = null;
      do {
        var page = history.executions(farmId, null, cursor, 1);
        page.items().forEach(item -> executionIds.add(item.get("id")));
        cursor = page.nextCursor();
      } while (cursor != null);
      assertThat(executionIds).hasSize(7).startsWith(latestNorth, dayExecution).doesNotHaveDuplicates();
      var totals = history.executions(farmId, null, null, 1).totals();
      assertThat(totals.count()).isEqualTo(7);
      assertThat(totals.volumeM3()).isEqualByComparingTo("34");
      var outOfRange = Base64.getUrlEncoder().encodeToString("+999999999-12-31T23:59:59Z|1".getBytes(StandardCharsets.UTF_8));
      assertThatThrownBy(() -> history.executions(farmId, null, outOfRange, 1)).isInstanceOf(ResponseStatusException.class);
    } finally {
      SecurityContextHolder.clearContext();
    }
  }

  private long summarySector(long blockId, String name) {
    var sector = service.createSector(new Sector(blockId, name, BigDecimal.ONE, "Goteo", "Reservorio", null,
      MoistureUnit.KPA, 20, null, null, null, 24, "Resumen de prueba"));
    return ((Number) sector.get("id")).longValue();
  }

  private long summaryPlan(long sectorId, LocalDate date, long userId, String taskStatus) {
    var plan = service.schedule(new Plan(sectorId, date, LocalTime.of(6, 0), BigDecimal.valueOf(60), BigDecimal.TEN,
      userId, "Revisión de humedad", "Medir caudal"));
    long planId = ((Number) plan.get("id")).longValue();
    if (taskStatus != null) {
      service.task(planId);
      queries.execute("UPDATE farm_task SET status=? WHERE id=(SELECT task_id FROM irrigation_plan WHERE id=?)", taskStatus, planId);
    }
    return planId;
  }

  /** Ends at 23:30 in Colombia, which is already the next day in UTC. */
  private long summaryExecution(long planId, LocalDate date, int volumeM3) {
    var end = FarmBusinessDate.startOf(date.plusDays(1)).minusSeconds(1800);
    long eventId = queries.insert("""
      INSERT INTO field_event(event_type,block_id,occurred_at,created_by_user_id)
      SELECT 'IRRIGATION_EVENT',s.block_id,?,p.created_by FROM irrigation_plan p
      JOIN irrigation_sector s ON s.id=p.sector_id WHERE p.id=?
      """, end, planId);
    return queries.insert("""
      INSERT INTO irrigation_execution(plan_id,event_id,started_at,ended_at,volume_m3,duration_minutes,volume_mode,details,created_by)
      SELECT id,?,?,?,?,10,'METER','{}',created_by FROM irrigation_plan WHERE id=?
      """, eventId, end.minusSeconds(600), end, volumeM3, planId);
  }

  private static List<Long> ids(Map<String,Object> listing, String section) {
    return ((List<Map<String,Object>>) listing.get(section)).stream().map(item -> ((Number) item.get("id")).longValue()).toList();
  }

  @Test void migrationExecutionsAndMapPreserveUnitsAndProvenance() {
    var user=users.register(new AuthDtos.RegisterRequest("Irrigation test","irrigation-"+UUID.randomUUID()+"@test.local","Password123!"));
    SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user,null,List.of()));
    try {
      long farm=queries.value("INSERT INTO farm(name) VALUES ('Irrigation test') RETURNING id",Long.class);
      queries.execute("INSERT INTO farm_membership VALUES (?,?,'ADMIN')",farm,user.id());
      long field=queries.value("INSERT INTO field(farm_id,name,geom) VALUES (?,'Irrigation test',ST_GeomFromText('POLYGON((-75 4,-74.9 4,-74.9 4.1,-75 4.1,-75 4))',4326)) RETURNING id",Long.class,farm);
      long block=queries.value("INSERT INTO block(field_id,code,geom,area_ha) SELECT id,'IRR-TEST',geom,10 FROM field WHERE id=? RETURNING id",Long.class,field);
      long sectorId=((Number) service.createSector(new Sector(block,"Sector 1",BigDecimal.TEN,"Goteo","Reservorio",BigDecimal.valueOf(12),MoistureUnit.KPA,20,null,BigDecimal.TEN,BigDecimal.valueOf(30),24,"Configuración de prueba")).get("id")).longValue();
      service.measure(new Measurement(sectorId,Instant.now().minusSeconds(600),BigDecimal.valueOf(20),MoistureUnit.KPA,20,"Tensiómetro",BigDecimal.ZERO,"Sin novedades","Lectura de prueba"));
      var plan=service.schedule(new Plan(sectorId,FarmBusinessDate.today(),LocalTime.of(8,0),BigDecimal.valueOf(60),BigDecimal.valueOf(12),user.id(),"Justificación técnica","Verificar contador"));
      long planId=((Number) plan.get("id")).longValue(); service.task(planId); service.task(planId);
      var execution=service.execute(planId,new Execution(Instant.now().minusSeconds(3600),Instant.now().minusSeconds(1800),BigDecimal.ZERO,VolumeMode.METER,VolumeUnit.L,BigDecimal.ZERO,BigDecimal.valueOf(6000),null,null,"Medido"));
      assertThat(new BigDecimal(execution.get("volumeM3").toString())).isEqualByComparingTo("6");
      assertThat(queries.value("SELECT event_type::text FROM field_event WHERE id=?",String.class,execution.get("eventId"))).isEqualTo("IRRIGATION_EVENT");
      long executionEventId=((Number) execution.get("eventId")).longValue();
      assertThatThrownBy(() -> events.delete(executionEventId)).isInstanceOfSatisfying(ResponseStatusException.class,
        failure -> assertThat(failure.getStatusCode().value()).isEqualTo(409));
      assertThat(queries.value("SELECT COUNT(*) FROM field_event WHERE id=?",Long.class,executionEventId)).isEqualTo(1L);
      assertThat(service.sectorsByBlock(List.of(block)).get(block).get(0).get("condition")).isEqualTo("IN_RANGE");
      assertThat(analytics.map(farm,"moisture").get("features")).asList().hasSize(1);
      assertThat(new BigDecimal(analytics.dashboard(farm).get("water_volume").toString())).isEqualByComparingTo("6");
    } finally { SecurityContextHolder.clearContext(); }
  }

  @Test void waterUsageReportComparesPlannedActualOriginsAndBalanceContext() {
    var user=users.register(new AuthDtos.RegisterRequest("Water report test","water-report-"+UUID.randomUUID()+"@test.local","Password123!"));
    SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user,null,List.of()));
    try {
      long farm=queries.value("INSERT INTO farm(name) VALUES ('Water report test') RETURNING id",Long.class);
      queries.execute("INSERT INTO farm_membership VALUES (?,?,'ADMIN')",farm,user.id());
      long field=queries.value("INSERT INTO field(farm_id,name,geom) VALUES (?,'Water report test',ST_GeomFromText('POLYGON((-75 4,-74.9 4,-74.9 4.1,-75 4.1,-75 4))',4326)) RETURNING id",Long.class,farm);
      long block=queries.value("INSERT INTO block(field_id,code,geom,area_ha) SELECT id,'WATER-REPORT',geom,10 FROM field WHERE id=? RETURNING id",Long.class,field);
      long sectorId=((Number) service.createSector(new Sector(block,"Sector report",BigDecimal.TEN,"Goteo","Reservorio",BigDecimal.valueOf(12),MoistureUnit.KPA,20,null,BigDecimal.TEN,BigDecimal.valueOf(30),24,"Configuración de reporte")).get("id")).longValue();
      LocalDate today=FarmBusinessDate.today();
      service.measure(new Measurement(sectorId,Instant.now().minusSeconds(600),BigDecimal.valueOf(20),MoistureUnit.KPA,20,"Tensiómetro",BigDecimal.ZERO,"Sin novedades","Lectura de reporte"));
      var plan=service.schedule(new Plan(sectorId,today,LocalTime.of(8,0),BigDecimal.valueOf(60),BigDecimal.valueOf(12),user.id(),"Justificación de reporte","Verificar contador"));
      long planId=((Number) plan.get("id")).longValue(); service.task(planId);
      service.execute(planId,new Execution(Instant.now().minusSeconds(7200),Instant.now().minusSeconds(5400),BigDecimal.ZERO,VolumeMode.METER,VolumeUnit.L,BigDecimal.ZERO,BigDecimal.valueOf(6000),null,null,"Medido"));
      service.execute(planId,new Execution(Instant.now().minusSeconds(5400),Instant.now().minusSeconds(3600),BigDecimal.ZERO,VolumeMode.FLOW,null,null,null,BigDecimal.valueOf(12),null,"Estimado"));
      service.addBalance(new WaterBalance(sectorId,today,BigDecimal.valueOf(4),BigDecimal.valueOf(5),BigDecimal.ONE,BigDecimal.valueOf(40),BigDecimal.valueOf(18),BigDecimal.valueOf(12),BigDecimal.valueOf(10),null,"Balance de reporte"));

      assertThat(plannedTurns(farm, today.minusDays(1))).isZero();
      assertThat(plannedTurns(farm, today.plusDays(1))).isZero();
      var report=analytics.waterUsage(farm,today.minusDays(1),today);
      var summary=(Map<?,?>) report.get("summary");
      assertThat(new BigDecimal(summary.get("plannedVolumeM3").toString())).isEqualByComparingTo("12");
      assertThat(new BigDecimal(summary.get("actualVolumeM3").toString())).isEqualByComparingTo("12");
      assertThat(new BigDecimal(summary.get("measuredVolumeM3").toString())).isEqualByComparingTo("6");
      assertThat(new BigDecimal(summary.get("estimatedVolumeM3").toString())).isEqualByComparingTo("6");
      assertThat(new BigDecimal(summary.get("rainfallMm").toString())).isEqualByComparingTo("4");
      assertThat(new BigDecimal(summary.get("deficitMm").toString())).isEqualByComparingTo("0.02");
      assertThat(summary.get("meteredExecutionCount")).isEqualTo(1L);
      assertThat(summary.get("estimatedExecutionCount")).isEqualTo(1L);
      assertThat((Collection<?>) report.get("sectors")).hasSize(1);
    } finally { SecurityContextHolder.clearContext(); }
  }
}
