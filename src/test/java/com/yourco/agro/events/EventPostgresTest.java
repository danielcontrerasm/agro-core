package com.yourco.agro.events;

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
@Transactional
class EventPostgresTest {
  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;
  @Autowired UserService users;

  @Test
  void deleteRemovesAnUntracedEventAndKeepsTheEventJsonWithoutTheObservationVersion() throws Exception {
    var user = users.register(new AuthDtos.RegisterRequest("Event operator", UUID.randomUUID() + "@example.com", "test-password-123"));
    var login = UsernamePasswordAuthenticationToken.authenticated(user, null, List.of());
    var farm = create("farms", Map.of("name", "Event deletion farm"), login);
    var polygon = Map.of("coordinates", List.of(List.of(List.of(-74.1, 10.5), List.of(-74.11, 10.5), List.of(-74.11, 10.51))));
    var field = create("fields", Map.of("farmId", farm.get("id").asLong(), "name", "North", "polygon", polygon), login);
    var block = create("blocks", Map.of("fieldId", field.get("id").asLong(), "code", "A", "polygon", polygon), login);
    var event = create("events", Map.of("eventType", "IRRIGATION_EVENT", "occurredAt", "2026-10-16T12:00:00Z",
      "blockId", block.get("id").asLong()), login);
    assertThat(event.has("legacyObservationVersion")).isFalse();

    mvc.perform(delete("/api/v1/events/" + event.get("id").asLong()).with(authentication(login)).with(csrf()))
      .andExpect(status().isOk());

    mvc.perform(get("/api/v1/events").param("farmId", farm.get("id").asText()).with(authentication(login)))
      .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
  }

  private JsonNode create(String resource, Map<String, ?> payload, UsernamePasswordAuthenticationToken login) throws Exception {
    var result = mvc.perform(post("/api/v1/" + resource).with(authentication(login)).with(csrf())
        .contentType("application/json").content(json.writeValueAsString(payload)))
      .andExpect(status().isOk()).andReturn();
    return json.readTree(result.getResponse().getContentAsString());
  }
}
