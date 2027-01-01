package com.yourco.agro;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The field covers 10 x 10 units of 0.001 degrees. Blocks A and B take its west and east halves. */
@SpringBootTest
@AutoConfigureMockMvc
class LocationGeometryPostgresTest {
  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;
  @Autowired JpaSql queries;
  @Autowired UserService users;

  private AuthDtos.User supervisor;
  private AuthDtos.User worker;
  private AuthDtos.User stranger;
  private long farmId;
  private long fieldId;
  private long blockId;
  private long neighborId;
  private long rowId;

  @BeforeEach
  void createFarmWithTwoBlocks() {
    supervisor = createUser("Supervisión QA");
    worker = createUser("Trabajo QA");
    stranger = createUser("Otra finca QA");
    farmId = queries.insert("INSERT INTO farm(name) VALUES ('Finca QA de contornos')");
    queries.execute("INSERT INTO farm_membership VALUES (?, ?, 'SUPERVISOR')", farmId, supervisor.id());
    queries.execute("INSERT INTO farm_membership VALUES (?, ?, 'WORKER')", farmId, worker.id());
    fieldId = queries.insert("INSERT INTO field(farm_id, name, geom, area_ha) VALUES (?, 'Campo QA', ST_MakeEnvelope(-75, 4, -74.99, 4.01, 4326), 120)", farmId);
    blockId = insertBlock("A", -75, -74.995);
    neighborId = insertBlock("B", -74.995, -74.99);
    rowId = queries.insert("""
      INSERT INTO row_line(block_id, row_code, geom, length_m, plants_estimated)
      VALUES (?, 'S-1', ST_GeomFromText('LINESTRING(-74.999 4.002, -74.999 4.008)', 4326), 650, 300)
      """, blockId);
  }

  @AfterEach
  void deleteFixtures() {
    queries.execute("DELETE FROM fertilization_application WHERE created_by = ?", supervisor.id());
    queries.execute("DELETE FROM fertilization_plan WHERE created_by = ?", supervisor.id());
    queries.execute("DELETE FROM field_event WHERE created_by_user_id = ?", supervisor.id());
    queries.execute("DELETE FROM farm WHERE id = ?", farmId);
    for (var user : List.of(supervisor, worker, stranger)) queries.execute("DELETE FROM app_user WHERE id = ?", user.id());
  }

  @Test
  void reshapeKeepsTheStoredAreasAndThePreviousShapes() throws Exception {
    reshape("fields", fieldId, box(-75.001, 4, -74.99, 4.01), 0).andExpect(status().isOk())
      .andExpect(jsonPath("$.geometryRevision").value(1)).andExpect(jsonPath("$.geom.type").value("Polygon"));
    reshape("blocks", blockId, box(-75.001, 4, -74.995, 4.01), 0).andExpect(status().isOk());
    reshape("rows", rowId, "[[-75.0005,4.002],[-75.0005,4.008]]", 0).andExpect(status().isOk());

    assertThat(queries.value("SELECT area_ha FROM field WHERE id = ?", Double.class, fieldId)).isEqualTo(120);
    assertThat(queries.value("SELECT area_ha FROM block WHERE id = ?", Double.class, blockId)).isEqualTo(50);
    assertThat(queries.row("SELECT length_m, plants_estimated FROM row_line WHERE id = ?", rowId))
      .containsEntry("length_m", 650.0).containsEntry("plants_estimated", 300);
    assertThat(queries.value("SELECT ST_XMin(geom) FROM block WHERE id = ?", Double.class, blockId)).isEqualTo(-75.001);
    var change = history(worker, "blocks", blockId).get(0);
    assertThat(change.at("/previousGeom/coordinates/0/0/0").asDouble()).isEqualTo(-75);
    assertThat(change.at("/geom/coordinates/0/0/0").asDouble()).isEqualTo(-75.001);
    assertThat(change.get("reason").asText()).isEqualTo("Medición con GPS");
    assertThat(change.get("changedBy").asText()).isEqualTo("Supervisión QA");
    assertThat(change.get("changedAt").asText()).isNotBlank();
    assertThat(history(worker, "rows", rowId).at("/0/previousGeom/type").asText()).isEqualTo("LineString");
    assertThat(history(worker, "fields", fieldId).size()).isEqualTo(1);
    mvc.perform(get("/api/v1/blocks/" + blockId).with(login(worker))).andExpect(jsonPath("$.geometryRevision").value(1));
  }

  @Test
  void repeatingAShapeSavesOneChangeAndAnOutdatedOneIsRejected() throws Exception {
    String smaller = box(-75, 4, -74.996, 4.01);
    reshape("blocks", blockId, smaller, 0).andExpect(status().isOk());
    reshape("blocks", blockId, smaller, 0).andExpect(status().isOk()).andExpect(jsonPath("$.geometryRevision").value(1));
    reshape("blocks", blockId, box(-75, 4, -74.997, 4.01), 0).andExpect(status().isConflict())
      .andExpect(jsonPath("$.detail").value("La ubicación cambió. Actualiza la página antes de guardarla de nuevo."));

    assertThat(history(supervisor, "blocks", blockId).size()).isEqualTo(1);
  }

  @Test
  void aBlockCannotLeaveItsFieldOverlapANeighborOrLeaveOutItsRows() throws Exception {
    reject("blocks", blockId, box(-75.001, 4, -74.995, 4.01), 400, "El bloque debe quedar dentro del contorno de su campo.");
    reject("blocks", blockId, box(-75, 4, -74.994, 4.01), 409, "El bloque se superpone con el bloque B.");
    reject("blocks", blockId, box(-74.998, 4, -74.995, 4.01), 409, "El nuevo contorno deja fuera el surco S-1.");
    reject("blocks", blockId, "[[[-75,4],[-74.995,4.01],[-74.995,4],[-75,4.01]]]", 400, "El contorno del polígono se cruza o no encierra un área.");

    assertThat(history(supervisor, "blocks", blockId)).isEmpty();
  }

  @Test
  void aFieldCannotLeaveOutItsBlocksNorARowItsBlock() throws Exception {
    reject("fields", fieldId, box(-75, 4, -74.992, 4.01), 409, "El nuevo contorno deja fuera el bloque B.");
    reject("rows", rowId, "[[-74.999,4.002],[-74.994,4.002]]", 400, "El surco debe quedar dentro del contorno de su bloque.");
    reject("rows", rowId, "[[-74.999,4.002],[-74.999,4.002]]", 400, "La línea del surco debe unir al menos dos puntos distintos.");
  }

  @Test
  void anOldOverlapOrMisplacedBlockCanBeCorrectedStepByStep() throws Exception {
    queries.execute("UPDATE block SET geom = ST_MakeEnvelope(-74.997, 4, -74.985, 4.01, 4326) WHERE id = ?", neighborId);

    reshape("blocks", neighborId, box(-74.997, 4, -74.988, 4.01), 0).andExpect(status().isOk());
    reject("blocks", neighborId, box(-74.998, 4, -74.988, 4.01), 409, "El bloque se superpone con el bloque A.", 1);
    reject("blocks", neighborId, box(-74.997, 4, -74.986, 4.01), 400, "El bloque debe quedar dentro del contorno de su campo.", 1);
    reshape("fields", fieldId, box(-75, 4, -74.989, 4.01), 0).andExpect(status().isOk());
    reshape("blocks", neighborId, box(-74.995, 4, -74.99, 4.01), 1).andExpect(status().isOk());
  }

  @Test
  void aBlockCannotLeaveOutARecordedFertilizationZone() throws Exception {
    insertApplication(insertPlan(neighborId), neighborId, closedBox(-74.994, 4.001, -74.991, 4.004), "now()");

    reject("blocks", neighborId, box(-74.995, 4.005, -74.99, 4.01), 409, "El nuevo contorno deja fuera una zona de fertilización registrada en el mapa.");
    reshape("blocks", neighborId, box(-74.995, 4, -74.99, 4.009), 0).andExpect(status().isOk());
  }

  @Test
  void theCoverageOfPastApplicationsKeepsTheOutlineTheyHad() throws Exception {
    reshape("blocks", neighborId, box(-74.993, 4, -74.99, 4.01), 0).andExpect(status().isOk());
    long coveredPlanId = insertPlan(neighborId);
    insertApplication(coveredPlanId, neighborId, closedBox(-74.993, 4, -74.99, 4.01), "now()");
    long partialPlanId = insertPlan(neighborId);
    insertApplication(partialPlanId, neighborId, closedBox(-74.992, 4, -74.99, 4.01), "now()");
    var covered = coverage(coveredPlanId);
    var partial = coverage(partialPlanId);
    assertThat(covered.get("pendingHectares").asDouble()).isZero();
    assertThat(covered.get("usesPreviousOutline").asBoolean()).isFalse();
    assertThat(partial.get("pendingHectares").asDouble()).isPositive();
    queries.execute("UPDATE fertilization_application SET created_at = created_at - interval '1 hour' WHERE plan_id IN (?, ?)", coveredPlanId, partialPlanId);
    // The first change already belongs to the outline that the applications used.
    queries.execute("UPDATE location_geometry_change SET changed_at = changed_at - interval '2 hours' WHERE location_id = ?", neighborId);

    // Growing and then shrinking the block changes neither result.
    String grown = box(-74.995, 4, -74.99, 4.01);
    String shrunk = box(-74.9931, 4, -74.99, 4.01);
    long revision = 1;
    for (String outline : List.of(grown, shrunk)) {
      reshape("blocks", neighborId, outline, revision++).andExpect(status().isOk());
      for (var before : List.of(covered, partial)) {
        var after = coverage(before.get("planId").asLong());
        assertThat(after.get("usesPreviousOutline").asBoolean()).isTrue();
        for (String value : List.of("blockHectares", "coveredHectares", "pendingHectares", "coveredGeometry", "pendingGeometry")) {
          assertThat(after.get(value)).as(value).isEqualTo(before.get(value));
        }
      }
    }

    // Work recorded over the new outline, or a plan without work, uses the current one.
    double currentHectares = coverage(insertPlan(neighborId)).get("blockHectares").asDouble();
    assertThat(currentHectares).isGreaterThan(covered.get("blockHectares").asDouble());
    insertApplication(partialPlanId, neighborId, closedBox(-74.993, 4, -74.992, 4.01), "now() + interval '1 hour'");
    assertThat(coverage(partialPlanId).get("blockHectares").asDouble()).isEqualTo(currentHectares);
    assertThat(coverage(partialPlanId).get("usesPreviousOutline").asBoolean()).isFalse();
  }

  @Test
  void simultaneousNeighborsCannotTakeTheSameSpace() throws Exception {
    reshape("blocks", neighborId, box(-74.993, 4, -74.99, 4.01), 0).andExpect(status().isOk());
    var barrier = new CyclicBarrier(2);
    var executor = Executors.newFixedThreadPool(2);
    try {
      var first = executor.submit(afterBarrier(barrier, () -> reshape("blocks", blockId, box(-75, 4, -74.993, 4.01), 0)));
      var second = executor.submit(afterBarrier(barrier, () -> reshape("blocks", neighborId, box(-74.995, 4, -74.99, 4.01), 1)));
      assertThat(List.of(first.get(), second.get())).containsExactlyInAnyOrder(200, 409);
    } finally {
      executor.shutdownNow();
    }
    assertThat(queries.value("SELECT ST_Area(ST_Intersection(a.geom, b.geom)) FROM block a, block b WHERE a.id = ? AND b.id = ?",
      Double.class, blockId, neighborId)).isZero();
  }

  @Test
  void onlyManagersReshapeAndOnlyMembersReadTheHistory() throws Exception {
    for (String resource : List.of("fields/" + fieldId, "blocks/" + blockId, "rows/" + rowId)) {
      for (var user : List.of(worker, stranger)) {
        mvc.perform(put("/api/v1/" + resource + "/geometry").with(login(user)).with(csrf()).contentType("application/json")
          .content(body(resource.startsWith("rows") ? "line" : "polygon", "[]", 0))).andExpect(status().isForbidden());
      }
      mvc.perform(get("/api/v1/" + resource + "/geometry-changes").with(login(stranger))).andExpect(status().isForbidden());
    }
    reshape("blocks", 0, box(-75, 4, -74.996, 4.01), 0).andExpect(status().isNotFound());
  }

  @Test
  void theChangesSurviveTheDeletionOfThePlace() throws Exception {
    reshape("rows", rowId, "[[-74.998,4.002],[-74.998,4.008]]", 0).andExpect(status().isOk());

    mvc.perform(delete("/api/v1/rows/" + rowId).with(login(supervisor)).with(csrf())).andExpect(status().isOk());

    assertThat(queries.value("SELECT location_name FROM location_geometry_change WHERE location_type = 'ROW' AND location_id = ?",
      String.class, rowId)).isEqualTo("S-1");
    assertThat(history(worker, "rows", rowId).at("/0/reason").asText()).isEqualTo("Medición con GPS");
    mvc.perform(get("/api/v1/rows/" + rowId + "/geometry-changes").with(login(stranger))).andExpect(status().isForbidden());
    mvc.perform(get("/api/v1/blocks/" + rowId + "0000/geometry-changes").with(login(worker))).andExpect(status().isNotFound());
  }

  @ParameterizedTest
  @ValueSource(strings = {"{\"polygon\":{\"coordinates\":[[[-75,4],[-74.996,4],[-74.996,4.01]]]},\"reason\":\" \",\"revision\":0}",
    "{\"polygon\":{\"coordinates\":[[[-75,4],[-74.996,4],[-74.996,4.01]]]},\"reason\":\"Medición\"}",
    "{\"polygon\":{},\"reason\":\"Medición\",\"revision\":0}", "{\"reason\":\"Medición\",\"revision\":0}"})
  void reshapeRejectsMissingValues(String body) throws Exception {
    mvc.perform(put("/api/v1/blocks/" + blockId + "/geometry").with(login(supervisor)).with(csrf())
      .contentType("application/json").content(body)).andExpect(status().isBadRequest());
  }

  private long insertPlan(long blockId) {
    long analysisId = queries.insert("INSERT INTO soil_analysis(created_by, block_id, sampled_on, details) VALUES (?, ?, DATE '2026-01-10', '{}')", supervisor.id(), blockId);
    return queries.insert("""
      INSERT INTO fertilization_plan(block_id, analysis_id, details, total_quantity, status, created_by) VALUES (?, ?, '{}', 10, 'APPROVED', ?)
      """, blockId, analysisId, supervisor.id());
  }

  private void insertApplication(long planId, long blockId, String zone, String createdAt) {
    long eventId = queries.insert("""
      INSERT INTO field_event(event_type, occurred_at, created_by_user_id, block_id) VALUES ('FERTILIZER_APPLICATION', now(), ?, ?)
      """, supervisor.id(), blockId);
    queries.execute("INSERT INTO fertilization_application(plan_id, event_id, quantity, details, created_by, created_at) VALUES (?, ?, 5, ?, ?, " + createdAt + ")",
      planId, eventId, "{\"coverageGeometry\":{\"type\":\"Polygon\",\"coordinates\":" + zone + "}}", supervisor.id());
  }

  private JsonNode coverage(long planId) throws Exception {
    return json.readTree(mvc.perform(get("/api/v1/fertilization/plans/" + planId + "/coverage").with(login(worker)))
      .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
  }

  private AuthDtos.User createUser(String name) {
    return users.register(new AuthDtos.RegisterRequest(name, UUID.randomUUID() + "@example.com", "test-password-123"));
  }

  private long insertBlock(String code, double west, double east) {
    return queries.insert("INSERT INTO block(field_id, code, geom, area_ha) VALUES (?, ?, ST_MakeEnvelope(?, 4, ?, 4.01, 4326), 50)", fieldId, code, west, east);
  }

  private static String box(double west, double south, double east, double north) {
    return "[[[%1$s,%2$s],[%3$s,%2$s],[%3$s,%4$s],[%1$s,%4$s]]]".formatted(west, south, east, north);
  }

  private static String closedBox(double west, double south, double east, double north) {
    return box(west, south, east, north).replace("]]]", "],[%s,%s]]]".formatted(west, south));
  }

  private static String body(String shape, String coordinates, long revision) {
    return "{\"%s\":{\"coordinates\":%s},\"reason\":\"Medición con GPS\",\"revision\":%d}".formatted(shape, coordinates, revision);
  }

  private static RequestPostProcessor login(AuthDtos.User user) {
    return authentication(UsernamePasswordAuthenticationToken.authenticated(user, null, List.of()));
  }

  private static Callable<Integer> afterBarrier(CyclicBarrier barrier, Callable<ResultActions> request) {
    return () -> {
      barrier.await();
      return request.call().andReturn().getResponse().getStatus();
    };
  }

  private ResultActions reshape(String resource, long id, String coordinates, long revision) throws Exception {
    return mvc.perform(put("/api/v1/" + resource + "/" + id + "/geometry").with(login(supervisor)).with(csrf())
      .contentType("application/json").content(body("rows".equals(resource) ? "line" : "polygon", coordinates, revision)));
  }

  private void reject(String resource, long id, String coordinates, int status, String reason) throws Exception {
    reject(resource, id, coordinates, status, reason, 0);
  }

  private void reject(String resource, long id, String coordinates, int status, String reason, long revision) throws Exception {
    reshape(resource, id, coordinates, revision).andExpect(status().is(status)).andExpect(jsonPath("$.detail").value(reason));
  }

  private JsonNode history(AuthDtos.User user, String resource, long id) throws Exception {
    return json.readTree(mvc.perform(get("/api/v1/" + resource + "/" + id + "/geometry-changes").with(login(user)))
      .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
  }
}
