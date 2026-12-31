package com.yourco.agro;

import com.yourco.agro.analytics.FarmReportDtos.*;
import com.yourco.agro.analytics.FarmReportService;
import com.yourco.agro.auth.AuthDtos;
import com.yourco.agro.auth.UserService;
import com.yourco.agro.farm.FarmBusinessDate;
import com.yourco.agro.persistence.JpaSql;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

@SpringBootTest
@Transactional
class FarmReportPostgresTest {
  private static final LocalDate FROM = LocalDate.of(2026, 10, 1);
  private static final LocalDate UNTIL = LocalDate.of(2026, 10, 31);

  @Autowired FarmReportService reports;
  @Autowired UserService users;
  @Autowired JpaSql queries;

  private long userId;
  private long farmId;
  private long fieldId;
  private long northBlockId;
  private long southBlockId;

  @BeforeEach
  void seed() {
    userId = signIn();
    farmId = farm();
    fieldId = field(farmId);
    northBlockId = block(fieldId, "N", 2);
    southBlockId = block(fieldId, "S", 3);
  }

  @AfterEach
  void clearSession() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void productionConvertsWeightsAndKeepsOtherUnitsApart() {
    harvest(northBlockId, "2026-10-01", 1, 1.25, 0.25, "t");
    harvest(southBlockId, "2026-10-31", 500, 1000, 0, "kg");
    harvest(northBlockId, "2026-10-10", 20, 20, 0, "cajas");
    harvest(null, "2026-10-12", 100, 0, 0, "kg");
    harvest(northBlockId, "2026-09-30", 400, 0, 0, "kg");
    harvest(northBlockId, "2026-11-01", 9000, 0, 0, "kg");

    var report = report(null);

    assertThat(report.production().units()).extracting(UnitProduction::unit).containsExactly("kg", "cajas");
    var weight = report.production().units().get(0);
    assertThat(weight.current().harvested()).isEqualTo(1600);
    assertThat(weight.previous().harvested()).isEqualTo(400);
    // The harvest without an estimate stays out of the comparison: (1000 + 250 + 500) / 2250.
    assertThat(weight.current().achievementPercent()).isCloseTo(77.78, within(0.01));
    assertThat(weight.current().rejectedPercent()).isCloseTo(13.51, within(0.01));
    // The harvest of the whole field has no block area: (1000 + 500) / 5 ha.
    assertThat(weight.current().yieldPerHa()).isEqualTo(300);
    assertThat(report.production().blocks()).extracting(BlockProduction::blockCode).containsExactly("N", "S", null, "N");
    assertThat(report.months()).extracting(Month::month)
      .containsExactly("2026-05", "2026-06", "2026-07", "2026-08", "2026-09", "2026-10");
    assertThat(report.months().get(4).production()).containsExactly(new MonthProduction("kg", 400));
  }

  @Test
  void activityCountsStructuredHarvestsAndInspectionsNextToFieldEvents() {
    harvest(northBlockId, "2026-10-05", 40, 40, 0, "kg");
    event("HARVEST_EVENT", "2026-10-06T12:00:00Z");
    // 20:00 on October 31 in Colombia.
    inspection(northBlockId, "2026-11-01T01:00:00Z", 10, 1, "SUSPECTED", UNTIL, null);
    event("SCOUTING_OBSERVATION", "2026-09-15T12:00:00Z");

    var report = report(null);

    assertThat(report.activity()).isEqualTo(new Activity(2, 0, 0, 1));
    assertThat(report.previousActivity()).isEqualTo(new Activity(0, 0, 0, 1));
  }

  @Test
  void healthWeighsIncidenceByPlantsAndLeavesDiscardedAndAnnulledVisitsOut() {
    inspection(northBlockId, "2026-10-05T12:00:00Z", 10, 5, "CONFIRMED", UNTIL, null);
    inspection(northBlockId, "2026-10-06T12:00:00Z", 90, 5, "SUSPECTED", UNTIL, null);
    inspection(northBlockId, "2026-10-07T12:00:00Z", 100, 100, "DISCARDED", UNTIL, null);
    cancel(inspection(southBlockId, "2026-10-08T12:00:00Z", 100, 100, "SUSPECTED", UNTIL, null));

    var health = report(null).health();

    assertThat(health.current().inspections()).isEqualTo(3);
    assertThat(health.current().discarded()).isEqualTo(1);
    assertThat(health.current().incidencePercent()).isEqualTo(10);
    assertThat(health.previous().incidencePercent()).isNull();
    assertThat(health.blocks()).extracting(row -> row.totals().inspections()).containsExactly(3L, 0L);
  }

  @Test
  void aLaterVisitThroughAnAnnulledOneClosesTheOverdueVisit() {
    var yesterday = FarmBusinessDate.today().minusDays(1);
    var pending = inspection(southBlockId, "2026-10-05T12:00:00Z", 10, 1, "SUSPECTED", yesterday, null);
    long origin = inspection(northBlockId, "2026-10-05T12:00:00Z", 10, 1, "SUSPECTED", yesterday, null);
    long annulled = inspection(northBlockId, "2026-10-06T12:00:00Z", 10, 1, "SUSPECTED", yesterday, origin);
    cancel(annulled);
    inspection(northBlockId, "2026-10-07T12:00:00Z", 10, 1, "SUSPECTED", FarmBusinessDate.today(), annulled);

    assertThat(report(null).health().overdueVisits())
      .containsExactly(new OverdueVisit(pending, southBlockId, "S", "Sigatoka negra", yesterday, 1));
  }

  @Test
  void blockFilterAppliesToEverySectionAndRejectsAnotherFarm() {
    harvest(northBlockId, "2026-10-05", 40, 40, 0, "kg");
    harvest(southBlockId, "2026-10-05", 60, 60, 0, "kg");
    inspection(southBlockId, "2026-10-05T12:00:00Z", 10, 1, "SUSPECTED", UNTIL, null);
    event("HARVEST_EVENT", "2026-10-06T12:00:00Z");
    long foreignBlockId = block(field(farm()), "X", 1);

    var report = report(southBlockId);

    assertThat(report.activity()).isEqualTo(new Activity(1, 0, 0, 1));
    assertThat(report.production().units().get(0).current().harvested()).isEqualTo(60);
    assertThatThrownBy(() -> report(foreignBlockId)).isInstanceOf(ResponseStatusException.class).hasMessageContaining("404");
  }

  @Test
  void aUserOutsideTheFarmIsRejected() {
    signIn();
    assertThatThrownBy(() -> report(null)).isInstanceOf(ResponseStatusException.class).hasMessageContaining("403");
  }

  private FarmReport report(Long blockId) {
    return reports.report(farmId, FROM, UNTIL, null, blockId);
  }

  private long signIn() {
    var user = users.register(new AuthDtos.RegisterRequest("Reportes QA", "reports-" + UUID.randomUUID() + "@test.local", "Password123!"));
    SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, List.of()));
    return user.id();
  }

  private long farm() {
    long id = queries.insert("INSERT INTO farm(name) VALUES ('Reportes QA')");
    queries.execute("INSERT INTO farm_membership VALUES (?,?,'ADMIN')", id, userId);
    return id;
  }

  private long field(long farmId) {
    return queries.insert("INSERT INTO field(farm_id,name,geom) VALUES (?,'Campo QA',ST_MakeEnvelope(-75,4,-74.9,4.1,4326))", farmId);
  }

  private long block(long fieldId, String code, double areaHa) {
    return queries.insert("INSERT INTO block(field_id,code,crop,geom,area_ha) SELECT id,?,'Banano',geom,? FROM field WHERE id=?", code, areaHa, fieldId);
  }

  private void harvest(Long blockId, String date, double harvested, double estimated, double rejected, String unit) {
    queries.execute("""
      INSERT INTO crop_monitoring_record(record_type,recorded_at,actual_harvest_date,created_by_user_id,field_id,block_id,
        harvested_quantity,estimated_yield,rejected_quantity,yield_unit,quality_grade)
      VALUES ('HARVEST',now(),CAST(? AS DATE),?,?,?,?,?,?,?,'A')
      """, date, userId, fieldId, blockId, harvested, estimated, rejected, unit);
  }

  private void event(String type, String occurredAt) {
    queries.insert("""
      INSERT INTO field_event(event_type,occurred_at,created_by_user_id,block_id)
      VALUES (CAST(? AS event_type),CAST(? AS TIMESTAMPTZ),?,?)
      """, type, occurredAt, userId, northBlockId);
  }

  private long inspection(long blockId, String inspectedAt, int inspected, int affected, String status, LocalDate nextVisit, Long parentId) {
    return queries.insert("""
      INSERT INTO phytosanitary_inspection(block_id,problem_code,inspected_at,inspected_plants,affected_plants,symptoms,
        severity_percent,severity_method,assessment_status,next_visit,created_by_user_id,parent_inspection_id)
      VALUES (?,'SIGATOKA',CAST(? AS TIMESTAMPTZ),?,?,'Manchas',10,'Visual',?,?,?,?)
      """, blockId, inspectedAt, inspected, affected, status, nextVisit, userId, parentId);
  }

  private void cancel(long inspectionId) {
    queries.execute("UPDATE phytosanitary_inspection SET canceled_at=now(), canceled_by_user_id=?, cancellation_reason='QA' WHERE id=?", userId, inspectionId);
  }
}
