package com.yourco.agro;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yourco.agro.auth.AuthDtos;
import com.yourco.agro.auth.UserService;
import com.yourco.agro.farm.FarmBusinessDate;
import com.yourco.agro.monitoring.HarvestForecastService;
import com.yourco.agro.persistence.JpaSql;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class CropCatalogPostgresTest {
  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;
  @Autowired JpaSql queries;
  @Autowired UserService users;
  @Autowired HarvestForecastService forecasts;

  private AuthDtos.User agronomist;
  private AuthDtos.User worker;
  private AuthDtos.User stranger;
  private long farmId;
  private long fieldId;
  private long cropId;
  private long varietyId;

  @BeforeEach
  void createFarmWithACrop() {
    agronomist = createUser("Agronomía QA");
    worker = createUser("Trabajo QA");
    stranger = createUser("Otra finca QA");
    farmId = queries.insert("INSERT INTO farm(name) VALUES ('Finca QA del catálogo')");
    queries.execute("INSERT INTO farm_membership VALUES (?, ?, 'AGRONOMIST')", farmId, agronomist.id());
    queries.execute("INSERT INTO farm_membership VALUES (?, ?, 'WORKER')", farmId, worker.id());
    cropId = queries.insert("INSERT INTO crop_catalog(farm_id, code, name) VALUES (?, 'banana', 'Banano')", farmId);
    varietyId = queries.insert("INSERT INTO crop_variety(crop_id, code, name) VALUES (?, 'cavendish', 'Cavendish')", cropId);
    fieldId = queries.insert("INSERT INTO field(farm_id, name, geom) VALUES (?, 'Campo QA', ST_MakeEnvelope(-75, 4, -74.99, 4.01, 4326))", farmId);
  }

  @AfterEach
  void deleteFixtures() {
    queries.execute("DELETE FROM planting_material_lot WHERE farm_id = ?", farmId);
    queries.execute("DELETE FROM field WHERE farm_id = ?", farmId);
    queries.execute("DELETE FROM farm WHERE id = ?", farmId);
    for (var user : List.of(agronomist, worker, stranger)) queries.execute("DELETE FROM app_user WHERE id = ?", user.id());
  }

  @Test
  void updateCropKeepsTheCodeThePreviousValuesAndTheStoredRecords() throws Exception {
    long blockId = insertBlock();

    send(agronomist, HttpMethod.PUT, cropPath(), change("Banano de exportación", true, 0)).andExpect(status().isOk())
      .andExpect(jsonPath("$.code").value("banana")).andExpect(jsonPath("$.name").value("Banano de exportación"))
      .andExpect(jsonPath("$.revision").value(1)).andExpect(jsonPath("$.varieties[0].name").value("Cavendish"));
    send(agronomist, HttpMethod.PUT, varietyPath(), change("Gran Enano", false, 0)).andExpect(status().isOk())
      .andExpect(jsonPath("$.code").value("cavendish")).andExpect(jsonPath("$.active").value(false));

    assertThat(queries.row("SELECT crop, variety FROM block WHERE id = ?", blockId))
      .containsEntry("crop", "Banano").containsEntry("variety", "Cavendish");
    var changes = read(worker, cropPath() + "/changes");
    assertThat(changes.size()).isEqualTo(2);
    var varietyChange = changes.get(0);
    assertThat(varietyChange.get("varietyId").asLong()).isEqualTo(varietyId);
    assertThat(varietyChange.get("previousName").asText()).isEqualTo("Cavendish");
    assertThat(varietyChange.get("name").asText()).isEqualTo("Gran Enano");
    assertThat(varietyChange.get("previousActive").asBoolean()).isTrue();
    assertThat(varietyChange.get("active").asBoolean()).isFalse();
    assertThat(varietyChange.get("changedBy").asText()).isEqualTo("Agronomía QA");
    assertThat(varietyChange.get("changedAt").asText()).isNotBlank();
    assertThat(changes.get(1).get("varietyId").isNull()).isTrue();
    assertThat(changes.get(1).get("previousName").asText()).isEqualTo("Banano");
  }

  @Test
  void repeatingAnUpdateSavesOneChangeAndAnOutdatedOneIsRejected() throws Exception {
    send(agronomist, HttpMethod.PUT, cropPath(), change("Banano 1", true, 0)).andExpect(status().isOk());
    send(agronomist, HttpMethod.PUT, cropPath(), change("Banano 1", true, 0)).andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(1));
    send(agronomist, HttpMethod.PUT, cropPath(), change("Banano 2", true, 0)).andExpect(status().isConflict())
      .andExpect(jsonPath("$.detail").value("El registro cambió. Actualiza la página antes de guardarlo de nuevo."));

    assertThat(read(agronomist, cropPath() + "/changes").size()).isEqualTo(1);
  }

  @Test
  void simultaneousUpdatesKeepOnlyOneOfThem() throws Exception {
    var barrier = new CyclicBarrier(2);
    var executor = Executors.newFixedThreadPool(2);
    try {
      var requests = List.of("Banano A", "Banano B").stream().<Callable<Integer>>map(name -> () -> {
        barrier.await();
        return send(agronomist, HttpMethod.PUT, cropPath(), change(name, true, 0)).andReturn().getResponse().getStatus();
      }).toList();
      var first = executor.submit(requests.get(0));
      var second = executor.submit(requests.get(1));
      assertThat(List.of(first.get(), second.get())).containsExactlyInAnyOrder(200, 409);
    } finally {
      executor.shutdownNow();
    }
    assertThat(queries.value("SELECT count(*) FROM crop_catalog_change WHERE crop_id = ?", Long.class, cropId)).isOne();
  }

  @Test
  void simultaneousCropsWithTheSameCodeAreCreatedOnce() throws Exception {
    var barrier = new CyclicBarrier(2);
    var executor = Executors.newFixedThreadPool(2);
    try {
      Callable<Integer> creation = () -> {
        barrier.await();
        return send(agronomist, HttpMethod.POST, "crops", Map.of("farmId", farmId, "code", "cacao", "name", "Cacao")).andReturn().getResponse().getStatus();
      };
      var first = executor.submit(creation);
      var second = executor.submit(creation);
      assertThat(List.of(first.get(), second.get())).containsExactlyInAnyOrder(201, 409);
    } finally {
      executor.shutdownNow();
    }
  }

  @Test
  void createRejectsARepeatedCodeWithItsReason() throws Exception {
    send(agronomist, HttpMethod.POST, "crops", Map.of("farmId", farmId, "code", " BANANA ", "name", "Otro")).andExpect(status().isConflict())
      .andExpect(jsonPath("$.detail").value("Ya existe un cultivo con ese código en la finca"));
    send(agronomist, HttpMethod.POST, cropPath() + "/varieties", Map.of("code", "Cavendish", "name", "Otra")).andExpect(status().isConflict())
      .andExpect(jsonPath("$.detail").value("Ya existe una variedad con ese código en el cultivo"));
  }

  @Test
  void anInactiveCropLeavesNewRecordsAndKeepsItsOpenCycleWorking() throws Exception {
    long blockId = insertBlock();
    long cycleId = queries.insert("""
      INSERT INTO crop_cycle(created_by, block_id, code, crop, variety, crop_catalog_id, variety_id, planned_planting_from, planned_planting_to)
      VALUES (?, ?, 'CICLO-QA', 'Banano', 'Cavendish', ?, ?, DATE '2026-01-01', DATE '2026-01-15')
      """, agronomist.id(), blockId, cropId, varietyId);
    send(agronomist, HttpMethod.PUT, cropPath(), change("Banano", false, 0)).andExpect(status().isOk());

    var cycle = Map.of("blockId", blockId, "code", "CICLO-NUEVO", "crop", "Banano", "cropId", cropId,
      "plannedPlantingFrom", FarmBusinessDate.today().plusDays(5), "plannedPlantingTo", FarmBusinessDate.today().plusDays(9));
    String inactive = "El cultivo no pertenece a la finca o está inactivo";
    perform(agronomist, HttpMethod.POST, "/api/v1/planting/cycles", cycle).andExpect(status().isBadRequest()).andExpect(status().reason(inactive));
    var lot = new HashMap<String, Object>(Map.of("farmId", farmId, "materialType", "COLINO", "crop", "Banano", "variety", "Cavendish",
      "cropId", cropId, "varietyId", varietyId, "supplier", "Vivero QA", "sourceReference", "LOTE-QA", "quantityReceived", 30));
    lot.put("healthInspection", "Revisado");
    perform(agronomist, HttpMethod.POST, "/api/v1/planting/material-lots", lot).andExpect(status().isBadRequest()).andExpect(status().reason(inactive));
    lot.put("cycleId", cycleId);
    perform(agronomist, HttpMethod.POST, "/api/v1/planting/material-lots", lot).andExpect(status().isCreated());

    send(agronomist, HttpMethod.PUT, cropPath(), change("Banano", true, 1)).andExpect(status().isOk());
    perform(agronomist, HttpMethod.POST, "/api/v1/planting/cycles", cycle).andExpect(status().isCreated());
  }

  @Test
  void aRenamedCropKeepsItsHarvestsInTheForecastOfItsFarm() throws Exception {
    long blockId = insertBlock();
    long otherFarmId = queries.insert("INSERT INTO farm(name) VALUES ('Otra finca QA')");
    try {
      long otherFieldId = queries.insert("INSERT INTO field(farm_id, name, geom) SELECT ?, name, geom FROM field WHERE id = ?", otherFarmId, fieldId);
      long otherBlockId = queries.insert("INSERT INTO block(field_id, code, geom) SELECT id, 'U-B', geom FROM field WHERE id = ?", otherFieldId);
      var lastSunday = FarmBusinessDate.today().with(TemporalAdjusters.previous(DayOfWeek.SUNDAY));
      insertHarvest(blockId, "Banano", lastSunday.minusWeeks(1));
      send(agronomist, HttpMethod.PUT, cropPath(), change("Banano de exportación", true, 0)).andExpect(status().isOk());
      send(agronomist, HttpMethod.PUT, cropPath(), change("Premium", true, 1)).andExpect(status().isOk());
      insertHarvest(blockId, " premium ", lastSunday);
      insertHarvest(otherBlockId, "Premium", lastSunday);

      perform(worker, HttpMethod.GET, "/api/v1/analytics/harvest-forecasts?farmId=" + farmId + "&crop=Banano&yieldUnit=kg", null)
        .andExpect(status().isOk()).andExpect(jsonPath("$.consecutiveWeeks").value(2));
      perform(worker, HttpMethod.GET, "/api/v1/analytics/harvest-forecasts?farmId=" + farmId + "&crop=platano&yieldUnit=kg", null)
        .andExpect(status().isOk()).andExpect(jsonPath("$.consecutiveWeeks").value(0));
      assertThat(forecasts.findSeriesHarvestedLastWeek().toString())
        .contains("farmId=" + farmId + ", crop=BANANA").doesNotContain("farmId=" + otherFarmId + ",");
    } finally {
      queries.execute("DELETE FROM farm WHERE id = ?", otherFarmId);
    }
  }

  @Test
  void aCropRenamedAsTheOtherForecastCropIsNotCountedTwice() throws Exception {
    long blockId = insertBlock();
    send(agronomist, HttpMethod.PUT, cropPath(), change("Plátano", true, 0)).andExpect(status().isOk());
    insertHarvest(blockId, "Plátano", FarmBusinessDate.today().with(TemporalAdjusters.previous(DayOfWeek.SUNDAY)));

    perform(worker, HttpMethod.GET, "/api/v1/analytics/harvest-forecasts?farmId=" + farmId + "&crop=Banano&yieldUnit=kg", null)
      .andExpect(jsonPath("$.consecutiveWeeks").value(0));
  }

  @Test
  void aRenamedCropOrVarietyKeepsItsNutrientProfile() throws Exception {
    perform(agronomist, HttpMethod.POST, "/api/v1/fertilization/profiles", Map.of("farmId", farmId, "name", "Perfil QA", "crop", "Banano",
      "variety", "Cavendish", "sampleType", "SOIL", "version", "v1", "source", "Laboratorio QA", "ranges",
      List.of(Map.of("nutrient", "B", "unit", "MG_KG", "method", "Agua caliente", "lowerBound", 0.5, "upperBound", 1)))).andExpect(status().isCreated());
    send(agronomist, HttpMethod.PUT, cropPath(), change("Banano de exportación", true, 0)).andExpect(status().isOk());
    send(agronomist, HttpMethod.PUT, varietyPath(), change("Gran Enano", true, 0)).andExpect(status().isOk());
    long renamedBlockId = insertBlock();
    queries.execute("UPDATE block SET crop = 'Banano de exportación', variety = 'Gran Enano' WHERE id = ?", renamedBlockId);
    long otherBlockId = queries.insert("INSERT INTO block(field_id, code, crop, variety, geom) SELECT id, 'U-B', 'Cacao', 'Gran Enano', geom FROM field WHERE id = ?", fieldId);

    createAnalysis(renamedBlockId).andExpect(jsonPath("$.interpretations[0].status").value("LOW"));
    createAnalysis(otherBlockId).andExpect(jsonPath("$.interpretations[0].status").value("UNKNOWN"));
  }

  @Test
  void onlyAgronomicRolesChangeTheCatalogAndOnlyMembersReadIt() throws Exception {
    for (var user : List.of(worker, stranger)) {
      send(user, HttpMethod.PUT, cropPath(), change("Ajeno", true, 0)).andExpect(status().isForbidden());
      send(user, HttpMethod.PUT, varietyPath(), change("Ajena", true, 0)).andExpect(status().isForbidden());
    }
    send(stranger, HttpMethod.GET, cropPath() + "/changes", null).andExpect(status().isForbidden());
    long otherCropId = queries.insert("INSERT INTO crop_catalog(farm_id, code, name) VALUES (?, 'cacao', 'Cacao')", farmId);
    send(agronomist, HttpMethod.PUT, "crops/" + otherCropId + "/varieties/" + varietyId, change("Cruzada", true, 0)).andExpect(status().isNotFound());
    send(agronomist, HttpMethod.PUT, "crops/0", change("Nada", true, 0)).andExpect(status().isNotFound());
  }

  @ParameterizedTest
  @ValueSource(strings = {"{\"active\":true,\"revision\":0}", "{\"name\":\" \",\"active\":true,\"revision\":0}",
    "{\"name\":\"Banano\",\"revision\":0}", "{\"name\":\"Banano\",\"active\":true}"})
  void updateCropRejectsMissingValues(String body) throws Exception {
    send(agronomist, HttpMethod.PUT, cropPath(), json.readTree(body)).andExpect(status().isBadRequest());
  }

  private AuthDtos.User createUser(String name) {
    return users.register(new AuthDtos.RegisterRequest(name, UUID.randomUUID() + "@example.com", "test-password-123"));
  }

  private long insertBlock() {
    return queries.insert("""
      INSERT INTO block(field_id, code, crop, variety, crop_catalog_id, variety_id, geom)
      SELECT id, 'U-A', 'Banano', 'Cavendish', ?, ?, geom FROM field WHERE id = ?
      """, cropId, varietyId, fieldId);
  }

  private void insertHarvest(long blockId, String crop, LocalDate harvestedOn) {
    queries.execute("""
      INSERT INTO crop_monitoring_record(block_id, record_type, recorded_at, created_by_user_id, actual_harvest_date, crop, yield_unit, harvested_quantity)
      VALUES (?, 'HARVEST', now(), ?, ?, ?, 'kg', 100)
      """, blockId, agronomist.id(), harvestedOn, crop);
  }

  private ResultActions createAnalysis(long blockId) throws Exception {
    return perform(agronomist, HttpMethod.POST, "/api/v1/fertilization/analyses", Map.of("blockId", blockId, "sampleType", "SOIL",
      "sampledOn", FarmBusinessDate.today(), "laboratory", "Laboratorio QA", "reference", "QA-1", "depthCm", 20,
      "results", List.of(Map.of("nutrient", "B", "value", 0.4, "unit", "MG_KG", "method", "Agua caliente")))).andExpect(status().isCreated());
  }

  private String cropPath() { return "crops/" + cropId; }

  private String varietyPath() { return cropPath() + "/varieties/" + varietyId; }

  private static Map<String, Object> change(String name, boolean active, long revision) {
    return Map.of("name", name, "active", active, "revision", revision);
  }

  private JsonNode read(AuthDtos.User user, String path) throws Exception {
    return json.readTree(send(user, HttpMethod.GET, path, null).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
  }

  private ResultActions send(AuthDtos.User user, HttpMethod method, String path, Object body) throws Exception {
    return perform(user, method, "/api/v1/catalog/" + path, body);
  }

  private ResultActions perform(AuthDtos.User user, HttpMethod method, String path, Object body) throws Exception {
    var call = request(method, path).with(csrf())
      .with(authentication(UsernamePasswordAuthenticationToken.authenticated(user, null, List.of())));
    return mvc.perform(body == null ? call : call.contentType("application/json").content(json.writeValueAsString(body)));
  }
}
