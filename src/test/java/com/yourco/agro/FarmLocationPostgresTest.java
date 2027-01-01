package com.yourco.agro;

import com.yourco.agro.auth.AuthDtos;
import com.yourco.agro.auth.UserService;
import com.yourco.agro.persistence.JpaSql;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class FarmLocationPostgresTest {
  @Autowired MockMvc mvc;
  @Autowired JpaSql queries;
  @Autowired UserService users;

  private long userId;
  private long farmId;
  private long fieldId;
  private long blockId;
  private UsernamePasswordAuthenticationToken manager;

  @BeforeEach
  void seed() {
    var user = users.register(new AuthDtos.RegisterRequest("Administración QA", "location-" + UUID.randomUUID() + "@example.com", "test-password-123"));
    userId = user.id();
    manager = UsernamePasswordAuthenticationToken.authenticated(user, null, List.of());
    farmId = queries.insert("INSERT INTO farm(name) VALUES ('Finca QA de ubicaciones')");
    queries.execute("INSERT INTO farm_membership VALUES (?, ?, 'ADMIN')", farmId, userId);
    fieldId = queries.insert("INSERT INTO field(farm_id, name, geom) VALUES (?, 'Campo QA', ST_MakeEnvelope(-75, 4, -74.99, 4.01, 4326))", farmId);
    blockId = queries.insert("INSERT INTO block(field_id, code, geom, area_ha) SELECT id, 'U-A', geom, 10 FROM field WHERE id = ?", fieldId);
  }

  @AfterEach
  void deleteFixtures() {
    queries.execute("DELETE FROM field_event WHERE created_by_user_id = ?", userId);
    queries.execute("DELETE FROM farm_task WHERE farm_id = ?", farmId);
    queries.execute("DELETE FROM farm WHERE id = ?", farmId);
    queries.execute("DELETE FROM app_user WHERE id = ?", userId);
  }

  @ParameterizedTest
  @ValueSource(strings = {
    "INSERT INTO crop_monitoring_record(record_type, recorded_at, created_by_user_id, block_id, harvested_quantity, yield_unit) VALUES ('HARVEST', now(), ?, ?, 100, 'kg')",
    "INSERT INTO crop_cycle(created_by, block_id, code, crop, variety, planned_planting_from, planned_planting_to) VALUES (?, ?, 'CICLO-U', 'Banano', 'Cavendish', DATE '2026-01-01', DATE '2026-01-15')",
    "INSERT INTO soil_analysis(created_by, block_id, sampled_on, details) VALUES (?, ?, DATE '2026-01-10', '{}')",
    "INSERT INTO farm_task(assignee_id, created_by_user_id, block_id, farm_id, title, activity, scheduled_date, scheduled_time, priority, instructions) SELECT u.id, u.id, b.id, f.farm_id, 'Tarea QA', 'scouting', DATE '2026-01-10', TIME '08:00', 'Media', 'Revisar' FROM app_user u, block b JOIN field f ON f.id = b.field_id WHERE u.id = ? AND b.id = ?"
  })
  void deleteLocationRejectsABlockWithHistoryAndKeepsIt(String record) throws Exception {
    queries.execute(record, userId, blockId);

    for (String location : List.of("blocks/" + blockId, "fields/" + fieldId)) {
      mvc.perform(delete("/api/v1/" + location).with(authentication(manager)).with(csrf()))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.detail").value("La ubicación tiene registros históricos y debe conservarse."));
    }
    assertThat(queries.value("SELECT count(*) FROM block WHERE id = ?", Long.class, blockId)).isOne();
  }

  @Test
  void deleteLocationRemovesABlockAndAFieldWithoutHistory() throws Exception {
    mvc.perform(delete("/api/v1/blocks/" + blockId).with(authentication(manager)).with(csrf())).andExpect(status().isOk());
    mvc.perform(delete("/api/v1/fields/" + fieldId).with(authentication(manager)).with(csrf())).andExpect(status().isOk());

    assertThat(queries.value("SELECT count(*) FROM field WHERE id = ?", Long.class, fieldId)).isZero();
  }

  @Test
  void listLocationsWithoutAParentReturnsOnlyTheUsersFarms() throws Exception {
    mvc.perform(get("/api/v1/fields").with(authentication(manager))).andExpect(status().isOk())
      .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].id").value(fieldId));
    mvc.perform(get("/api/v1/blocks").with(authentication(manager))).andExpect(status().isOk())
      .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].id").value(blockId));
    mvc.perform(get("/api/v1/rows").with(authentication(manager))).andExpect(status().isOk())
      .andExpect(jsonPath("$.length()").value(0));
  }

  @ParameterizedTest
  @ValueSource(strings = {
    "INSERT INTO sensor_reading(device_id, recorded_at, soil_moisture) SELECT d.id, now(), 20 FROM sensor_device d WHERE d.block_id = ?",
    "INSERT INTO sensor_alert(rule_id, reading_id, farm_id, metric, value, severity, message) SELECT r.id, s.id, r.farm_id, r.metric, 20, r.severity, r.message FROM alert_rule r, sensor_reading s JOIN sensor_device d ON d.id = s.device_id WHERE r.block_id = ? AND d.block_id IS NULL AND d.farm_id = r.farm_id",
    "INSERT INTO irrigation_infrastructure(farm_id, block_id, asset_type, code, created_by) SELECT f.farm_id, b.id, 'PUMP', 'BOMBA-QA', m.user_id FROM block b JOIN field f ON f.id = b.field_id JOIN farm_membership m ON m.farm_id = f.farm_id WHERE b.id = ?"
  })
  void deleteLocationRejectsABlockWithSensorOrIrrigationRecords(String record) throws Exception {
    queries.execute("INSERT INTO sensor_device(farm_id, block_id, name, device_key) VALUES (?, ?, 'Sensor QA', ?)", farmId, blockId, UUID.randomUUID().toString());
    queries.execute("INSERT INTO sensor_reading(device_id, recorded_at, soil_moisture) VALUES (?, now(), 20)",
      queries.insert("INSERT INTO sensor_device(farm_id, name, device_key) VALUES (?, 'Sensor de la finca', ?)", farmId, UUID.randomUUID().toString()));
    queries.execute("INSERT INTO alert_rule(farm_id, block_id, metric, operator, threshold, severity, message) VALUES (?, ?, 'SOIL_MOISTURE', 'LT', 30, 'WARNING', 'Suelo seco')", farmId, blockId);
    assertThat(queries.execute(record, blockId)).isOne();

    for (String location : List.of("blocks/" + blockId, "fields/" + fieldId)) {
      mvc.perform(delete("/api/v1/" + location).with(authentication(manager)).with(csrf())).andExpect(status().isConflict());
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {
    "INSERT INTO field_event(event_type, occurred_at, created_by_user_id, block_id, row_id) VALUES ('IRRIGATION_EVENT', now(), ?, ?, ?)",
    "INSERT INTO crop_monitoring_record(record_type, recorded_at, created_by_user_id, block_id, row_id, harvested_quantity, yield_unit) VALUES ('HARVEST', now(), ?, ?, ?, 100, 'kg')",
    "INSERT INTO crop_cycle(created_by, block_id, row_id, code, crop, variety, planned_planting_from, planned_planting_to) VALUES (?, ?, ?, 'CICLO-S', 'Banano', 'Cavendish', DATE '2026-01-01', DATE '2026-01-15')",
    "INSERT INTO phytosanitary_inspection(created_by_user_id, block_id, row_id, problem_code, inspected_at, inspected_plants, affected_plants, symptoms, severity_percent, severity_method, next_visit) SELECT ?, ?, ?, min(code), now(), 10, 1, 'Manchas', 5, 'Visual', DATE '2026-01-17' FROM phytosanitary_problem"
  })
  void deleteRowRejectsARowWithHistoryAndKeepsItsLocation(String record) throws Exception {
    long rowId = insertRow();
    queries.execute(record, userId, blockId, rowId);

    mvc.perform(delete("/api/v1/rows/" + rowId).with(authentication(manager)).with(csrf()))
      .andExpect(status().isConflict())
      .andExpect(jsonPath("$.detail").value("La ubicación tiene registros históricos y debe conservarse."));

    assertThat(queries.value("SELECT count(*) FROM row_line WHERE id = ?", Long.class, rowId)).isOne();
  }

  @Test
  void deleteRowRemovesARowWithoutHistory() throws Exception {
    long rowId = insertRow();

    mvc.perform(delete("/api/v1/rows/" + rowId).with(authentication(manager)).with(csrf())).andExpect(status().isOk());

    assertThat(queries.value("SELECT count(*) FROM row_line WHERE id = ?", Long.class, rowId)).isZero();
  }

  @Test
  void createBlockRejectsABlockOutsideItsField() throws Exception {
    String partlyOutside = square(-74.995, 4, -74.985, 4.005);
    createBlock("FUERA", partlyOutside).andExpect(status().isBadRequest())
      .andExpect(jsonPath("$.detail").value("El bloque debe quedar dentro del contorno de su campo."));
    assertThat(blockCount()).isOne();
  }

  @Test
  void createBlockRejectsAnOverlapAndAcceptsASharedBorder() throws Exception {
    queries.execute("UPDATE block SET geom = ST_MakeEnvelope(-75, 4, -74.995, 4.01, 4326) WHERE id = ?", blockId);

    createBlock("ENCIMA", square(-74.996, 4, -74.99, 4.01)).andExpect(status().isConflict())
      .andExpect(jsonPath("$.detail").value("El bloque se superpone con el bloque U-A."));
    createBlock("JUNTO", square(-74.995, 4, -74.99, 4.01)).andExpect(status().isOk());
    assertThat(blockCount()).isEqualTo(2);
  }

  @Test
  void createBlockAcceptsDiagonalBordersRoundedToSixDecimals() throws Exception {
    queries.execute("DELETE FROM block WHERE id = ?", blockId);
    String diagonalField = "POLYGON((-75 4,-74.993 4.003,-74.993 4.01,-75 4.01,-75 4))";
    queries.execute("UPDATE field SET geom = ST_GeomFromText('" + diagonalField + "', 4326) WHERE id = ?", fieldId);

    // The border passes through 4.001714286 at this longitude.
    createBlock("METRO", "[[[-75,4],[-74.996,4.001704],[-74.996,4.01],[-75,4.01]]]").andExpect(status().isBadRequest());
    createBlock("BORDE", "[[[-75,4],[-74.996,4.001714],[-74.996,4.01],[-75,4.01]]]").andExpect(status().isOk());

    queries.execute("UPDATE field SET geom = ST_MakeEnvelope(-75, 4, -74.993, 4.01, 4326) WHERE id = ?", fieldId);
    queries.execute("UPDATE block SET geom = ST_GeomFromText('" + diagonalField + "', 4326) WHERE field_id = ?", fieldId);
    createBlock("ENCIMA", "[[[-75,4],[-74.993,4],[-74.993,4.003],[-74.997,4.001296]]]").andExpect(status().isConflict());
    createBlock("VECINO", "[[[-75,4],[-74.993,4],[-74.993,4.003],[-74.997,4.001286]]]").andExpect(status().isOk());
  }

  @Test
  void createBlockAcceptsANeighborOfAnOldSelfCrossingBlock() throws Exception {
    queries.execute("UPDATE block SET geom = ST_GeomFromText('POLYGON((-75 4,-74.996 4.01,-74.996 4,-75 4.01,-75 4))', 4326) WHERE id = ?", blockId);

    createBlock("LIBRE", square(-74.995, 4, -74.99, 4.01)).andExpect(status().isOk());
    createBlock("ENCIMA", square(-74.9965, 4, -74.9955, 4.01)).andExpect(status().isConflict());
  }

  @ParameterizedTest
  @ValueSource(strings = {"null", "[]", "[null]", "[[[-75,4],[-74.99,4]]]", "[[[-75,4],[-74.99,4],[null,4.01]]]", "[[[-75,4],[-74.99,4],[-74.99]]]",
    "[[[-75,4],[-74.99,4],[-74.99,95]]]", "[[[-75,4],[-74.99,4.01],[-74.99,4],[-75,4.01]]]", "[[[-75,4],[-74.99,4],[-74.98,4]]]"})
  void createLocationRejectsAnInvalidPolygon(String coordinates) throws Exception {
    createBlock("INVALIDO", coordinates).andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").isNotEmpty());
    create("fields", "{\"farmId\":%d,\"name\":\"Campo inválido\",\"polygon\":{\"coordinates\":%s}}".formatted(farmId, coordinates))
      .andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").isNotEmpty());
  }

  @ParameterizedTest
  @ValueSource(strings = {"U-A", "u-a", " U-A "})
  void createBlockRejectsARepeatedCode(String code) throws Exception {
    queries.execute("UPDATE block SET geom = ST_MakeEnvelope(-75, 4, -74.995, 4.01, 4326) WHERE id = ?", blockId);

    createBlock(code, square(-74.995, 4, -74.99, 4.01)).andExpect(status().isConflict())
      .andExpect(jsonPath("$.detail").value("Ya existe un bloque con ese código en el campo."));
    assertThat(blockCount()).isOne();
  }

  @Test
  void createRowRejectsARepeatedCode() throws Exception {
    insertRow();

    for (String code : List.of("S-1", "s-1 ")) {
      create("rows", rowBody(code))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.detail").value("Ya existe un surco con ese código en el bloque."));
    }
  }

  @Test
  void simultaneousBlocksWithTheSameShapeAreCreatedOnce() throws Exception {
    queries.execute("UPDATE block SET geom = ST_MakeEnvelope(-75, 4, -74.995, 4.01, 4326) WHERE id = ?", blockId);
    var barrier = new CyclicBarrier(2);
    var executor = Executors.newFixedThreadPool(2);
    try {
      var requests = List.of("N-1", "N-2").stream().<Callable<Integer>>map(code -> () -> {
        barrier.await();
        return createBlock(code, square(-74.995, 4, -74.99, 4.01)).andReturn().getResponse().getStatus();
      }).toList();
      var statuses = executor.invokeAll(requests).stream().map(FarmLocationPostgresTest::result).sorted().toList();
      assertThat(statuses).containsExactly(200, 409);
    } finally {
      executor.shutdownNow();
    }
    assertThat(blockCount()).isEqualTo(2);
  }

  @Test
  void simultaneousRowsWithTheSameCodeAreCreatedOnce() throws Exception {
    var barrier = new CyclicBarrier(2);
    var executor = Executors.newFixedThreadPool(2);
    try {
      var requests = List.of("S-1", " s-1").stream().<Callable<Integer>>map(code -> () -> {
        barrier.await();
        return create("rows", rowBody(code)).andReturn().getResponse().getStatus();
      }).toList();
      var statuses = executor.invokeAll(requests).stream().map(FarmLocationPostgresTest::result).sorted().toList();
      assertThat(statuses).containsExactly(200, 409);
    } finally {
      executor.shutdownNow();
    }
    assertThat(queries.value("SELECT count(*) FROM row_line WHERE block_id = ?", Long.class, blockId)).isOne();
  }

  @ParameterizedTest
  @ValueSource(strings = {"WORKER", "AGRONOMIST", "OTHER_FARM"})
  void onlyManagersOfTheFarmCreateAndDeleteLocations(String role) throws Exception {
    long rowId = insertRow();
    long otherFarmId = queries.insert("INSERT INTO farm(name) VALUES ('Otra finca QA')");
    try {
      if (role.equals("OTHER_FARM")) {
        queries.execute("UPDATE farm_membership SET farm_id = ? WHERE user_id = ?", otherFarmId, userId);
      } else {
        queries.execute("UPDATE farm_membership SET role = ? WHERE user_id = ?", role, userId);
      }

      createBlock("NUEVO", square(-74.995, 4, -74.99, 4.01)).andExpect(status().isForbidden());
      create("rows", rowBody("S-2")).andExpect(status().isForbidden());
      for (String location : List.of("rows/" + rowId, "blocks/" + blockId, "fields/" + fieldId)) {
        mvc.perform(delete("/api/v1/" + location).with(authentication(manager)).with(csrf())).andExpect(status().isForbidden());
      }
      assertThat(blockCount()).isOne();
      assertThat(queries.value("SELECT count(*) FROM row_line WHERE block_id = ?", Long.class, blockId)).isOne();
    } finally {
      queries.execute("DELETE FROM farm WHERE id = ?", otherFarmId);
    }
  }

  private String rowBody(String code) {
    return "{\"blockId\":%d,\"rowCode\":\"%s\",\"line\":{\"coordinates\":[[-75,4],[-74.99,4.01]]}}".formatted(blockId, code);
  }

  private static int result(Future<Integer> request) {
    try {
      return request.get();
    } catch (Exception exception) {
      throw new IllegalStateException(exception);
    }
  }

  private long insertRow() {
    return queries.insert("INSERT INTO row_line(block_id, row_code, geom) VALUES (?, 'S-1', ST_GeomFromText('LINESTRING(-75 4, -74.99 4.01)', 4326))", blockId);
  }

  private long blockCount() {
    return queries.value("SELECT count(*) FROM block WHERE field_id = ?", Long.class, fieldId);
  }

  private static String square(double west, double south, double east, double north) {
    return "[[[%1$s,%2$s],[%3$s,%2$s],[%3$s,%4$s],[%1$s,%4$s]]]".formatted(west, south, east, north);
  }

  private ResultActions createBlock(String code, String coordinates) throws Exception {
    return create("blocks", "{\"fieldId\":%d,\"code\":\"%s\",\"polygon\":{\"coordinates\":%s}}".formatted(fieldId, code, coordinates));
  }

  private ResultActions create(String resource, String body) throws Exception {
    return mvc.perform(post("/api/v1/" + resource).with(authentication(manager)).with(csrf())
      .contentType("application/json").content(body));
  }
}
