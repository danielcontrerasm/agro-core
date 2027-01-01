package com.yourco.agro;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yourco.agro.auth.AuthDtos;
import com.yourco.agro.persistence.JpaSql;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class InspectionMeasurementPostgresTest {
  private static final String INSPECTED_AT = "2025-12-01T12:00:00Z";

  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;
  @Autowired JpaSql queries;

  private AuthDtos.User worker;
  private AuthDtos.User supervisor;
  private AuthDtos.User outsider;
  private long blockId;
  private long inspectionId;

  @BeforeEach
  void createInspection() throws Exception {
    long farmId = queries.insert("INSERT INTO farm(name) VALUES ('Finca QA mediciones')");
    long otherFarmId = queries.insert("INSERT INTO farm(name) VALUES ('Otra finca QA mediciones')");
    worker = member(farmId, "WORKER");
    supervisor = member(farmId, "SUPERVISOR");
    outsider = member(otherFarmId, "ADMIN");
    long fieldId = queries.insert("""
      INSERT INTO field(farm_id, name, geom) VALUES (?, 'Campo QA', ST_MakeEnvelope(-75, 4, -74.99, 4.01, 4326))
      """, farmId);
    blockId = queries.insert("""
      INSERT INTO block(field_id, code, geom, area_ha) SELECT id, 'B-MED', geom, 10 FROM field WHERE id = ?
      """, fieldId);
    var response = send("/api/v1/inspections", worker, Map.ofEntries(Map.entry("blockId", blockId),
      Map.entry("problemCode", "WEEVILS"), Map.entry("inspectedAt", INSPECTED_AT), Map.entry("inspectedPlants", 20),
      Map.entry("affectedPlants", 5), Map.entry("affectedAreaHa", 0.5), Map.entry("symptoms", "Daño QA"),
      Map.entry("severityPercent", 10), Map.entry("severityMethod", "Visual"), Map.entry("nextVisit", "2025-12-10")))
      .andExpect(status().isOk()).andExpect(jsonPath("incidencePercent").value(25)).andReturn();
    inspectionId = json.readTree(response.getResponse().getContentAsString()).get("id").asLong();
  }

  @Test
  void equalPercentagesKeepTheirOwnUnitAndAmounts() throws Exception {
    record("AREA", "0.5", "2", null, "Recorrido del lote").andExpect(status().isCreated())
      .andExpect(header().string("Location", org.hamcrest.Matchers.startsWith(path() + "/")));
    record("LEAVES", "3", "12", null, "Hoja 3").andExpect(status().isCreated());
    list(worker).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2))
      .andExpect(jsonPath("$[0].unit").value("AREA")).andExpect(jsonPath("$[0].value").value(25))
      .andExpect(jsonPath("$[0].observedAmount").value(0.5)).andExpect(jsonPath("$[0].evaluatedAmount").value(2))
      .andExpect(jsonPath("$[0].valueUnit").value("PERCENT")).andExpect(jsonPath("$[0].method").value("Recorrido del lote"))
      .andExpect(jsonPath("$[0].measuredAt").value(INSPECTED_AT)).andExpect(jsonPath("$[0].createdByUserId").value(worker.id()))
      .andExpect(jsonPath("$[1].unit").value("LEAVES")).andExpect(jsonPath("$[1].value").value(25));
  }

  @Test
  void capturesUseReviewedTrapsAndKeepPendingTrapsApart() throws Exception {
    record("TRAPS", "10", "4", 2, "Trampa de pseudotallo").andExpect(status().isCreated())
      .andExpect(jsonPath("value").value(2.5)).andExpect(jsonPath("valueUnit").value("CAPTURES_PER_TRAP"))
      .andExpect(jsonPath("evaluatedAmount").value(4)).andExpect(jsonPath("pendingTraps").value(2));
    record("TRAPS", "0", "3", 0, "Trampa de feromona").andExpect(status().isCreated()).andExpect(jsonPath("value").value(0));
  }

  @Test
  void aMissingDenominatorLeavesTheMeasurementWithoutEvaluation() throws Exception {
    record("LEAVES", "3", null, null, "Hoja 3").andExpect(status().isCreated()).andExpect(jsonPath("value").isEmpty());
    record("AREA", "0.5", null, null, "Recorrido").andExpect(status().isCreated()).andExpect(jsonPath("value").isEmpty());
    record("TRAPS", null, null, 6, "Trampas").andExpect(status().isCreated()).andExpect(jsonPath("value").isEmpty())
      .andExpect(jsonPath("pendingTraps").value(6));
  }

  @Test
  void rejectsAmountsThatContradictTheUnitOrTheInspection() throws Exception {
    record("LEAVES", "13", "12", null, "Hoja 3").andExpect(status().isBadRequest());
    record("LEAVES", "1.5", "12", null, "Hoja 3").andExpect(status().isBadRequest());
    record("LEAVES", null, "12", null, "Hoja 3").andExpect(status().isBadRequest());
    record("LEAVES", "1", "12", 1, "Hoja 3").andExpect(status().isBadRequest());
    record("LEAVES", "0", "0", null, "Hoja 3").andExpect(status().isBadRequest());
    record("LEAVES", "-1", "12", null, "Hoja 3").andExpect(status().isBadRequest());
    record("LEAVES", "1", "12", null, " ").andExpect(status().isBadRequest());
    record("AREA", "0.6", "2", null, "Recorrido").andExpect(status().isBadRequest());
    record("AREA", "0.5", "0.4", null, "Recorrido").andExpect(status().isBadRequest());
    record("AREA", "0.5", "10.1", null, "Recorrido").andExpect(status().isBadRequest());
    record("TRAPS", null, "4", null, "Trampas").andExpect(status().isBadRequest());
    record("TRAPS", null, null, null, "Trampas").andExpect(status().isBadRequest());
    record("ROOTS", "1", "2", null, "Raíz").andExpect(status().isBadRequest());
    list(worker).andExpect(jsonPath("$.length()").value(0));
  }

  @Test
  void acceptsTheInspectedAreaWhenItHasMoreDecimalsThanAMeasurement() throws Exception {
    queries.execute("UPDATE phytosanitary_inspection SET affected_area_ha = 6.6666666666666 WHERE id = ?", inspectionId);
    queries.execute("UPDATE block SET area_ha = 6.6666666666666 WHERE id = ?", blockId);
    record("AREA", "6.666667", "6.666667", null, "Recorrido").andExpect(status().isCreated())
      .andExpect(jsonPath("value").value(100));
    record("AREA", "6.666666", "6.666667", null, "Otro recorrido").andExpect(status().isBadRequest());
    record("AREA", "6.666667", "6.666668", null, "Otro recorrido").andExpect(status().isBadRequest());
  }

  @Test
  void repeatingAMeasurementKeepsOneAndAnotherValueConflicts() throws Exception {
    record("LEAVES", "3", "12", null, "Hoja 3").andExpect(status().isCreated());
    record("LEAVES", "3.0", "12", null, " Hoja 3 ").andExpect(status().isCreated());
    record("LEAVES", "4", "12", null, "Hoja 3").andExpect(status().isConflict());
    record("LEAVES", "4", "12", null, "Hoja 5").andExpect(status().isCreated());
    list(worker).andExpect(jsonPath("$.length()").value(2)).andExpect(jsonPath("$[0].observedAmount").value(3));
  }

  @Test
  void annulledInspectionsAreReadOnlyAndOtherFarmsHaveNoAccess() throws Exception {
    record("LEAVES", "3", "12", null, "Hoja 3").andExpect(status().isCreated());
    list(outsider).andExpect(status().isForbidden());
    send(path(), outsider, body("LEAVES", "3", "12", null, "Hoja 5")).andExpect(status().isForbidden());
    send("/api/v1/inspections/" + inspectionId + "/cancel", supervisor, Map.of("reason", "Duplicada", "version", 0))
      .andExpect(status().isOk());
    record("LEAVES", "1", "12", null, "Hoja 5").andExpect(status().isConflict());
    list(worker).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
    mvc.perform(get(path() + "/999999999").with(authentication(login(worker)))).andExpect(status().isNotFound());
  }

  @Test
  void theDatabaseRejectsAProportionAboveItsDenominator() {
    assertThatThrownBy(() -> queries.execute("""
      INSERT INTO inspection_measurement(inspection_id, unit, observed_amount, evaluated_amount, method, created_by_user_id)
      VALUES (?, 'LEAVES', 5, 4, 'Hoja 3', ?)
      """, inspectionId, worker.id())).isInstanceOf(DataIntegrityViolationException.class);
  }

  private ResultActions record(String unit, String observed, String evaluated, Integer pendingTraps, String method) throws Exception {
    return send(path(), worker, body(unit, observed, evaluated, pendingTraps, method));
  }

  private static Map<String, Object> body(String unit, String observed, String evaluated, Integer pendingTraps, String method) {
    var body = new HashMap<String, Object>();
    body.put("unit", unit);
    body.put("observedAmount", observed);
    body.put("evaluatedAmount", evaluated);
    body.put("pendingTraps", pendingTraps);
    body.put("method", method);
    return body;
  }

  private ResultActions send(String path, AuthDtos.User user, Map<String, Object> body) throws Exception {
    return mvc.perform(post(path).with(authentication(login(user))).with(csrf())
      .contentType("application/json").content(json.writeValueAsString(body)));
  }

  private ResultActions list(AuthDtos.User user) throws Exception {
    return mvc.perform(get(path()).with(authentication(login(user))));
  }

  private String path() {
    return "/api/v1/inspections/" + inspectionId + "/measurements";
  }

  private AuthDtos.User member(long farmId, String role) {
    String email = "medicion-" + UUID.randomUUID() + "@example.com";
    long id = queries.insert("INSERT INTO app_user(name, email, password_hash) VALUES ('Integrante QA', ?, 'hash')", email);
    queries.execute("INSERT INTO farm_membership(farm_id, user_id, role) VALUES (?, ?, ?)", farmId, id, role);
    return new AuthDtos.User(id, "Integrante QA", email);
  }

  private static UsernamePasswordAuthenticationToken login(AuthDtos.User user) {
    return UsernamePasswordAuthenticationToken.authenticated(user, null, List.of());
  }
}
