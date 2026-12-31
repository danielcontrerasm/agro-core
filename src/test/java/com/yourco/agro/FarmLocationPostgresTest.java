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

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
}
