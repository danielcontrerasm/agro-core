package com.yourco.agro;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.yourco.agro.auth.AuthDtos;
import com.yourco.agro.auth.FarmAccess;
import com.yourco.agro.config.SecurityConfig;
import com.yourco.agro.farm.FarmBusinessDate;
import com.yourco.agro.irrigation.*;
import com.yourco.agro.persistence.JpaSql;
import com.yourco.agro.tasks.FarmTaskTestConfiguration;
import org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy;
import org.hibernate.cfg.AvailableSettings;
import org.hibernate.jpa.boot.internal.EntityManagerFactoryBuilderImpl;
import org.hibernate.jpa.boot.spi.TypeContributorList;
import org.hibernate.type.SqlTypes;
import org.hibernate.type.descriptor.jdbc.VarcharJdbcType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.*;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.*;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(IrrigationController.class)
@Import({SecurityConfig.class,FarmAccess.class,FarmTaskTestConfiguration.class,IrrigationTestConfiguration.class,IrrigationApiTest.Database.class})
class IrrigationApiTest {
  @TestConfiguration
  @Import(JpaTestConfig.class)
  static class Database {
    @Bean
    LocalContainerEntityManagerFactoryBean entityManagerFactory() throws IOException {
      var factory = JpaTestConfig.database(
        "fertilization-schema.sql",
        "db/migration/V2__users_and_memberships.sql",
        "db/migration/V3__farm_tasks.sql",
        "irrigation-test-options.sql",
        "db/migration/V5__telemetry_alerts.sql",
        "db/migration/V11__irrigation_workflow.sql",
        "db/migration/V13__irrigation_water_and_maintenance.sql",
        "db/migration/V17__irrigation_recurring_schedules.sql",
        "db/migration/V23__irrigation_management_updates.sql",
        "db/migration/V50__irrigation_plan_reschedules.sql",
        "irrigation-plan-date.sql"
      );
      // Map implicit column names like the application does (soilMoisture -> soil_moisture).
      factory.getJpaPropertyMap().put(AvailableSettings.PHYSICAL_NAMING_STRATEGY, CamelCaseToUnderscoresNamingStrategy.class.getName());
      // H2 has no PostgreSQL enum types: store FieldEvent.eventType as text, like the H2 field_event table.
      factory.getJpaPropertyMap().put(EntityManagerFactoryBuilderImpl.TYPE_CONTRIBUTORS,
        (TypeContributorList) () -> List.of((contributions, services) -> contributions.contributeJdbcType(new VarcharJdbcType() {
          @Override public int getJdbcTypeCode() { return SqlTypes.NAMED_ENUM; }
        })));
      return factory;
    }
  }
  @Autowired MockMvc mvc; @Autowired ObjectMapper json; @Autowired JpaSql queries;
  private UsernamePasswordAuthenticationToken login(long id) { return UsernamePasswordAuthenticationToken.authenticated(new AuthDtos.User(id,"Operator","operator@test.local"),null,List.of()); }
  @BeforeEach void seed() {
    for (String table : List.of("irrigation_sensor_check","irrigation_maintenance","irrigation_water_balance","irrigation_water_quality","irrigation_infrastructure","irrigation_water_source","irrigation_execution","irrigation_plan","irrigation_recurring_schedule_history","irrigation_recurring_schedule","irrigation_measurement","irrigation_sector_revision","irrigation_sector","sensor_reading","sensor_device","farm_task","field_event","farm_membership","app_user","block","field","farm")) queries.execute("DELETE FROM "+table);
    queries.execute("INSERT INTO farm VALUES(10,'North'),(20,'South')"); queries.execute("INSERT INTO field VALUES(11,10),(21,20)");
    queries.execute("INSERT INTO block(id,field_id,area_ha) VALUES(12,11,28),(15,11,18),(22,21,10)");
    queries.execute("INSERT INTO app_user(id,name,email,password_hash) VALUES(1,'Worker','worker@test.local','hash'),(2,'Manager','manager@test.local','hash'),(3,'Other','other@test.local','hash')");
    queries.execute("INSERT INTO farm_membership(farm_id, user_id, role) VALUES(10,1,'WORKER'),(10,2,'ADMIN'),(10,3,'WORKER')");
    queries.execute("INSERT INTO sensor_device(id,farm_id,block_id,name,device_key) VALUES(31,10,12,'Moisture','sensor-1'),(32,20,22,'Foreign','sensor-2')");
  }
  private ResultActions postAs(String path,Object payload,long user) throws Exception { return mvc.perform(post("/api/v1/irrigation/"+path).with(authentication(login(user))).with(csrf()).contentType("application/json").content(json.writeValueAsString(payload))); }
  private ResultActions patchAs(String path,Object payload,long user) throws Exception { return mvc.perform(patch("/api/v1/irrigation/"+path).with(authentication(login(user))).with(csrf()).contentType("application/json").content(json.writeValueAsString(payload))); }
  private JsonNode created(String path,Object payload,long user) throws Exception { return json.readTree(postAs(path,payload,user).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()); }
  private Map<String,Object> sector() { return new HashMap<>(Map.of("blockId",12,"name","Sector A","areaHa",10,"system","Goteo","waterSource","Reservorio","unit","VWC_PERCENT","depthCm",20,"maxAgeHours",24,"technicalBasis","Configuración técnica")); }
  private Map<String,Object> measurement(long sectorId,double value) { return new HashMap<>(Map.of("sectorId",sectorId,"recordedAt",Instant.now().minusSeconds(60).toString(),"value",value,"unit","VWC_PERCENT","depthCm",20,"instrument","Equipo manual","rainMm",0,"drainage","Sin novedades")); }
  private Map<String,Object> plan(long sectorId) { return Map.of("sectorId",sectorId,"scheduledOn","2026-01-10","scheduledTime","08:00","durationMinutes",60,"volumeM3",12,"assigneeId",1,"justification","Revisado por responsable","instructions","Registrar consumo"); }
  private long scheduled(boolean task) throws Exception {
    long sectorId=created("sectors",sector(),2).get("id").asLong(); long id=created("plans",plan(sectorId),2).get("id").asLong();
    if (task) postAs("plans/"+id+"/task",Map.of(),2).andExpect(status().isOk()); return id;
  }
  private Map<String,Object> execution(String start,String end) { return new HashMap<>(Map.of("startedAt",start,"endedAt",end,"interruptionMinutes",0,"volumeMode","METER","meterUnit","L","meterStart",1000,"meterEnd",7000)); }

  private JsonNode listing(String query) throws Exception {
    var response = mvc.perform(get("/api/v1/irrigation?farmId=10" + query).with(authentication(login(1))))
      .andExpect(status().isOk()).andReturn().getResponse();
    return json.readTree(response.getContentAsString());
  }

  @Test void listingWithIncludeReturnsOnlyTheRequestedSectionsAsInTheFullListing() throws Exception {
    long planId = scheduled(true);
    long sectorId = queries.value("SELECT sector_id FROM irrigation_plan WHERE id=?", Long.class, planId);
    created("measurements", measurement(sectorId, 27), 1);
    created("plans/" + planId + "/executions", execution("2026-01-10T13:00:00Z", "2026-01-10T13:30:00Z"), 1);
    var full = listing("");
    var fields = new ArrayList<String>();
    full.fieldNames().forEachRemaining(fields::add);
    assertThat(fields).containsExactly("sectors", "measurements", "plans", "executions", "recurringSchedules",
      "waterSources", "waterQuality", "infrastructure", "waterBalances", "maintenance", "sensorChecks");
    assertThat(listing("&include=")).isEqualTo(full);

    for (var section : IrrigationSection.values()) {
      var expected = json.createObjectNode();
      expected.set(section.field(), full.required(section.field()));
      assertThat(listing("&include=" + section)).as(section.name()).isEqualTo(expected);
    }
    var both = listing("&include=EXECUTIONS,SECTORS");
    assertThat(both.size()).isEqualTo(2);
    assertThat(both.required("sectors")).isEqualTo(full.required("sectors"));
    assertThat(both.required("executions")).isEqualTo(full.required("executions"));
  }

  @Test void listingWithIncludeRejectsUnknownSectionsAndOtherFarms() throws Exception {
    mvc.perform(get("/api/v1/irrigation?farmId=10&include=UNKNOWN").with(authentication(login(1)))).andExpect(status().isBadRequest());
    mvc.perform(get("/api/v1/irrigation?farmId=20&include=WATER_BALANCES").with(authentication(login(1)))).andExpect(status().isForbidden());
  }

  private JsonNode read(String path) throws Exception {
    var response = mvc.perform(get("/api/v1/irrigation" + path).with(authentication(login(1))))
      .andExpect(status().isOk()).andReturn().getResponse();
    return json.readTree(response.getContentAsString());
  }

  @Test void planPagesCoverTheListingInOrderWithoutTheSectorSnapshot() throws Exception {
    long sectorId = created("sectors", sector(), 2).get("id").asLong();
    var otherSector = sector();
    otherSector.put("name", "Sector B");
    long otherSectorId = created("sectors", otherSector, 2).get("id").asLong();
    for (int index = 0; index < 3; index++) created("plans", plan(sectorId), 2);
    long otherPlanId = created("plans", plan(otherSectorId), 2).get("id").asLong();
    var expected = listing("&include=PLANS").required("plans");
    expected.forEach(item -> ((ObjectNode) item).remove("sectorSnapshot"));

    var first = read("/plans?farmId=10&limit=3");
    assertThat(first.required("total").asLong()).isEqualTo(4);
    var second = read("/plans?farmId=10&limit=3&cursor=" + first.required("nextCursor").asText());
    assertThat(second.required("nextCursor").isNull()).isTrue();
    assertThat(second.required("total").isNull()).isTrue();
    var paged = json.createArrayNode();
    first.required("items").forEach(paged::add);
    second.required("items").forEach(paged::add);
    assertThat(paged).isEqualTo(expected);

    var filtered = read("/plans?farmId=10&sectorId=" + otherSectorId);
    assertThat(filtered.required("total").asLong()).isEqualTo(1);
    assertThat(filtered.required("items").get(0).required("id").asLong()).isEqualTo(otherPlanId);
    assertThat(read("/plans/" + otherPlanId).required("sectorSnapshot").required("name").asText()).isEqualTo("Sector B");
  }

  @Test void executionPagesCoverTheHistoryAndTotalEveryExecution() throws Exception {
    long planId = scheduled(true);
    long sectorId = queries.value("SELECT sector_id FROM irrigation_plan WHERE id=?", Long.class, planId);
    created("plans/" + planId + "/executions", execution("2026-01-10T13:00:00Z", "2026-01-10T13:10:00.123456Z"), 1);
    var estimated = new HashMap<String,Object>(Map.of("startedAt", "2026-01-10T14:00:00Z", "endedAt", "2026-01-10T14:10:00Z",
      "interruptionMinutes", 0, "volumeMode", "FLOW", "flowM3h", 12));
    created("plans/" + planId + "/executions", estimated, 1);
    // Executions that end together are told apart by their ID.
    queries.execute("""
      UPDATE irrigation_execution SET started_at=(SELECT MIN(started_at) FROM irrigation_execution),
        ended_at=(SELECT MIN(ended_at) FROM irrigation_execution)
      """);

    var expected = listing("&include=EXECUTIONS").required("executions");
    var first = read("/executions?farmId=10&limit=1");
    var second = read("/executions?farmId=10&limit=1&cursor=" + first.required("nextCursor").asText());
    assertThat(first.at("/items/0/id").asLong()).isGreaterThan(second.at("/items/0/id").asLong());
    assertThat(second.required("nextCursor").isNull()).isTrue();
    assertThat(second.required("totals").isNull()).isTrue();
    assertThat(first.at("/items/0/sectorId").asLong()).isEqualTo(sectorId);
    for (var item : List.of(first.at("/items/0"), second.at("/items/0"))) {
      ((ObjectNode) item).remove("sectorId");
      assertThat(expected).contains(item);
    }
    var totals = read("/executions?farmId=10&limit=1&sectorId=" + sectorId).required("totals");
    assertThat(totals.required("count").asLong()).isEqualTo(2);
    assertThat(totals.required("volumeM3").asDouble()).isEqualTo(8);
    assertThat(totals.required("durationMinutes").asDouble()).isCloseTo(20.002058, within(1e-5));
    assertThat(totals.required("sectorCount").asLong()).isEqualTo(1);
    assertThat(totals.required("meteredCount").asLong()).isEqualTo(1);
  }

  @Test void aFarmWithoutSectorsHasEmptyPagesAndSummary() throws Exception {
    var executions = read("/executions?farmId=10");
    assertThat(executions.required("items")).isEmpty();
    assertThat(executions.at("/totals/count").asLong()).isZero();
    assertThat(executions.at("/totals/volumeM3").asDouble()).isZero();
    assertThat(read("/plans?farmId=10").required("total").asLong()).isZero();
    var summary = listing("&include=PLANS,EXECUTIONS&summaryDate=2026-01-10");
    assertThat(summary.size()).isEqualTo(2);
    assertThat(summary.required("plans")).isEmpty();
  }

  @Test void historyPagesRejectInvalidRequestsAndOtherFarms() throws Exception {
    long foreignSectorId = queries.insert("INSERT INTO irrigation_sector(block_id,details,created_by) VALUES (22,'{}',3)");
    long foreignPlanId = queries.insert("""
      INSERT INTO irrigation_plan(sector_id,details,scheduled_on,created_by) VALUES (?,'{}',DATE '2026-01-10',3)
      """, foreignSectorId);
    for (var resource : List.of("plans", "executions")) {
      for (var query : List.of("&limit=0", "&limit=201", "&cursor=%25%25", "&cursor=bm8")) {
        mvc.perform(get("/api/v1/irrigation/" + resource + "?farmId=10" + query).with(authentication(login(1))))
          .andExpect(status().isBadRequest());
      }
      mvc.perform(get("/api/v1/irrigation/" + resource + "?farmId=20").with(authentication(login(1)))).andExpect(status().isForbidden());
      mvc.perform(get("/api/v1/irrigation/" + resource + "?farmId=10&sectorId=" + foreignSectorId)
        .with(authentication(login(1)))).andExpect(status().isNotFound());
    }
    for (var endedAt : List.of("+999999999-12-31T23:59:59Z", "-999999999-01-01T00:00:00Z")) {
      var cursor = Base64.getUrlEncoder().withoutPadding().encodeToString((endedAt + "|1").getBytes(StandardCharsets.UTF_8));
      mvc.perform(get("/api/v1/irrigation/executions?farmId=10&cursor=" + cursor).with(authentication(login(1))))
        .andExpect(status().isBadRequest());
    }
    mvc.perform(get("/api/v1/irrigation/plans/" + foreignPlanId).with(authentication(login(1)))).andExpect(status().isForbidden());
    for (var date : List.of("ayer", "%2B10000-01-01")) {
      mvc.perform(get("/api/v1/irrigation?farmId=10&summaryDate=" + date).with(authentication(login(1)))).andExpect(status().isBadRequest());
    }
  }

  @Test void scheduleRejectsAYearAfter9999() throws Exception {
    long sectorId = created("sectors", sector(), 2).get("id").asLong();
    var request = new HashMap<>(plan(sectorId));
    request.put("scheduledOn", "+10000-01-01");
    postAs("plans", request, 2).andExpect(status().isBadRequest());
  }

  @Test void reschedulePersistsRainReasonAndLaterCreatesTheTaskAtTheNewTime() throws Exception {
    long planId = scheduled(false);
    String planPath = "plans/" + planId;
    LocalDate nextDate = FarmBusinessDate.today().plusDays(2);
    var request = Map.of("scheduledOn", nextDate.toString(), "scheduledTime", "15:30",
      "reason", "Lluvia intensa en el sector norte", "version", 0);
    var result = postAs(planPath + "/reschedule", request, 2).andExpect(status().isOk()).andReturn();
    var change = json.readTree(result.getResponse().getContentAsString());
    assertThat(change.required("planId").asLong()).isEqualTo(planId);
    assertThat(change.required("previousScheduledOn").asText()).isEqualTo("2026-01-10");
    assertThat(LocalTime.parse(change.required("previousScheduledTime").asText())).isEqualTo(LocalTime.of(8, 0));
    assertThat(change.required("scheduledOn").asText()).isEqualTo(nextDate.toString());
    assertThat(LocalTime.parse(change.required("scheduledTime").asText())).isEqualTo(LocalTime.of(15, 30));
    assertThat(change.required("reason").asText()).isEqualTo(request.get("reason"));
    assertThat(change.required("changedBy").asLong()).isEqualTo(2);
    assertThat(change.required("changedAt").asText()).isNotBlank();
    postAs(planPath + "/reschedule", request, 2).andExpect(status().isConflict());

    postAs(planPath + "/task", Map.of(), 2).andExpect(status().isOk());
    long taskId = queries.value("SELECT task_id FROM irrigation_plan WHERE id=?", Long.class, planId);
    assertThat(queries.value("SELECT scheduled_date FROM farm_task WHERE id=?", LocalDate.class, taskId)).isEqualTo(nextDate);
    assertThat(queries.value("SELECT scheduled_time FROM farm_task WHERE id=?", LocalTime.class, taskId)).isEqualTo(LocalTime.of(15, 30));
    mvc.perform(get("/api/v1/irrigation/" + planPath + "/reschedules").with(authentication(login(1))))
      .andExpect(status().isOk()).andExpect(jsonPath("$", org.hamcrest.Matchers.hasSize(1)))
      .andExpect(jsonPath("$[0].reason").value(request.get("reason")));
  }

  @Test void rescheduleRejectsInvalidRequestsAndLeavesExecutedOrClosedTurnsUnchanged() throws Exception {
    long planId = scheduled(true);
    String path = "plans/" + planId + "/reschedule";
    String nextDate = FarmBusinessDate.today().plusDays(1).toString();
    var request = new HashMap<String,Object>(Map.of("scheduledOn", nextDate, "scheduledTime", "16:00",
      "reason", "Lluvia en el sector", "version", 1));
    postAs(path, request, 1).andExpect(status().isForbidden());
    mvc.perform(get("/api/v1/irrigation/plans/" + planId + "/reschedules").with(authentication(login(99))))
      .andExpect(status().isForbidden());
    request.put("reason", "   ");
    postAs(path, request, 2).andExpect(status().isBadRequest());
    request.put("reason", "Lluvia en el sector");
    request.put("scheduledOn", "2026-01-01");
    postAs(path, request, 2).andExpect(status().isBadRequest());
    request.put("scheduledOn", nextDate);
    long taskId = queries.value("SELECT task_id FROM irrigation_plan WHERE id=?", Long.class, planId);
    queries.execute("UPDATE farm_task SET status='review' WHERE id=?", taskId);
    postAs(path, request, 2).andExpect(status().isConflict());
    queries.execute("UPDATE farm_task SET status='pending' WHERE id=?", taskId);
    created("plans/" + planId + "/executions", execution("2026-01-10T13:00:00Z", "2026-01-10T13:30:00Z"), 1);
    postAs(path, request, 2).andExpect(status().isConflict());
    assertThat(queries.value("SELECT scheduled_date FROM farm_task WHERE id=?", LocalDate.class, taskId))
      .isEqualTo(LocalDate.of(2026, 1, 10));
    assertThat(queries.value("SELECT COUNT(*) FROM irrigation_plan_reschedule WHERE plan_id=?", Long.class, planId)).isZero();
  }

  @Test void sectorsMeasurementsAndThresholdsRespectPermissionsAndUnits() throws Exception {
    postAs("sectors",sector(),1).andExpect(status().isForbidden());
    var foreign=sector(); foreign.put("blockId",22); postAs("sectors",foreign,2).andExpect(status().isForbidden());
    var invalid=sector(); invalid.put("sensorDeviceId",32); postAs("sectors",invalid,2).andExpect(status().isBadRequest());
    invalid=sector(); invalid.put("lowerBound",40); invalid.put("upperBound",20); postAs("sectors",invalid,2).andExpect(status().isBadRequest());
    long id=created("sectors",sector(),2).get("id").asLong();
    var reading=measurement(id,27); reading.put("unit","KPA"); postAs("measurements",reading,1).andExpect(status().isBadRequest());
    postAs("measurements",measurement(id,101),1).andExpect(status().isBadRequest());
    created("measurements",measurement(id,27),1);
    mvc.perform(get("/api/v1/irrigation?farmId=10").with(authentication(login(1)))).andExpect(status().isOk()).andExpect(jsonPath("$.sectors[0].condition").value("UNCONFIGURED"));
    var config=Map.of("version",0,"lowerBound",25,"upperBound",35,"maxAgeHours",24,"technicalBasis","Calibración verificada");
    postAs("sectors/"+id+"/thresholds",config,1).andExpect(status().isForbidden());
    postAs("sectors/"+id+"/thresholds",config,2).andExpect(status().isOk()).andExpect(jsonPath("$.condition").value("IN_RANGE"));
    postAs("sectors/"+id+"/thresholds",config,2).andExpect(status().isConflict());
    assertThat(queries.value("SELECT COUNT(*) FROM irrigation_sector_revision",Integer.class)).isEqualTo(1);
    mvc.perform(get("/api/v1/irrigation?farmId=20").with(authentication(login(1)))).andExpect(status().isForbidden());
  }
  @Test void sensorReadingsUseDeclaredProfileAndStaleReadingsAreNotCurrent() throws Exception {
    var config=sector(); config.put("sensorDeviceId",31); config.put("lowerBound",25); config.put("upperBound",35);
    long id=created("sectors",config,2).get("id").asLong();
    queries.execute("UPDATE irrigation_sector SET created_at=? WHERE id=?",java.sql.Timestamp.from(Instant.now().minusSeconds(400000)),id);
    queries.execute("INSERT INTO sensor_reading(device_id,recorded_at,soil_moisture) VALUES(31,?,18)",java.sql.Timestamp.from(Instant.now().minusSeconds(172800)));
    mvc.perform(get("/api/v1/irrigation?farmId=10").with(authentication(login(1)))).andExpect(status().isOk()).andExpect(jsonPath("$.sectors[0].condition").value("STALE")).andExpect(jsonPath("$.sectors[0].latest.source").value("SENSOR"));
    created("measurements",measurement(id,20),1);
    mvc.perform(get("/api/v1/irrigation?farmId=10").with(authentication(login(1)))).andExpect(status().isOk()).andExpect(jsonPath("$.sectors[0].condition").value("BELOW_RANGE")).andExpect(jsonPath("$.sectors[0].latest.source").value("MANUAL"));
  }

  @Test void failedSensorReadingsStayInHistoryAndPlansUseTheLastReliableMeasurement() throws Exception {
    var config = sector();
    config.put("sensorDeviceId", 31);
    config.put("lowerBound", 25);
    config.put("upperBound", 35);
    config.put("maxAgeHours", 720);
    long sectorId = created("sectors", config, 2).get("id").asLong();
    LocalDate failureDate = LocalDate.now(ZoneOffset.UTC).minusDays(5);
    Instant failureStart = failureDate.atStartOfDay().toInstant(ZoneOffset.UTC);
    queries.execute("UPDATE irrigation_sector SET created_at=? WHERE id=?", failureStart.minusSeconds(86400), sectorId);
    recordSensorCheck(sectorId, failureDate, "FAILED");
    recordSensorCheck(sectorId, failureDate.plusDays(1), "DUE");
    Instant pendingCheck = failureStart.plusSeconds(86400);
    queries.execute("INSERT INTO sensor_reading(device_id,recorded_at,soil_moisture) VALUES(31,?,6)", pendingCheck);

    listIrrigation().andExpect(jsonPath("$.sectors[0].condition").value("NO_DATA"))
      .andExpect(jsonPath("$.sectors[0].sensorCondition").value("NO_DATA"))
      .andExpect(jsonPath("$.measurements[0].calibrationFailed").value(true));

    queries.execute("INSERT INTO sensor_reading(device_id,recorded_at,soil_moisture) VALUES(31,?,32)", failureStart.minusSeconds(1));
    // Enough failed samples to push the previous valid sample out of the displayed history.
    queries.execute("""
      INSERT INTO sensor_reading(device_id,recorded_at,soil_moisture)
      SELECT 31,?,6 FROM SYSTEM_RANGE(1,100)
      """, failureStart);
    listIrrigation().andExpect(jsonPath("$.sectors[0].latest.value").value(32))
      .andExpect(jsonPath("$.sectors[0].sensorCondition").value("IN_RANGE"))
      .andExpect(jsonPath("$.measurements", org.hamcrest.Matchers.hasSize(100)))
      .andExpect(jsonPath("$.measurements[99].calibrationFailed").value(true));

    var manual = measurement(sectorId, 21);
    manual.put("recordedAt", failureStart.plusSeconds(3600).toString());
    created("measurements", manual, 1);
    var snapshot = created("plans", plan(sectorId), 2).get("sectorSnapshot");
    assertThat(snapshot.get("latest").get("source").asText()).isEqualTo("MANUAL");
    assertThat(snapshot.get("condition").asText()).isEqualTo("BELOW_RANGE");
    assertThat(snapshot.get("sensorCondition").asText()).isEqualTo("IN_RANGE");

    LocalDate recoveryDate = failureDate.plusDays(2);
    recordSensorCheck(sectorId, recoveryDate, "FAILED");
    recordSensorCheck(sectorId, recoveryDate, "VALID");
    queries.execute("INSERT INTO sensor_reading(device_id,recorded_at,soil_moisture) VALUES(31,?,34)",
      recoveryDate.atStartOfDay().toInstant(ZoneOffset.UTC));
    listIrrigation().andExpect(jsonPath("$.sectors[0].latest.value").value(34))
      .andExpect(jsonPath("$.sectors[0].latest.source").value("SENSOR"))
      .andExpect(jsonPath("$.sectors[0].sensorCondition").value("IN_RANGE"))
      .andExpect(jsonPath("$.measurements[0].calibrationFailed").doesNotExist())
      .andExpect(jsonPath("$.measurements[1].calibrationFailed").value(true));
  }

  private ResultActions listIrrigation() throws Exception {
    return mvc.perform(get("/api/v1/irrigation?farmId=10").with(authentication(login(1)))).andExpect(status().isOk());
  }

  private void recordSensorCheck(long sectorId, LocalDate date, String status) throws Exception {
    created("sensor-checks", Map.of("sectorId", sectorId, "sensorDeviceId", 31,
      "checkedOn", date.toString(), "calibrationStatus", status), 2);
  }

  @Test void tasksAreIdempotentAndExecutionsNormalizeLitersAndPreventOverlap() throws Exception {
    long id=scheduled(true); postAs("plans/"+id+"/task",Map.of(),2).andExpect(status().isOk());
    assertThat(queries.value("SELECT COUNT(*) FROM farm_task",Integer.class)).isEqualTo(1);
    var first=execution("2026-01-10T13:00:00Z","2026-01-10T13:30:00Z");
    postAs("plans/"+id+"/executions",first,3).andExpect(status().isForbidden());
    created("plans/"+id+"/executions",first,1);
    postAs("plans/"+id+"/executions",first,1).andExpect(status().isBadRequest());
    var second=execution("2026-01-10T13:30:00Z","2026-01-10T14:00:00Z"); created("plans/"+id+"/executions",second,1);
    mvc.perform(get("/api/v1/irrigation?farmId=10").with(authentication(login(1)))).andExpect(status().isOk()).andExpect(jsonPath("$.plans[0].actualVolumeM3").value(12)).andExpect(jsonPath("$.plans[0].actualDurationMinutes").value(60));
    assertThat(queries.value("SELECT COUNT(*) FROM field_event WHERE event_type='IRRIGATION_EVENT'",Integer.class)).isEqualTo(2);
    assertThat(queries.value("SELECT status FROM farm_task",String.class)).isEqualTo("progress");
  }
  @Test void estimatedConsumptionSubtractsInterruptionsAndOverrunsRequireExplanation() throws Exception {
    long id=scheduled(true);
    var request=new HashMap<String,Object>(Map.of("startedAt","2026-01-10T13:00:00Z","endedAt","2026-01-10T15:00:00Z","interruptionMinutes",30,"volumeMode","FLOW","flowM3h",12));
    postAs("plans/"+id+"/executions",request,1).andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value("Documenta la razón de superar el volumen o duración programados"));
    request.put("varianceReason","Revisión operativa del exceso");
    var result=created("plans/"+id+"/executions",request,1);
    assertThat(result.get("volumeM3").asDouble()).isEqualTo(18); assertThat(result.get("durationMinutes").asDouble()).isEqualTo(90);
    queries.execute("UPDATE farm_task SET status='review'");
    postAs("plans/"+id+"/executions",execution("2026-01-11T13:00:00Z","2026-01-11T13:30:00Z"),1).andExpect(status().isBadRequest());
    assertThat(queries.value("SELECT COUNT(*) FROM irrigation_execution",Integer.class)).isEqualTo(1);
  }
  @Test void cancellationAndInvalidCounterCannotCreateEvents() throws Exception {
    long id=scheduled(false);
    postAs("plans/"+id+"/executions",execution("2026-01-10T13:00:00Z","2026-01-10T14:00:00Z"),1).andExpect(status().isBadRequest());
    postAs("plans/"+id+"/cancel",Map.of("version",0,"reason","Lluvia registrada"),2).andExpect(status().isOk());
    postAs("plans/"+id+"/task",Map.of(),2).andExpect(status().isBadRequest());
    id=scheduled(true); var request=execution("2026-01-10T13:00:00Z","2026-01-10T14:00:00Z"); request.put("meterEnd",100);
    postAs("plans/"+id+"/executions",request,1).andExpect(status().isBadRequest());
    assertThat(queries.value("SELECT COUNT(*) FROM field_event",Integer.class)).isEqualTo(0);
  }
  @Test void waterBalanceDerivesDepthUsingTheSelectedSectorAreaOnCreateAndUpdate() throws Exception {
    long sectorId = created("sectors", sector(), 2).get("id").asLong();
    var balance = new HashMap<String,Object>(Map.of(
      "sectorId", sectorId, "balanceDate", "2026-01-10", "rainfallMm", 0,
      "requiredVolumeM3", 240, "appliedVolumeM3", 120));
    long balanceId = created("water-balances", balance, 2).get("id").asLong();
    assertThat(storedDeficitMm(balanceId)).isEqualByComparingTo("1.2");

    var nextSector = sector();
    nextSector.put("name", "Sector B");
    nextSector.put("areaHa", 3);
    long nextSectorId = created("sectors", nextSector, 2).get("id").asLong();
    balance.put("sectorId", nextSectorId);
    balance.put("version", 0);
    balance.put("appliedVolumeM3", 241);
    patchAs("water-balances/" + balanceId, balance, 2).andExpect(status().isOk());
    assertThat(storedDeficitMm(balanceId)).isEqualByComparingTo("-0.033");
  }

  @Test void waterBalancePreservesExplicitZeroAndLeavesAnIncompleteBalanceWithoutADeficit() throws Exception {
    long sectorId = created("sectors", sector(), 2).get("id").asLong();
    var balance = new HashMap<String,Object>(Map.of(
      "sectorId", sectorId, "balanceDate", "2026-01-10", "rainfallMm", 0,
      "requiredVolumeM3", 240, "appliedVolumeM3", 0, "deficitMm", 0));
    long balanceId = created("water-balances", balance, 2).get("id").asLong();
    assertThat(storedDeficitMm(balanceId)).isEqualByComparingTo("0");

    balance.put("version", 0);
    balance.remove("appliedVolumeM3");
    balance.remove("deficitMm");
    patchAs("water-balances/" + balanceId, balance, 2).andExpect(status().isOk());
    assertThat(queries.row("SELECT deficit_mm FROM irrigation_water_balance WHERE id=?", balanceId)
      .get("deficit_mm")).isNull();
  }

  @Test void listFlagsABalanceWhoseDeficitRepeatsTheVolumeDifferenceWithoutChangingIt() throws Exception {
    long sectorId = created("sectors", sector(), 2).get("id").asLong();
    var balance = new HashMap<String,Object>(Map.of("sectorId", sectorId, "balanceDate", "2026-01-10", "rainfallMm", 0,
      "requiredVolumeM3", 240, "appliedVolumeM3", 120, "deficitMm", 120));
    long suspicious = created("water-balances", balance, 2).get("id").asLong();
    balance.put("balanceDate", "2026-01-11");
    balance.remove("deficitMm");
    created("water-balances", balance, 2);

    mvc.perform(get("/api/v1/irrigation?farmId=10").with(authentication(login(2)))).andExpect(status().isOk())
      .andExpect(jsonPath("$.waterBalances[0].deficitNeedsReview").value(false))
      .andExpect(jsonPath("$.waterBalances[1].id").value(suspicious))
      .andExpect(jsonPath("$.waterBalances[1].deficitNeedsReview").value(true));
    assertThat(storedDeficitMm(suspicious)).isEqualByComparingTo("120");
  }

  private BigDecimal storedDeficitMm(long balanceId) {
    return queries.value("SELECT deficit_mm FROM irrigation_water_balance WHERE id=?", BigDecimal.class, balanceId);
  }

  @Test void waterBalanceRejectsADerivedDeficitOutsideTheStoredRange() throws Exception {
    var smallSector = sector();
    smallSector.put("areaHa", new BigDecimal("0.00001"));
    long sectorId = created("sectors", smallSector, 2).get("id").asLong();
    var balance = Map.of("sectorId", sectorId, "balanceDate", "2026-01-10",
      "rainfallMm", 0, "requiredVolumeM3", 100000, "appliedVolumeM3", 0);

    postAs("water-balances", balance, 2).andExpect(status().isBadRequest());
    assertThat(queries.value("SELECT COUNT(*) FROM irrigation_water_balance", Long.class)).isZero();
  }

  @Test void managementRecordsCanBeUpdatedWithVersionAndFarmIsolation() throws Exception {
    var source=created("water-sources",Map.of("farmId",10,"name","Reservorio","sourceType","RESERVOIR","capacityM3",1000,"notes","Inicial"),2);
    long sourceId=queries.value("SELECT MAX(id) FROM irrigation_water_source",Long.class);
    patchAs("water-sources/"+sourceId,Map.of("name","Reservorio norte","sourceType","RESERVOIR","capacityM3",1200,"active",false,"version",0),1).andExpect(status().isForbidden());
    patchAs("water-sources/"+sourceId,Map.of("name","Reservorio norte","sourceType","RESERVOIR","capacityM3",1200,"active",false,"version",0),2).andExpect(status().isOk());
    patchAs("water-sources/"+sourceId,Map.of("name","Reservorio repetido","sourceType","RESERVOIR","capacityM3",1200,"active",false,"version",0),2).andExpect(status().isConflict());
    created("water-sources/"+sourceId+"/quality",Map.of("sampledOn","2026-01-10","ph",6.5,"conductivityDsM",0.4,"salinityPpm",100,"suspendedSolidsMgL",20,"laboratoryReference","LAB-1"),2);
    long qualityId=queries.value("SELECT MAX(id) FROM irrigation_water_quality",Long.class);
    patchAs("water-quality/"+qualityId,Map.of("sourceId",sourceId,"sampledOn","2026-01-11","ph",6.8,"conductivityDsM",0.5,"salinityPpm",110,"suspendedSolidsMgL",18,"laboratoryReference","LAB-2","version",0),2).andExpect(status().isOk());
    created("infrastructure",Map.of("farmId",10,"assetType","PUMP","code","P-01","status","ACTIVE","sourceId",sourceId),2);
    long assetId=queries.value("SELECT MAX(id) FROM irrigation_infrastructure",Long.class);
    patchAs("infrastructure/"+assetId,Map.of("assetType","PUMP","code","P-01","status","MAINTENANCE","sourceId",sourceId,"version",0),2).andExpect(status().isOk());
    long sectorId=created("sectors",new HashMap<>(Map.of("blockId",12,"name","Sector A","areaHa",10,"system","Goteo","waterSource","Reservorio","unit","VWC_PERCENT","depthCm",20,"maxAgeHours",24,"technicalBasis","Configuración técnica")),2).get("id").asLong();
    created("water-balances",Map.of("sectorId",sectorId,"balanceDate","2026-01-10","rainfallMm",4,"requiredVolumeM3",20,"appliedVolumeM3",12),2);
    long balanceId=queries.value("SELECT MAX(id) FROM irrigation_water_balance",Long.class);
    patchAs("water-balances/"+balanceId,Map.of("sectorId",sectorId,"balanceDate","2026-01-10","rainfallMm",5,"requiredVolumeM3",20,"appliedVolumeM3",15,"version",0),2).andExpect(status().isOk());
    created("maintenance",Map.of("infrastructureId",assetId,"maintenanceType","PUMP_CHECK","scheduledOn","2026-01-10","status","PLANNED","notes","Inicial"),2);
    long maintenanceId=queries.value("SELECT MAX(id) FROM irrigation_maintenance",Long.class);
    patchAs("maintenance/"+maintenanceId,Map.of("infrastructureId",assetId,"maintenanceType","PUMP_CHECK","scheduledOn","2026-01-10","status","COMPLETED","completedOn","2026-01-11","notes","Revisado","version",0),2).andExpect(status().isOk());
    var sensorSector=new HashMap<>(sector()); sensorSector.put("name","Sensor sector"); sensorSector.put("sensorDeviceId",31);
    long sensorSectorId=created("sectors",sensorSector,2).get("id").asLong();
    created("sensor-checks",Map.of("sectorId",sensorSectorId,"sensorDeviceId",31,"checkedOn","2026-01-10","calibrationStatus","DUE","referenceValue",30,"observedValue",28,"technician","Ana"),2);
    long checkId=queries.value("SELECT MAX(id) FROM irrigation_sensor_check",Long.class);
    patchAs("sensor-checks/"+checkId,Map.of("sectorId",sensorSectorId,"sensorDeviceId",31,"checkedOn","2026-01-11","calibrationStatus","VALID","referenceValue",30,"observedValue",30,"technician","Ana","version",0),2).andExpect(status().isOk());
    assertThat(queries.value("SELECT active FROM irrigation_water_source WHERE id=?",Boolean.class,sourceId)).isFalse();
    assertThat(queries.value("SELECT status FROM irrigation_maintenance WHERE id=?",String.class,maintenanceId)).isEqualTo("COMPLETED");
    assertThat(queries.value("SELECT version FROM irrigation_sensor_check WHERE id=?",Long.class,checkId)).isEqualTo(1L);
  }
  @Test void managementRecordsAcceptFarmIdsAboveTheIntegerCacheAndListInCamelCase() throws Exception {
    // Boxed Long ids above 127 are distinct objects, so the farm checks must compare values.
    queries.execute("INSERT INTO farm VALUES(500,'Large ids')"); queries.execute("INSERT INTO field VALUES(501,500)");
    queries.execute("INSERT INTO block(id,field_id,area_ha) VALUES(502,501,30),(503,501,30)");
    queries.execute("INSERT INTO farm_membership(farm_id, user_id, role) VALUES(500,2,'ADMIN')");
    queries.execute("INSERT INTO sensor_device(id,farm_id,block_id,name,device_key) VALUES(504,500,503,'Moisture large','sensor-500')");
    created("infrastructure",Map.of("farmId",500,"blockId",502,"assetType","PUMP","code","P-500","status","ACTIVE"),2);
    var first=new HashMap<>(sector()); first.put("blockId",502);
    var second=new HashMap<>(sector()); second.put("blockId",503); second.put("name","Sector B"); second.put("sensorDeviceId",504);
    long firstId=created("sectors",first,2).get("id").asLong(); long secondId=created("sectors",second,2).get("id").asLong();
    created("water-balances",Map.of("sectorId",firstId,"balanceDate","2026-01-10","rainfallMm",4),2);
    long balanceId=queries.value("SELECT MAX(id) FROM irrigation_water_balance",Long.class);
    patchAs("water-balances/"+balanceId,Map.of("sectorId",secondId,"balanceDate","2026-01-10","rainfallMm",5,"version",0),2).andExpect(status().isOk());
    created("sensor-checks",Map.of("sectorId",secondId,"sensorDeviceId",504,"checkedOn","2026-01-10","calibrationStatus","DUE"),2);
    long checkId=queries.value("SELECT MAX(id) FROM irrigation_sensor_check",Long.class);
    patchAs("sensor-checks/"+checkId,Map.of("sectorId",secondId,"sensorDeviceId",504,"checkedOn","2026-01-11","calibrationStatus","VALID","version",0),2).andExpect(status().isOk());
    mvc.perform(get("/api/v1/irrigation?farmId=500").with(authentication(login(2)))).andExpect(status().isOk())
      .andExpect(jsonPath("$.infrastructure[0].assetType").value("PUMP")).andExpect(jsonPath("$.infrastructure[0].farmId").value(500))
      .andExpect(jsonPath("$.infrastructure[0].blockId").value(502)).andExpect(jsonPath("$.infrastructure[0].assettype").doesNotExist())
      .andExpect(jsonPath("$.waterBalances[0].balanceDate").value("2026-01-10")).andExpect(jsonPath("$.waterBalances[0].sectorId").value(secondId))
      .andExpect(jsonPath("$.sensorChecks[0].calibrationStatus").value("VALID")).andExpect(jsonPath("$.sensorChecks[0].sensorDeviceId").value(504));
  }
  @Test void createRejectsADuplicateBalanceOrAssetAsAConflict() throws Exception {
    long sectorId = created("sectors", sector(), 2).get("id").asLong();
    var balance = Map.of("sectorId", sectorId, "balanceDate", "2026-01-10", "rainfallMm", 4);
    created("water-balances", balance, 2);
    postAs("water-balances", balance, 2).andExpect(status().isConflict())
      .andExpect(jsonPath("$.detail").value("Ya existe un balance para ese sector y fecha"));

    created("infrastructure", Map.of("farmId", 10, "assetType", "PUMP", "code", "P-01", "status", "ACTIVE"), 2);
    postAs("infrastructure", Map.of("farmId", 10, "assetType", "VALVE", "code", " P-01 ", "status", "ACTIVE"), 2)
      .andExpect(status().isConflict())
      .andExpect(jsonPath("$.detail").value("Ya existe otro activo con ese código en la finca"));

    assertThat(queries.value("SELECT COUNT(*) FROM irrigation_water_balance", Long.class)).isEqualTo(1L);
    assertThat(queries.value("SELECT COUNT(*) FROM irrigation_infrastructure", Long.class)).isEqualTo(1L);
  }

  @Test void balanceAcceptsTheLargestStoredValueAndRejectsALargerOne() throws Exception {
    long sectorId = created("sectors", sector(), 2).get("id").asLong();
    created("water-balances", Map.of("sectorId", sectorId, "balanceDate", "2026-01-10", "rainfallMm", new BigDecimal("999999999.999")), 2);
    postAs("water-balances", Map.of("sectorId", sectorId, "balanceDate", "2026-01-11", "rainfallMm", 1000000000), 2)
      .andExpect(status().isBadRequest());
    postAs("water-balances", Map.of("sectorId", sectorId, "balanceDate", "2026-01-11", "rainfallMm", 1, "rootDepthCm", 0.001), 2)
      .andExpect(status().isBadRequest());
  }

  @Test void maintenanceCanBePlannedForAFutureDateButNotCompletedInTheFuture() throws Exception {
    long sectorId = created("sectors", sector(), 2).get("id").asLong();
    var nextWeek = FarmBusinessDate.today().plusDays(7);
    var maintenance = new HashMap<String, Object>(Map.of("sectorId", sectorId, "maintenanceType", "FILTER_WASH",
      "scheduledOn", nextWeek.toString(), "status", "PLANNED"));
    created("maintenance", maintenance, 2);
    long maintenanceId = queries.value("SELECT MAX(id) FROM irrigation_maintenance", Long.class);

    maintenance.put("version", 0);
    maintenance.put("scheduledOn", nextWeek.plusDays(1).toString());
    patchAs("maintenance/" + maintenanceId, maintenance, 2).andExpect(status().isOk());
    assertThat(queries.value("SELECT scheduled_on FROM irrigation_maintenance WHERE id=?", LocalDate.class, maintenanceId))
      .isEqualTo(nextWeek.plusDays(1));

    maintenance.put("version", 1);
    maintenance.put("completedOn", nextWeek.plusDays(2).toString());
    patchAs("maintenance/" + maintenanceId, maintenance, 2).andExpect(status().isBadRequest());
    maintenance.remove("completedOn");
    maintenance.put("scheduledOn", "+10000-01-01");
    patchAs("maintenance/" + maintenanceId, maintenance, 2).andExpect(status().isBadRequest());
  }

  @Test void recurringSchedulesGenerateIdempotentPlansAndSupportStateChanges() throws Exception {
    long sectorId=created("sectors",sector(),2).get("id").asLong(); LocalDate today=FarmBusinessDate.today();
    var request=new HashMap<String,Object>(); request.put("sectorId",sectorId); request.put("startDate",today.toString()); request.put("endDate",today.plusDays(8).toString()); request.put("scheduledTime","08:00"); request.put("recurrenceUnit","DAILY"); request.put("recurrenceInterval",2); request.put("durationMinutes",60); request.put("volumeM3",12); request.put("assigneeId",1); request.put("justification","Turno recurrente revisado"); request.put("instructions","Registrar contador");
    var schedule=created("recurring-schedules",request,2); long scheduleId=schedule.get("id").asLong();
    assertThat(queries.value("SELECT COUNT(*) FROM irrigation_plan WHERE recurring_schedule_id=?",Integer.class,scheduleId)).isEqualTo(5);
    assertThat(queries.value("SELECT COUNT(*) FROM farm_task",Integer.class)).isEqualTo(5);
    postAs("recurring-schedules/"+scheduleId+"/generate",Map.of(),2).andExpect(status().isOk());
    assertThat(queries.value("SELECT COUNT(*) FROM irrigation_plan WHERE recurring_schedule_id=?",Integer.class,scheduleId)).isEqualTo(5);
    mvc.perform(get("/api/v1/irrigation/recurring-schedules/"+scheduleId+"/preview").with(authentication(login(1)))).andExpect(status().isOk()).andExpect(jsonPath("$[0].generated").value(true)).andExpect(jsonPath("$",org.hamcrest.Matchers.hasSize(5)));
    postAs("recurring-schedules/"+scheduleId+"/pause",Map.of("version",0),2).andExpect(status().isOk());
    postAs("recurring-schedules/"+scheduleId+"/generate",Map.of(),2).andExpect(status().isBadRequest());
    postAs("recurring-schedules/"+scheduleId+"/resume",Map.of("version",1),2).andExpect(status().isOk());
    postAs("recurring-schedules/"+scheduleId+"/cancel",Map.of("version",2,"reason","Cambio de turno"),2).andExpect(status().isOk());
    postAs("recurring-schedules/"+scheduleId+"/resume",Map.of("version",3),2).andExpect(status().isBadRequest());
    assertThat(queries.value("SELECT COUNT(*) FROM irrigation_recurring_schedule_history WHERE schedule_id=?",Integer.class,scheduleId)).isGreaterThanOrEqualTo(4);
  }
}
