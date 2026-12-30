package com.yourco.agro.telemetry;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yourco.agro.auth.AuthDtos;
import com.yourco.agro.auth.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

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

  private JsonNode create(String resource, Map<String, ?> payload, UsernamePasswordAuthenticationToken login) throws Exception {
    var result = mvc.perform(post("/api/v1/" + resource).with(authentication(login)).with(csrf())
        .contentType("application/json").content(json.writeValueAsString(payload)))
      .andExpect(status().isOk()).andReturn();
    return json.readTree(result.getResponse().getContentAsString());
  }
}
