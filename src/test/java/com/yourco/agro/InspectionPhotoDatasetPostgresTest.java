package com.yourco.agro;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yourco.agro.auth.AuthDtos;
import com.yourco.agro.auth.UserService;
import com.yourco.agro.farm.FarmBusinessDate;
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
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Runs the labeled photo collection queries against PostgreSQL, from reviewed visits to the cursor pages. */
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
  void labeledPhotosListOnlyPhotosTheReviewerCouldSeeOnReviewedVisitsOfTheFarm() throws Exception {
    long confirmed = visit(blockId, "SIGATOKA", 0, 6);
    String confirmedPhoto = photo(confirmed);
    review(confirmed, "CONFIRMED", 0);
    String lateUpload = photo(confirmed, Instant.now());
    long discarded = visit(blockId, "SIGATOKA", 1, 2);
    String discardedPhoto = photo(discarded);
    review(discarded, "DISCARDED", 0);
    photo(visit(blockId, "SIGATOKA", 2, 3));
    long canceled = visit(blockId, "WEEVILS", 3, 4);
    photo(canceled);
    review(canceled, "CONFIRMED", 0);
    write(post("/api/v1/inspections/" + canceled + "/cancel"), agronomist, Map.of("version", 1, "reason", "Duplicada"))
      .andExpect(status().isOk());
    long neighbor = visit(otherFarmBlockId, "SIGATOKA", 4, 5);
    photo(neighbor);
    review(neighbor, "CONFIRMED", 0);

    dataset(agronomist, null, 200).andExpect(status().isOk())
      .andExpect(jsonPath("photos[*].photoId", contains(confirmedPhoto, discardedPhoto)))
      .andExpect(jsonPath("photos[*].assessmentStatus", contains("CONFIRMED", "DISCARDED")))
      .andExpect(jsonPath("photos[0].contentUrl").value("/api/v1/photos/" + confirmedPhoto + "/content"))
      .andExpect(jsonPath("photos[0].farmId").value(farmId))
      .andExpect(jsonPath("photos[0].blockId").value(blockId))
      .andExpect(jsonPath("photos[0].problemCategory").value("DISEASE"))
      .andExpect(jsonPath("photos[0].affectedPlants").value(6))
      .andExpect(jsonPath("photos[0].reviewNotes").doesNotExist())
      .andExpect(jsonPath("nextCursor").value(nullValue()));

    // Once the agronomist reviews the visit again, the later upload was seen and joins the collection.
    review(confirmed, "CONFIRMED", 1);
    dataset(agronomist, null, 200)
      .andExpect(jsonPath("photos[*].photoId", containsInAnyOrder(confirmedPhoto, lateUpload, discardedPhoto)));
  }

  @Test
  void labeledPhotosResumeFromTheCursorWithNewReviewsAndReReviews() throws Exception {
    long first = visit(blockId, "SIGATOKA", 0, 6);
    long second = visit(blockId, "SIGATOKA", 1, 6);
    long older = visit(blockId, "SIGATOKA", -5, 6);
    String firstPhoto = photo(first);
    String secondPhoto = photo(second);
    String olderPhoto = photo(older);
    review(first, "CONFIRMED", 0);
    review(second, "CONFIRMED", 0);

    String cursor = cursor(dataset(agronomist, null, 1)
      .andExpect(jsonPath("photos[*].photoId", contains(firstPhoto))));
    // An older visit reviewed and a first-page visit re-reviewed between requests come after the cursor.
    review(older, "DISCARDED", 0);
    review(first, "DISCARDED", 1);
    String last = cursor(dataset(agronomist, cursor, 2)
      .andExpect(jsonPath("photos[*].photoId", contains(secondPhoto, olderPhoto))));
    dataset(agronomist, last, 2)
      .andExpect(jsonPath("photos[*].photoId", contains(firstPhoto)))
      .andExpect(jsonPath("photos[0].assessmentStatus").value("DISCARDED"))
      .andExpect(jsonPath("nextCursor").value(nullValue()));
  }

  @Test
  void labeledPhotosTakeTheCropGrowingOnTheVisitDay() throws Exception {
    LocalDate day = FarmBusinessDate.from(visitDay);
    cycle(blockId, null, "banana", "Williams", day.minusYears(1), day.minusDays(1));
    cycle(blockId, null, "plantain", "Harton", day.minusDays(1), null);
    cycle(blockId, null, "banana", "Gros Michel", day.minusDays(30), null, "CANCELED");
    long visit = visit(blockId, "SIGATOKA", 0, 6);
    photo(visit);
    review(visit, "CONFIRMED", 0);
    long bareBlock = block(farmId, "F-B");
    long bareVisit = visit(bareBlock, "SIGATOKA", 1, 6);
    photo(bareVisit);
    review(bareVisit, "CONFIRMED", 0);

    dataset(agronomist, null, 200)
      .andExpect(jsonPath("photos[0].crop").value("plantain"))
      .andExpect(jsonPath("photos[0].variety").value("Harton"))
      .andExpect(jsonPath("photos[0].cropSource").value("CYCLE"))
      .andExpect(jsonPath("photos[1].crop").value("banana"))
      .andExpect(jsonPath("photos[1].cropSource").value("BLOCK"));
  }

  @Test
  void labeledPhotosRequireAnAgronomicRoleAndValidParameters() throws Exception {
    dataset(worker, null, 200).andExpect(status().isForbidden());
    dataset(agronomist, null, 0).andExpect(status().isBadRequest());
    dataset(agronomist, null, 501).andExpect(status().isBadRequest());
    dataset(agronomist, "no-es-un-cursor", 10).andExpect(status().isBadRequest());
    dataset(agronomist, null, 500).andExpect(status().isOk());
  }

  private ResultActions dataset(UsernamePasswordAuthenticationToken user, String cursor, int size) throws Exception {
    var request = get(DATASET).param("farmId", String.valueOf(farmId)).param("size", String.valueOf(size));
    if (cursor != null) {
      request.param("cursor", cursor);
    }
    return mvc.perform(request.with(authentication(user)));
  }

  private String cursor(ResultActions actions) throws Exception {
    return json.readTree(actions.andReturn().getResponse().getContentAsString()).get("nextCursor").asText();
  }

  private void cycle(long block, Long row, String crop, String variety, LocalDate plantedOn, LocalDate closedOn) {
    cycle(block, row, crop, variety, plantedOn, closedOn, closedOn == null ? "ACTIVE" : "CLOSED");
  }

  private void cycle(long block, Long row, String crop, String variety, LocalDate plantedOn, LocalDate closedOn,
                     String status) {
    queries.execute("""
      INSERT INTO crop_cycle(block_id, row_id, code, crop, variety, status, planted_on, closed_on, created_by)
      VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
      """, block, row, "C-" + UUID.randomUUID(), crop, variety, status, plantedOn, closedOn, userId(agronomist));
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

  private void review(long inspectionId, String assessment, int version) throws Exception {
    write(patch("/api/v1/inspections/" + inspectionId), agronomist,
      Map.of("assessmentStatus", assessment, "resolved", false, "reviewNotes", "Revisión de prueba", "version", version))
      .andExpect(status().isOk());
  }

  // Uploaded on the visit day unless stated, so before any review the test makes.
  private String photo(long inspectionId) {
    return photo(inspectionId, visitDay.plus(1, ChronoUnit.HOURS));
  }

  private String photo(long inspectionId, Instant uploadedAt) {
    var photoId = UUID.randomUUID().toString();
    queries.execute("""
      INSERT INTO photo_asset(id, inspection_id, original_name, content_type, size_bytes, image_data,
        created_by_user_id, created_at)
      VALUES (?, ?, 'hoja.jpg', 'image/jpeg', 3, ?, ?, ?)
      """, photoId, inspectionId, new byte[] {1, 2, 3}, userId(agronomist), uploadedAt);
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
