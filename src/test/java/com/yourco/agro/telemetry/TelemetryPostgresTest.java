package com.yourco.agro.telemetry;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yourco.agro.auth.AuthDtos;
import com.yourco.agro.auth.UserService;
import com.yourco.agro.persistence.JpaSql;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class TelemetryPostgresTest {
  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;
  @Autowired UserService users;
  @Autowired JpaSql queries;
  @Autowired SensorReadingRepository readings;

  @Test
  void acknowledgeMovesTheAlertOutOfTheOpenList() throws Exception {
    var user = users.register(new AuthDtos.RegisterRequest("Sensor operator", UUID.randomUUID() + "@example.com", "test-password-123"));
    var login = UsernamePasswordAuthenticationToken.authenticated(user, null, List.of());
    long farmId = create("farms", Map.of("name", "Telemetry acknowledge farm"), login).get("id").asLong();
    var sensor = create("sensors", Map.of("farmId", farmId, "name", "Soil sensor", "deviceKey", UUID.randomUUID().toString()), login);
    create("alert-rules", Map.of("farmId", farmId, "metric", "SOIL_MOISTURE", "operator", "LT",
      "threshold", 20.0, "severity", "WARNING", "message", "Check the soil reading"), login);
    create("sensors/" + sensor.get("id").asText() + "/readings",
      Map.of("recordedAt", "2026-10-16T12:00:00Z", "soilMoisture", 16.0), login);
    var alerts = json.readTree(mvc.perform(get("/api/v1/alerts").param("farmId", Long.toString(farmId))
        .with(authentication(login)))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$[0].rule_id").isNumber())
      .andExpect(jsonPath("$[0].metric").value("SOIL_MOISTURE"))
      .andExpect(jsonPath("$[0].value").value(16.0))
      .andExpect(jsonPath("$[0].created_at").isString())
      .andReturn().getResponse().getContentAsString());

    mvc.perform(post("/api/v1/alerts/" + alerts.get(0).get("id").asLong() + "/acknowledge")
        .with(authentication(login)).with(csrf()))
      .andExpect(status().isOk());

    mvc.perform(get("/api/v1/alerts").param("farmId", Long.toString(farmId)).param("status", "OPEN")
        .with(authentication(login)))
      .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    mvc.perform(get("/api/v1/alerts").param("farmId", Long.toString(farmId)).param("status", "ACKNOWLEDGED")
        .with(authentication(login)))
      .andExpect(status().isOk()).andExpect(jsonPath("$[0].status").value("ACKNOWLEDGED"));
  }

  @Test
  void findLatestInBlocksReturnsTheNewestReadingOfEachDevice() {
    long farmId = queries.insert("INSERT INTO farm(name) VALUES ('Finca de sensores')");
    long fieldId = queries.insert(
      "INSERT INTO field(farm_id,name,geom) VALUES (?,'Norte',ST_MakeEnvelope(-75,4,-74.9,4.1,4326))", farmId);
    long blockId = block(fieldId, "A");
    long otherBlockId = block(fieldId, "B");
    long first = device(farmId, blockId);
    long second = device(farmId, blockId);
    device(farmId, blockId);
    long elsewhere = device(farmId, otherBlockId);
    // The newest reading was not the last one inserted.
    long newest = reading(first, "2026-10-16T12:00:00Z");
    reading(first, "2026-10-15T12:00:00Z");
    // Two readings share the instant: the last one inserted wins.
    reading(second, "2026-10-14T12:00:00Z");
    long lastOfTie = reading(second, "2026-10-14T12:00:00Z");
    reading(elsewhere, "2026-10-17T12:00:00Z");

    assertThat(readings.findLatestInBlocks(List.of(blockId))).extracting(SensorReading::getId)
      .containsExactlyInAnyOrder(newest, lastOfTie);
  }

  @Test
  void findLatestInBlocksIgnoresAStoredReadingDatedInTheFuture() {
    long farmId = queries.insert("INSERT INTO farm(name) VALUES ('Finca de sensores')");
    long fieldId = queries.insert(
      "INSERT INTO field(farm_id,name,geom) VALUES (?,'Norte',ST_MakeEnvelope(-75,4,-74.9,4.1,4326))", farmId);
    long blockId = block(fieldId, "A");
    long sensorId = device(farmId, blockId);
    long current = reading(sensorId, "2026-10-16T12:00:00Z");
    reading(sensorId, "2099-01-01T00:00:00Z");

    assertThat(readings.findLatestInBlocks(List.of(blockId))).extracting(SensorReading::getId).containsExactly(current);
  }

  @Test
  void ingestRejectsAFutureReadingAndToleratesASlightlyFastClock() throws Exception {
    var user = users.register(new AuthDtos.RegisterRequest("Sensor operator", UUID.randomUUID() + "@example.com", "test-password-123"));
    var login = UsernamePasswordAuthenticationToken.authenticated(user, null, List.of());
    long farmId = create("farms", Map.of("name", "Telemetry clock farm"), login).get("id").asLong();
    var sensor = create("sensors", Map.of("farmId", farmId, "name", "Soil sensor", "deviceKey", UUID.randomUUID().toString()), login);
    String path = "sensors/" + sensor.get("id").asText() + "/readings";

    create(path, Map.of("recordedAt", Instant.now().plus(Duration.ofMinutes(2)).toString(), "airTemperature", 27.0), login);
    postReading(path, Instant.now().plus(Duration.ofMinutes(10)).toString(), login).andExpect(status().isBadRequest());

    assertThat(queries.value("SELECT COUNT(*) FROM sensor_reading WHERE device_id=?", Long.class, sensor.get("id").asLong()))
      .isEqualTo(1L);
  }

  @Test
  void readingsOfAMissingSensorAreNotFound() throws Exception {
    var user = users.register(new AuthDtos.RegisterRequest("Sensor operator", UUID.randomUUID() + "@example.com", "test-password-123"));
    var login = UsernamePasswordAuthenticationToken.authenticated(user, null, List.of());

    postReading("sensors/999999999/readings", "2026-10-16T12:00:00Z", login).andExpect(status().isNotFound());
    mvc.perform(get("/api/v1/sensors/999999999/readings").with(authentication(login))).andExpect(status().isNotFound());
  }

  private ResultActions postReading(String path, String recordedAt, UsernamePasswordAuthenticationToken login) throws Exception {
    return mvc.perform(post("/api/v1/" + path).with(authentication(login)).with(csrf()).contentType("application/json")
      .content(json.writeValueAsString(Map.of("recordedAt", recordedAt, "airTemperature", 27.0))));
  }

  private long block(long fieldId, String code) {
    return queries.insert("INSERT INTO block(field_id,code,crop,geom) SELECT id,?,'Banano',geom FROM field WHERE id=?", code, fieldId);
  }

  private long device(long farmId, long blockId) {
    return queries.insert("INSERT INTO sensor_device(farm_id,block_id,name,device_key) VALUES (?,?,'Sensor',?)",
      farmId, blockId, UUID.randomUUID().toString());
  }

  private long reading(long deviceId, String recordedAt) {
    return queries.insert("INSERT INTO sensor_reading(device_id,recorded_at,soil_moisture) VALUES (?,CAST(? AS TIMESTAMPTZ),30)",
      deviceId, recordedAt);
  }

  private JsonNode create(String resource, Map<String, ?> payload, UsernamePasswordAuthenticationToken login) throws Exception {
    var result = mvc.perform(post("/api/v1/" + resource).with(authentication(login)).with(csrf())
        .contentType("application/json").content(json.writeValueAsString(payload)))
      .andExpect(status().isOk()).andReturn();
    return json.readTree(result.getResponse().getContentAsString());
  }
}
