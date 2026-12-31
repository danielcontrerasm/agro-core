package com.yourco.agro.monitoring;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yourco.agro.auth.AuthDtos;
import com.yourco.agro.auth.UserService;
import com.yourco.agro.persistence.JpaSql;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class HarvestCorrectionPostgresTest {
  private static final String PATH = "/api/v1/monitoring-records";

  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;
  @Autowired UserService users;
  @Autowired JpaSql queries;
  @Autowired EntityManager entityManager;
  private Authentication supervisor;
  private long farmId;
  private long fieldId;
  private long recordId;

  @BeforeEach
  void recordHarvest() throws Exception {
    supervisor = register("Supervisora QA");
    farmId = queries.insert("INSERT INTO farm(name) VALUES ('Finca con correcciones')");
    addMember(supervisor, "SUPERVISOR");
    fieldId = queries.insert("""
      INSERT INTO field(farm_id, name, geom)
      VALUES (?, 'Campo QA', ST_MakeEnvelope(-74.11, 10.5, -74.1, 10.51, 4326))
      """, farmId);
    var created = mvc.perform(post(PATH).with(authentication(supervisor)).with(csrf()).contentType("application/json")
        .content(json.writeValueAsString(harvest(100))))
      .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    recordId = json.readTree(created).get("id").asLong();
  }

  @Test
  void correctionsKeepAuthorReasonAndValuesWithTheLatestFirst() throws Exception {
    var worker = register("Operario QA");
    addMember(worker, "WORKER");
    correct(supervisor, harvest(120), "  Pesaje repetido ").andExpect(status().isOk());
    var changed = harvest(120);
    changed.put("yieldUnit", "cajas");
    changed.put("notes", "Contadas en empaque");
    correct(worker, changed, "La unidad era otra").andExpect(status().isOk());

    readCorrections(worker)
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.length()").value(2))
      .andExpect(jsonPath("$[0].version").value(2))
      .andExpect(jsonPath("$[0].correctedByName").value("Operario QA"))
      .andExpect(jsonPath("$[0].correctedByUserId").value(userId(worker)))
      .andExpect(jsonPath("$[0].correctedAt").isNotEmpty())
      .andExpect(jsonPath("$[0].reason").value("La unidad era otra"))
      .andExpect(jsonPath("$[0].before.yieldUnit").value("kg"))
      .andExpect(jsonPath("$[0].before.notes").value(nullValue()))
      .andExpect(jsonPath("$[0].after.yieldUnit").value("cajas"))
      .andExpect(jsonPath("$[0].after.notes").value("Contadas en empaque"))
      .andExpect(jsonPath("$[1].version").value(1))
      .andExpect(jsonPath("$[1].correctedByName").value("Supervisora QA"))
      .andExpect(jsonPath("$[1].reason").value("Pesaje repetido"))
      .andExpect(jsonPath("$[1].before.harvestedQuantity").value(100.0))
      .andExpect(jsonPath("$[1].before.fieldId").value(fieldId))
      .andExpect(jsonPath("$[1].before.recordedAt").value("2026-10-05T12:00:00Z"))
      .andExpect(jsonPath("$[1].before.actualHarvestDate").value("2026-10-05"))
      .andExpect(jsonPath("$[1].after.harvestedQuantity").value(120.0));
    assertThat(queries.row("""
      SELECT previous_values ->> 'recordedAt' AS recorded, previous_values ->> 'actualHarvestDate' AS harvested
      FROM harvest_correction WHERE record_id = ? AND record_version = 1
      """, recordId)).containsEntry("recorded", "2026-10-05T12:00:00Z").containsEntry("harvested", "2026-10-05");
  }

  @Test
  void clientsThatDoNotSendAReasonStillLeaveTheCorrection() throws Exception {
    correct(supervisor, harvest(120), null).andExpect(status().isOk());

    readCorrections(supervisor)
      .andExpect(jsonPath("$.length()").value(1))
      .andExpect(jsonPath("$[0].reason").value(nullValue()))
      .andExpect(jsonPath("$[0].before.harvestedQuantity").value(100.0));
  }

  @Test
  void rejectedOrUnchangedUpdatesLeaveNoCorrection() throws Exception {
    correct(supervisor, harvest(100), "Sin cambios").andExpect(status().isOk());
    correct(supervisor, harvest(120), " ").andExpect(status().isBadRequest());
    correct(supervisor, harvest(120), "x".repeat(1001)).andExpect(status().isBadRequest());
    var stale = harvest(120);
    stale.put("version", 7);
    correct(supervisor, stale, "Versión antigua").andExpect(status().isConflict());

    readCorrections(supervisor).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
  }

  @Test
  void correctionsAreHiddenFromOtherFarms() throws Exception {
    readCorrections(register("Persona ajena")).andExpect(status().isForbidden());
  }

  @Test
  void deletingAHarvestStillWorksAfterACorrection() throws Exception {
    correct(supervisor, harvest(120), "Pesaje repetido").andExpect(status().isOk());

    mvc.perform(delete(PATH + "/" + recordId).with(authentication(supervisor)).with(csrf())).andExpect(status().isOk());
    entityManager.flush();

    assertThat(queries.value("SELECT count(*) FROM harvest_correction WHERE record_id = ?", Long.class, recordId)).isZero();
  }

  @Test
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void simultaneousCorrectionsKeepOneEntryForEachAcceptedChange() throws Exception {
    var workers = Executors.newFixedThreadPool(4);
    try {
      var start = new CountDownLatch(1);
      var responses = new ArrayList<Future<Integer>>();
      for (int quantity = 101; quantity <= 112; quantity++) {
        var values = harvest(quantity);
        responses.add(workers.submit(() -> {
          start.await();
          return correct(supervisor, values, "Pesaje simultáneo").andReturn().getResponse().getStatus();
        }));
      }
      start.countDown();
      var statuses = new ArrayList<Integer>();
      for (var response : responses) statuses.add(response.get(30, TimeUnit.SECONDS));

      assertThat(statuses).contains(200).isSubsetOf(200, 409);
      var stored = queries.rows("""
        SELECT previous_values ->> 'harvestedQuantity' AS before, new_values ->> 'harvestedQuantity' AS after
        FROM harvest_correction WHERE record_id = ? ORDER BY record_version
        """, recordId);
      assertThat(stored).hasSize((int) statuses.stream().filter(status -> status == 200).count());
      Object expected = "100.0";
      for (var correction : stored) {
        assertThat(correction.get("before")).isEqualTo(expected);
        expected = correction.get("after");
      }
      assertThat(queries.value("SELECT harvested_quantity FROM crop_monitoring_record WHERE id = ?", Double.class, recordId))
        .isEqualTo(Double.parseDouble((String) expected));
    } finally {
      workers.shutdownNow();
      queries.execute("DELETE FROM crop_monitoring_record WHERE id = ?", recordId);
      queries.execute("DELETE FROM farm WHERE id = ?", farmId);
      queries.execute("DELETE FROM app_user WHERE id = ?", userId(supervisor));
    }
  }

  private ResultActions correct(Authentication login, Map<String, Object> values, String reason) throws Exception {
    values.put("correctionReason", reason);
    return mvc.perform(patch(PATH + "/" + recordId).with(authentication(login)).with(csrf())
      .contentType("application/json").content(json.writeValueAsString(values)));
  }

  private ResultActions readCorrections(Authentication login) throws Exception {
    // Reads the stored values instead of the instances kept by the test transaction.
    entityManager.flush();
    entityManager.clear();
    return mvc.perform(get(PATH + "/" + recordId + "/corrections").with(authentication(login)));
  }

  private Map<String, Object> harvest(double quantity) {
    return new HashMap<>(Map.of("recordType", "HARVEST", "recordedAt", "2026-10-05T12:00:00Z", "fieldId", fieldId,
      "actualHarvestDate", "2026-10-05", "harvestedQuantity", quantity, "yieldUnit", "kg", "qualityGrade", "A"));
  }

  private Authentication register(String name) {
    var user = users.register(new AuthDtos.RegisterRequest(name, UUID.randomUUID() + "@example.com", "test-password-123"));
    return UsernamePasswordAuthenticationToken.authenticated(user, null, List.of());
  }

  private void addMember(Authentication login, String role) {
    queries.execute("INSERT INTO farm_membership(farm_id, user_id, role) VALUES (?, ?, ?)", farmId, userId(login), role);
  }

  private static long userId(Authentication login) {
    return ((AuthDtos.User) login.getPrincipal()).id();
  }
}
