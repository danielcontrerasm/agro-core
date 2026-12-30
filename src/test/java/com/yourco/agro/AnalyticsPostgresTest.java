package com.yourco.agro;

import com.yourco.agro.analytics.AnalyticsService;
import com.yourco.agro.auth.AuthDtos;
import com.yourco.agro.auth.UserService;
import com.yourco.agro.persistence.JpaSql;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Transactional
class AnalyticsPostgresTest {
  @Autowired AnalyticsService analytics;
  @Autowired UserService users;
  @Autowired JpaSql queries;

  @Test void dashboardTotalsMatchTheDatabaseAggregatesIncludingFieldLevelRecordsAndDecimalCasts() {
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

      var former = queries.row("""
        SELECT COUNT(DISTINCT b.id) AS blocks,
          COALESCE(SUM(CASE WHEN r.record_type = 'IRRIGATION' THEN r.water_volume ELSE 0 END), 0) AS water_volume,
          COALESCE(SUM(CASE WHEN r.record_type = 'HARVEST' THEN r.harvested_quantity ELSE 0 END), 0) AS harvested_quantity,
          COUNT(CASE WHEN r.record_type = 'HEALTH_OBSERVATION' THEN 1 END) AS health_observations
        FROM block b JOIN field f ON f.id = b.field_id
        LEFT JOIN crop_monitoring_record r ON r.block_id = b.id OR (r.block_id IS NULL AND r.field_id = f.id)
        WHERE f.farm_id = ?
        """, farmId);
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
      assertThat(dashboard.get("blocks")).isEqualTo(former.get("blocks"));
      assertThat(dashboard.get("harvested_quantity")).isEqualTo(former.get("harvested_quantity"));
      assertThat(dashboard.get("health_observations")).isEqualTo(former.get("health_observations"));
      assertThat(dashboard.get("fertilizer_quantity")).isEqualTo(formerFertilizer);
      assertThat(List.copyOf(dashboard.keySet())).startsWith("blocks", "water_volume", "harvested_quantity",
        "health_observations", "fertilizer_quantity", "openAlerts", "connectedDevices");
      assertThat(dashboard.get("water_volume")).isEqualTo(new BigDecimal("0"));
      assertThat(dashboard.get("openAlerts")).isEqualTo(0L);
    } finally {
      SecurityContextHolder.clearContext();
    }
  }
}
