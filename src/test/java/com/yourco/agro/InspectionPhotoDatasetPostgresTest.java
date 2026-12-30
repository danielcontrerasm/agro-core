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

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Runs the labeled photo collection query against PostgreSQL, from reviewed visits to the paged response. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class InspectionPhotoDatasetPostgresTest {
  private static final String DATASET = "/api/v1/labeled-inspection-photos";

  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;
  @Autowired JpaSql queries;
  @Autowired UserService users;

  private long farmId;
  private long blockId;
  private long otherFarmBlockId;
  private UsernamePasswordAuthenticationToken worker;
  private UsernamePasswordAuthenticationToken agronomist;
  private Instant visitDay;

  @BeforeEach
  void seed() {
    visitDay = Instant.now().truncatedTo(ChronoUnit.DAYS).minus(10, ChronoUnit.DAYS);
    worker = login(register("Operario QA"));
    agronomist = login(register("Agrónoma QA"));
    farmId = queries.insert("INSERT INTO farm(name) VALUES ('Finca QA de fotos')");
    long otherFarmId = queries.insert("INSERT INTO farm(name) VALUES ('Finca QA vecina')");
    queries.execute("INSERT INTO farm_membership VALUES (?, ?, 'WORKER'), (?, ?, 'AGRONOMIST'), (?, ?, 'AGRONOMIST')",
      farmId, userId(worker), farmId, userId(agronomist), otherFarmId, userId(agronomist));
    blockId = block(farmId, "F-A");
    otherFarmBlockId = block(otherFarmId, "V-A");
  }

  @Test
  void labeledPhotosListOnlyReviewedVisitsOfTheFarmWithTheirAssessment() throws Exception {
    long confirmed = visit(blockId, "SIGATOKA", 0, 6);
    review(confirmed, "CONFIRMED");
    String confirmedPhoto = photo(confirmed);
    long discarded = visit(blockId, "SIGATOKA", 1, 2);
    review(discarded, "DISCARDED");
    String discardedPhoto = photo(discarded);
    photo(visit(blockId, "SIGATOKA", 2, 3));
    long canceled = visit(blockId, "WEEVILS", 3, 4);
    review(canceled, "CONFIRMED");
    photo(canceled);
    write(post("/api/v1/inspections/" + canceled + "/cancel"), agronomist, Map.of("version", 1, "reason", "Duplicada"))
      .andExpect(status().isOk());
    long neighbor = visit(otherFarmBlockId, "SIGATOKA", 4, 5);
    review(neighbor, "CONFIRMED");
    photo(neighbor);

    dataset(agronomist, 0, 200).andExpect(status().isOk())
      .andExpect(jsonPath("photos[*].photoId", contains(confirmedPhoto, discardedPhoto)))
      .andExpect(jsonPath("photos[*].assessmentStatus", contains("CONFIRMED", "DISCARDED")))
      .andExpect(jsonPath("photos[0].contentUrl").value("/api/v1/photos/" + confirmedPhoto + "/content"))
      .andExpect(jsonPath("photos[0].farmId").value(farmId))
      .andExpect(jsonPath("photos[0].blockId").value(blockId))
      .andExpect(jsonPath("photos[0].problemCategory").value("DISEASE"))
      .andExpect(jsonPath("photos[0].affectedPlants").value(6))
      .andExpect(jsonPath("photos[0].reviewNotes").doesNotExist())
      .andExpect(jsonPath("hasMore").value(false));
  }

  @Test
  void labeledPhotosPageInVisitOrder() throws Exception {
    long first = visit(blockId, "SIGATOKA", 0, 6);
    long second = visit(blockId, "SIGATOKA", 1, 6);
    review(first, "CONFIRMED");
    review(second, "CONFIRMED");
    String firstPhoto = photo(first);
    String secondPhoto = photo(second);

    dataset(agronomist, 0, 1).andExpect(jsonPath("photos[*].photoId", contains(firstPhoto)))
      .andExpect(jsonPath("hasMore").value(true));
    dataset(agronomist, 1, 1).andExpect(jsonPath("photos[*].photoId", contains(secondPhoto)))
      .andExpect(jsonPath("hasMore").value(false));
    dataset(agronomist, 2, 1).andExpect(jsonPath("photos", hasSize(0)));
  }

  @Test
  void labeledPhotosRequireAnAgronomicRoleAndValidPaging() throws Exception {
    dataset(worker, 0, 200).andExpect(status().isForbidden());
    dataset(agronomist, 0, 0).andExpect(status().isBadRequest());
    dataset(agronomist, 0, 501).andExpect(status().isBadRequest());
    dataset(agronomist, -1, 10).andExpect(status().isBadRequest());
    dataset(agronomist, 10_001, 10).andExpect(status().isBadRequest());
    dataset(agronomist, 10_000, 500).andExpect(status().isOk());
  }

  private ResultActions dataset(UsernamePasswordAuthenticationToken user, int page, int size) throws Exception {
    return mvc.perform(get(DATASET).param("farmId", String.valueOf(farmId)).param("page", String.valueOf(page))
      .param("size", String.valueOf(size)).with(authentication(user)));
  }

  private long block(long farm, String code) {
    long fieldId = queries.insert("""
      INSERT INTO field(farm_id, name, geom) VALUES (?, 'Campo QA', ST_MakeEnvelope(-75, 4, -74.99, 4.01, 4326))
      """, farm);
    return queries.insert("INSERT INTO block(field_id, code, geom, area_ha) SELECT id, ?, geom, 10 FROM field WHERE id = ?",
      code, fieldId);
  }

  private long visit(long block, String problem, int dayOffset, int affected) throws Exception {
    var payload = Map.<String, Object>of(
      "blockId", block, "problemCode", problem, "inspectedAt", visitDay.plus(dayOffset, ChronoUnit.DAYS),
      "inspectedPlants", 20, "affectedPlants", affected, "affectedAreaHa", 0.1,
      "symptoms", "Observación de prueba", "severityPercent", 2, "severityMethod", "Evaluación visual",
      "nextVisit", "2099-01-01");
    var author = block == otherFarmBlockId ? agronomist : worker;
    return identifier(write(post("/api/v1/inspections"), author, payload).andExpect(status().isOk()));
  }

  private void review(long inspectionId, String assessment) throws Exception {
    write(patch("/api/v1/inspections/" + inspectionId), agronomist,
      Map.of("assessmentStatus", assessment, "resolved", false, "reviewNotes", "Revisión de prueba", "version", 0))
      .andExpect(status().isOk());
  }

  private String photo(long inspectionId) {
    var photoId = UUID.randomUUID().toString();
    queries.execute("""
      INSERT INTO photo_asset(id, inspection_id, original_name, content_type, size_bytes, image_data, created_by_user_id)
      VALUES (?, ?, 'hoja.jpg', 'image/jpeg', 3, ?, ?)
      """, photoId, inspectionId, new byte[] {1, 2, 3}, userId(agronomist));
    return photoId;
  }

  private ResultActions write(MockHttpServletRequestBuilder request, UsernamePasswordAuthenticationToken user,
                              Map<String, ?> payload) throws Exception {
    return mvc.perform(request.with(authentication(user)).with(csrf())
      .contentType("application/json").content(json.writeValueAsString(payload)));
  }

  private long identifier(ResultActions actions) throws Exception {
    return json.readTree(actions.andReturn().getResponse().getContentAsString()).get("id").asLong();
  }

  private AuthDtos.User register(String name) {
    return users.register(new AuthDtos.RegisterRequest(name, "photos-" + UUID.randomUUID() + "@example.com", "test-password-123"));
  }

  private static UsernamePasswordAuthenticationToken login(AuthDtos.User user) {
    return UsernamePasswordAuthenticationToken.authenticated(user, null, List.of());
  }

  private static long userId(UsernamePasswordAuthenticationToken login) {
    return ((AuthDtos.User) login.getPrincipal()).id();
  }
}
