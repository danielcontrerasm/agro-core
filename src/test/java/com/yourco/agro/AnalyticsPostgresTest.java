package com.yourco.agro;

import com.yourco.agro.analytics.AnalyticsService;
import com.yourco.agro.auth.AuthDtos;
import com.yourco.agro.auth.UserService;
import com.yourco.agro.fertilization.FertilizationService;
import com.yourco.agro.irrigation.IrrigationService;
import com.yourco.agro.persistence.JpaSql;
import com.yourco.agro.planting.PlantingService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

@SpringBootTest
@Transactional
class AnalyticsPostgresTest {
  @Autowired AnalyticsService analytics;
  @Autowired UserService users;
  @Autowired JpaSql queries;
  @Autowired EntityManagerFactory factory;
  @Autowired EntityManager entityManager;
  @Autowired IrrigationService irrigation;
  @Autowired PlantingService planting;
  @Autowired FertilizationService fertilization;

  @Test void dashboardCountsEachRecordOnceAndMatchesTheFertilizerAggregateWithDecimalCasts() {
    var user = users.register(new AuthDtos.RegisterRequest("Tablero QA", "dashboard-" + UUID.randomUUID() + "@test.local", "Password123!"));
    SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, List.of()));
    try {
      long farmId = queries.insert("INSERT INTO farm(name) VALUES ('Tablero de finca')");
      queries.execute("INSERT INTO farm_membership VALUES (?,?,'ADMIN')", farmId, user.id());
      long fieldId = queries.insert("""
        INSERT INTO field(farm_id,name,geom)
        VALUES (?,'Campo QA',ST_GeomFromText('POLYGON((-75 4,-74.9 4,-74.9 4.1,-75 4.1,-75 4))',4326))
        """, farmId);
      long northBlockId = queries.insert("INSERT INTO block(field_id,code,geom,area_ha) SELECT id,'N',geom,2 FROM field WHERE id=?", fieldId);
      queries.insert("INSERT INTO block(field_id,code,geom,area_ha) SELECT id,'S',geom,3 FROM field WHERE id=?", fieldId);
      String record = "INSERT INTO crop_monitoring_record(record_type,recorded_at,created_by_user_id,field_id,block_id,quantity,water_volume,harvested_quantity) VALUES (?,now(),?,?,?,?,?,?)";
      queries.execute(record, "FERTILIZER_APPLICATION", user.id(), fieldId, northBlockId, 0.1, null, null);
      queries.execute(record, "FERTILIZER_APPLICATION", user.id(), fieldId, null, 0.2, null, null);
      queries.execute(record, "FERTILIZER_APPLICATION", user.id(), fieldId, northBlockId, 1.0E-5, null, null);
      queries.execute(record, "FERTILIZER_APPLICATION", user.id(), fieldId, northBlockId, 1234567.891011121, null, null);
      queries.execute(record, "FERTILIZER_APPLICATION", user.id(), fieldId, northBlockId, 100.0, null, null);
      queries.execute(record, "IRRIGATION", user.id(), fieldId, null, null, 2.5, null);
      queries.execute(record, "IRRIGATION", user.id(), fieldId, northBlockId, null, 0.1, null);
      queries.execute(record, "HARVEST", user.id(), fieldId, northBlockId, null, null, 12.75);
      queries.execute(record, "HEALTH_OBSERVATION", user.id(), fieldId, null, null, null, null);

      var dashboard = analytics.dashboard(farmId);

      var formerFertilizer = queries.value("""
        SELECT COALESCE(SUM(quantity), 0) FROM (
          SELECT CAST(r.quantity AS NUMERIC) AS quantity FROM crop_monitoring_record r
          LEFT JOIN block b ON b.id = r.block_id JOIN field f ON f.id = COALESCE(b.field_id, r.field_id)
          WHERE f.farm_id = ? AND r.record_type = 'FERTILIZER_APPLICATION'
          UNION ALL
          SELECT a.quantity FROM fertilization_application a JOIN fertilization_plan p ON p.id = a.plan_id
          JOIN block b ON b.id = p.block_id JOIN field f ON f.id = b.field_id WHERE f.farm_id = ?
        ) applications
        """, BigDecimal.class, farmId, farmId);
      assertThat(dashboard.get("blocks")).isEqualTo(2L);
      assertThat(dashboard.get("harvested_quantity")).isEqualTo(12.75);
      assertThat(dashboard.get("health_observations")).isEqualTo(1L);
      assertThat(dashboard.get("fertilizer_quantity")).isEqualTo(formerFertilizer);
      assertThat(List.copyOf(dashboard.keySet())).startsWith("blocks", "water_volume", "harvested_quantity",
        "health_observations", "fertilizer_quantity", "openAlerts", "connectedDevices");
      assertThat(dashboard.get("water_volume")).isEqualTo(new BigDecimal("0"));
      assertThat(dashboard.get("openAlerts")).isEqualTo(0L);
    } finally {
      SecurityContextHolder.clearContext();
    }
  }

  @AfterEach
  void clearSession() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void harvestTotalsKeepUnitsApartAndCountAFieldHarvestOnce() {
    long userId = signIn();
    long farmId = farm(userId);
    long fieldId = field(farmId);
    long northBlockId = block(fieldId, "N");
    long southBlockId = block(fieldId, "S");
    harvest(userId, fieldId, northBlockId, "2026-10-01T12:00:00Z", 40, "kg", "Siembra");
    harvest(userId, fieldId, northBlockId, "2026-10-02T12:00:00Z", 5, "cajas", "Cosecha");
    harvest(userId, fieldId, southBlockId, "2026-10-01T12:00:00Z", 30, "kg", null);
    harvest(userId, fieldId, null, "2026-10-03T12:00:00Z", 100, "kg", null);

    var dashboard = analytics.dashboard(farmId);
    var north = properties(farmId, 0);
    var south = properties(farmId, 1);

    assertThat(dashboard.get("harvested_quantity")).isNull();
    assertThat(dashboard.get("harvestByUnit")).asList().extracting("unit", "harvestedQuantity")
      .containsExactly(tuple("cajas", 5.0), tuple("kg", 170.0));
    assertThat(north.get("harvestedQuantity")).isNull();
    assertThat(north.get("harvestByUnit")).asList().hasSize(2);
    // The stage is the latest one recorded. "Siembra" would win by alphabetical order.
    assertThat(north.get("growthStage")).isEqualTo("Cosecha");
    assertThat(south.get("harvestedQuantity")).isEqualTo(30.0);
  }

  @Test
  void waterUsageDatesAnEveningExecutionInColombia() {
    long userId = signIn();
    long farmId = farm(userId);
    long sectorId = sector(userId, block(field(farmId), "N"));
    long planId = irrigationPlan(userId, sectorId);
    // 20:00 on January 10 in Colombia.
    queries.execute("""
      INSERT INTO irrigation_execution(plan_id,started_at,ended_at,duration_minutes,volume_m3,volume_mode,details,event_id,created_by)
      VALUES (?,TIMESTAMPTZ '2026-01-11T01:00:00Z',TIMESTAMPTZ '2026-01-11T02:00:00Z',60,7,'METER','{}',?,?)
      """, planId, event(userId, sectorId), userId);

    var sameDay = LocalDate.of(2026, 1, 10);
    assertThat(actualVolume(farmId, sameDay)).isEqualByComparingTo("7");
    assertThat(actualVolume(farmId, sameDay.plusDays(1))).isEqualByComparingTo("0");
  }

  @Test
  void listingsRunTheSameNumberOfQueriesWhenTheHistoryGrows() {
    long userId = signIn();
    long farmId = farm(userId);
    long fieldId = field(farmId);
    long sectorId = sector(userId, block(fieldId, "RIEGO"));
    addHistory(userId, fieldId, sectorId, "A");
    long few = countListingQueries(farmId);

    for (String code : List.of("B", "C", "D")) {
      addHistory(userId, fieldId, sectorId, code);
    }

    assertThat(countListingQueries(farmId)).isEqualTo(few);
  }

  @Test
  void moistureRunsTheSameNumberOfQueriesWhenSectorsAreAddedAndKeepsEachSectorApart() {
    long userId = signIn();
    long farmId = farm(userId);
    long fieldId = field(farmId);
    sectorWithMoisture(userId, farmId, block(fieldId, "A"), "VWC_PERCENT", 21);
    long few = countListingQueries(farmId);

    // KPA sectors accept values above 100, unlike the percentage ones.
    sectorWithMoisture(userId, farmId, block(fieldId, "B"), "VWC_PERCENT", 33);
    sectorWithMoisture(userId, farmId, block(fieldId, "C"), "VWC_PERCENT", 120);
    long withPercentages = countListingQueries(farmId);
    sectorWithMoisture(userId, farmId, block(fieldId, "D"), "KPA", 120);

    assertThat(withPercentages).isEqualTo(few);
    var sectors = (List<?>) irrigation.list(farmId).get("sectors");
    assertThat(sectors.stream().map(sector -> ((Map<?, ?>) ((Map<?, ?>) sector).get("latest")).get("value")).toList())
      .isEqualTo(List.of(21.0, 33.0, 11.0, 120.0));
    var measurements = (List<?>) irrigation.list(farmId).get("measurements");
    assertThat(measurements.stream().map(item -> ((Map<?, ?>) item).get("value")).toList())
      .isEqualTo(List.of(21.0, 11.0, 33.0, 11.0, 11.0, 120.0, 11.0));
  }

  /** A sector whose sensor measured 11 two hours ago and the given value one hour ago. */
  private void sectorWithMoisture(long userId, long farmId, long blockId, String unit, double value) {
    long deviceId = queries.insert("INSERT INTO sensor_device(farm_id,block_id,name,device_key) VALUES (?,?,'Sensor',?)",
      farmId, blockId, UUID.randomUUID().toString());
    queries.execute("INSERT INTO sensor_reading(device_id,recorded_at,soil_moisture) VALUES (?,now()-interval '1 hour',?),(?,now()-interval '2 hours',11)",
      deviceId, value, deviceId);
    queries.insert("""
      INSERT INTO irrigation_sector(block_id,sensor_device_id,created_by,created_at,details)
      VALUES (?,?,?,now()-interval '1 day',CAST(? AS TEXT))
      """, blockId, deviceId, userId, "{\"name\":\"Sector\",\"unit\":\"" + unit + "\",\"areaHa\":2,\"maxAgeHours\":24}");
  }

  private void addHistory(long userId, long fieldId, long sectorId, String code) {
    irrigationPlan(userId, sectorId);
    long blockId = block(fieldId, code);
    harvest(userId, fieldId, blockId, "2026-10-01T12:00:00Z", 40, "kg", "Cosecha");
    queries.execute("INSERT INTO crop_cycle(created_by,block_id,code,crop,variety,planned_planting_from,planned_planting_to) VALUES (?,?,?,'Banano','Cavendish',DATE '2026-01-01',DATE '2026-01-15')",
      userId, blockId, "CICLO-" + code);
    long analysisId = queries.insert("""
      INSERT INTO soil_analysis(created_by,block_id,sampled_on,details) VALUES (?,?,DATE '2026-01-10',
        '{"sampleType":"SOIL","results":[{"nutrient":"PH","value":5.8,"unit":"PH","method":"Agua"}]}')
      """, userId, blockId);
    queries.execute("INSERT INTO fertilization_plan(block_id,analysis_id,details,total_quantity,created_by) VALUES (?,?,'{}',10,?)",
      blockId, analysisId, userId);
  }

  private long countListingQueries(long farmId) {
    var statistics = factory.unwrap(SessionFactory.class).getStatistics();
    statistics.setStatisticsEnabled(true);
    entityManager.flush();
    entityManager.clear();
    statistics.clear();
    analytics.map(farmId, null);
    planting.list(farmId);
    fertilization.list(farmId);
    irrigation.list(farmId);
    return statistics.getPrepareStatementCount();
  }

  private BigDecimal actualVolume(long farmId, LocalDate day) {
    var summary = (Map<?, ?>) analytics.waterUsage(farmId, day, day).get("summary");
    return new BigDecimal(summary.get("actualVolumeM3").toString());
  }

  private Map<?, ?> properties(long farmId, int index) {
    var features = (List<?>) analytics.map(farmId, null).get("features");
    return (Map<?, ?>) ((Map<?, ?>) features.get(index)).get("properties");
  }

  private long signIn() {
    var user = users.register(new AuthDtos.RegisterRequest("Analítica QA", "analytics-" + UUID.randomUUID() + "@test.local", "Password123!"));
    SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, List.of()));
    return user.id();
  }

  private long farm(long userId) {
    long farmId = queries.insert("INSERT INTO farm(name) VALUES ('Analítica QA')");
    queries.execute("INSERT INTO farm_membership VALUES (?,?,'ADMIN')", farmId, userId);
    return farmId;
  }

  private long field(long farmId) {
    return queries.insert("INSERT INTO field(farm_id,name,geom) VALUES (?,'Campo QA',ST_MakeEnvelope(-75,4,-74.9,4.1,4326))", farmId);
  }

  private long block(long fieldId, String code) {
    return queries.insert("INSERT INTO block(field_id,code,crop,geom,area_ha) SELECT id,?,'Banano',geom,2 FROM field WHERE id=?", code, fieldId);
  }

  private void harvest(long userId, long fieldId, Long blockId, String recordedAt, double quantity, String unit, String stage) {
    queries.execute("""
      INSERT INTO crop_monitoring_record(record_type,recorded_at,created_by_user_id,field_id,block_id,harvested_quantity,yield_unit,growth_stage)
      VALUES ('HARVEST',CAST(? AS TIMESTAMPTZ),?,?,?,?,?,?)
      """, recordedAt, userId, fieldId, blockId, quantity, unit, stage);
  }

  private long sector(long userId, long blockId) {
    return queries.insert("""
      INSERT INTO irrigation_sector(block_id,details,created_by) VALUES (?,'{"name":"Sector QA","unit":"KPA","areaHa":10}',?)
      """, blockId, userId);
  }

  private long irrigationPlan(long userId, long sectorId) {
    return queries.insert("""
      INSERT INTO irrigation_plan(sector_id,details,scheduled_on,created_by)
      VALUES (?,'{"scheduledOn":"2026-01-10","volumeM3":7}','2026-01-10',?)
      """, sectorId, userId);
  }

  private long event(long userId, long sectorId) {
    return queries.insert("""
      INSERT INTO field_event(event_type,occurred_at,created_by_user_id,block_id)
      SELECT 'IRRIGATION_EVENT',now(),?,block_id FROM irrigation_sector WHERE id=?
      """, userId, sectorId);
  }
}
