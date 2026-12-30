package com.yourco.agro;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yourco.agro.auth.AuthDtos;
import com.yourco.agro.auth.UserService;
import com.yourco.agro.persistence.JpaSql;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Runs the monitoring plan and alert queries against PostgreSQL; the API test covers the rules on H2. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class InspectionMonitoringPostgresTest {
  private static final String PLANS = "/api/v1/inspection-monitoring/plans";
  private static final String ALERTS = "/api/v1/inspection-monitoring/alerts";

  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;
  @Autowired JpaSql queries;
  @Autowired UserService users;

  private LocalDate today;
  private long farmId;
  private long blockId;
  private long otherBlockId;
  private long rowId;
  private UsernamePasswordAuthenticationToken worker;
  private UsernamePasswordAuthenticationToken supervisor;

  @BeforeEach
  void seed() {
    today = LocalDate.now(ZoneOffset.UTC);
    worker = login(users.register(new AuthDtos.RegisterRequest("Operario QA", "monitor-" + UUID.randomUUID() + "@example.com", "test-password-123")));
    supervisor = login(users.register(new AuthDtos.RegisterRequest("Supervisora QA", "monitor-" + UUID.randomUUID() + "@example.com", "test-password-123")));
    farmId = queries.insert("INSERT INTO farm(name) VALUES ('Finca QA de monitoreo')");
    queries.execute("INSERT INTO farm_membership VALUES (?, ?, 'WORKER'), (?, ?, 'SUPERVISOR')",
      farmId, userId(worker), farmId, userId(supervisor));
    long fieldId = queries.insert("""
      INSERT INTO field(farm_id, name, geom) VALUES (?, 'Campo QA', ST_MakeEnvelope(-75, 4, -74.99, 4.01, 4326))
      """, farmId);
    blockId = queries.insert("INSERT INTO block(field_id, code, geom, area_ha) SELECT id, 'M-A', geom, 10 FROM field WHERE id = ?", fieldId);
    otherBlockId = queries.insert("INSERT INTO block(field_id, code, geom, area_ha) SELECT id, 'M-B', geom, 20 FROM field WHERE id = ?", fieldId);
    rowId = queries.insert("""
      INSERT INTO row_line(block_id, row_code, geom) VALUES (?, 'S-M', ST_GeomFromText('LINESTRING(-75 4.005, -74.99 4.005)', 4326))
      """, blockId);
  }

  @Test
  void plansMatchTheLatestValidVisitOfTheirBlockAndProblem() throws Exception {
    LocalDate start = today.minusDays(14);
    write(post(PLANS), supervisor, plan(start, blockId, 7, 30)).andExpect(status().isCreated())
      .andExpect(jsonPath("nextDueDate").value(start.toString())).andExpect(jsonPath("overdue").value(true));

    long last = visit(blockId, null, "WEEVILS", today.minusDays(10), 20);
    visit(blockId, null, "SIGATOKA", today, 20);
    visit(otherBlockId, null, "WEEVILS", today, 20);
    plans().andExpect(jsonPath("$[0].lastInspectionId").value(last)).andExpect(jsonPath("$[0].overdue").value(true));

    long rowVisit = visit(blockId, rowId, "WEEVILS", today, 1);
    plans().andExpect(jsonPath("$[0].lastInspectionId").value(rowVisit))
      .andExpect(jsonPath("$[0].nextDueDate").value(today.plusDays(7).toString()))
      .andExpect(jsonPath("$[0].overdue").value(false));

    write(post("/api/v1/inspections/" + rowVisit + "/cancel"), supervisor, Map.of("version", 0, "reason", "Duplicada"))
      .andExpect(status().isOk());
    plans().andExpect(jsonPath("$[0].lastInspectionId").value(last))
      .andExpect(jsonPath("$[0].nextDueDate").value(today.minusDays(7).toString()));
  }

  @Test
  void visitsAtTheThresholdRaiseOneAlertWithoutRetroactiveAlerts() throws Exception {
    long priorVisit = visit(blockId, null, "WEEVILS", today.minusDays(3), 20);
    long plan = identifier(write(post(PLANS), supervisor, plan(today.minusDays(4), blockId, 7, 25))
      .andExpect(status().isCreated()).andExpect(jsonPath("lastInspectionId").value(priorVisit)));
    visit(blockId, null, "WEEVILS", today, 4);
    alerts().andExpect(jsonPath("$.length()").value(0));

    long trigger = visit(blockId, null, "WEEVILS", today, 5);
    alerts().andExpect(jsonPath("$.length()").value(1))
      .andExpect(jsonPath("$[0].planId").value(plan)).andExpect(jsonPath("$[0].inspectionId").value(trigger))
      .andExpect(jsonPath("$[0].incidencePercent").value(25)).andExpect(jsonPath("$[0].thresholdPercent").value(25))
      .andExpect(jsonPath("$[0].status").value("OPEN"));
    write(post(PLANS), supervisor, plan(today, blockId, 7, 25)).andExpect(status().isConflict());
  }

  private ResultActions plans() throws Exception {
    return mvc.perform(get(PLANS).param("farmId", String.valueOf(farmId)).with(authentication(worker))).andExpect(status().isOk());
  }

  private ResultActions alerts() throws Exception {
    return mvc.perform(get(ALERTS).param("farmId", String.valueOf(farmId)).with(authentication(worker))).andExpect(status().isOk());
  }

  private long visit(long block, Long row, String problem, LocalDate day, int affected) throws Exception {
    var payload = new HashMap<String, Object>(Map.of(
      "blockId", block, "problemCode", problem, "inspectedAt", day.atStartOfDay().toInstant(ZoneOffset.UTC),
      "inspectedPlants", 20, "affectedPlants", affected, "affectedAreaHa", 0.1,
      "symptoms", "Observación de prueba", "severityPercent", 2, "severityMethod", "Evaluación visual",
      "nextVisit", day.plusDays(7)));
    if (row != null) payload.put("rowId", row);
    return identifier(write(post("/api/v1/inspections"), worker, payload).andExpect(status().isOk()));
  }

  private Map<String, Object> plan(LocalDate start, long block, int interval, Number threshold) {
    return Map.of("farmId", farmId, "blockId", block, "problemCode", "WEEVILS", "startDate", start,
      "intervalDays", interval, "incidenceThresholdPercent", threshold);
  }

  private ResultActions write(MockHttpServletRequestBuilder request, UsernamePasswordAuthenticationToken user,
                              Map<String, ?> payload) throws Exception {
    return mvc.perform(request.with(authentication(user)).with(csrf())
      .contentType("application/json").content(json.writeValueAsString(payload)));
  }

  private long identifier(ResultActions actions) throws Exception {
    return json.readTree(actions.andReturn().getResponse().getContentAsString()).get("id").asLong();
  }

  private static UsernamePasswordAuthenticationToken login(AuthDtos.User user) {
    return UsernamePasswordAuthenticationToken.authenticated(user, null, List.of());
  }

  private static long userId(UsernamePasswordAuthenticationToken login) {
    return ((AuthDtos.User) login.getPrincipal()).id();
  }
}
