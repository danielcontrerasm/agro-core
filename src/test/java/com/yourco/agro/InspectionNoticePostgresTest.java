package com.yourco.agro;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yourco.agro.auth.AuthDtos;
import com.yourco.agro.inspections.InspectionDtos;
import com.yourco.agro.inspections.InspectionService;
import com.yourco.agro.persistence.JpaSql;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class InspectionNoticePostgresTest {
  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;
  @Autowired JpaSql queries;
  @Autowired InspectionService inspections;

  private AuthDtos.User agronomist;
  private AuthDtos.User admin;
  private AuthDtos.User worker;
  private AuthDtos.User outsider;
  private long blockId;
  private long originId;
  private long followUpId;
  private long otherFocusId;

  @BeforeEach
  void createInspectionFocusAndMembers() {
    long farm = queries.insert("INSERT INTO farm(name) VALUES ('Finca QA de avisos')");
    long otherFarm = queries.insert("INSERT INTO farm(name) VALUES ('Otra finca QA de avisos')");
    agronomist = member(farm, "Agrónoma QA", "AGRONOMIST");
    admin = member(farm, "Administradora QA", "ADMIN");
    worker = member(farm, "Operario QA", "WORKER");
    outsider = member(otherFarm, "Supervisora externa", "SUPERVISOR");
    long field = queries.insert("""
      INSERT INTO field(farm_id, name, geom)
      VALUES (?, 'Campo QA de avisos', ST_MakeEnvelope(-75, 4, -74.99, 4.01, 4326))
      """, farm);
    blockId = queries.insert("""
      INSERT INTO block(field_id, code, geom, area_ha) SELECT id, 'B-AVISOS', geom, 12 FROM field WHERE id = ?
      """, field);
    SecurityContextHolder.getContext().setAuthentication(login(agronomist));
    originId = createVisit(null);
    followUpId = createVisit(originId);
    otherFocusId = createVisit(null);
    SecurityContextHolder.clearContext();
  }

  @AfterEach
  void clearIdentity() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void followsRecommendationAuthorizationDispatchAndReceiptAcrossFocusVisits() throws Exception {
    long evidenceId = addEvidence(followUpId);
    var selection = Map.of("kind", "EVIDENCE", "sourceId", String.valueOf(evidenceId));
    String originNotices = notices(originId);
    String followUpNotices = notices(followUpId);
    getAs(originNotices + "/evidence-options", worker).andExpect(status().isOk())
      .andExpect(jsonPath("$[0].sourceId").value(String.valueOf(evidenceId)))
      .andExpect(jsonPath("$[0].inspectionId").value(followUpId));

    var draft = draft(List.of(selection));
    String revisions = "/api/v1/inspections/" + originId + "/focus/revisions";
    var pinpoint = Map.of("geometry", Map.of("type", "Point", "coordinates", List.of(-74.995, 4.005)),
      "captureMethod", "GPS de QA", "version", 0, "requestId", UUID.randomUUID());
    long focusRevisionId = body(postAs(revisions, worker, pinpoint).andExpect(status().isCreated())).get("id").asLong();
    var created = postAs(originNotices, worker, draft).andExpect(status().isCreated());
    long noticeId = body(created).get("id").asLong();
    String noticePath = originNotices + "/" + noticeId;
    String followUpPath = followUpNotices + "/" + noticeId;
    created.andExpect(header().string("Location", noticePath))
      .andExpect(jsonPath("$.status").value("DRAFT")).andExpect(jsonPath("$.version").value(0))
      .andExpect(jsonPath("$.focusId").value(originId)).andExpect(jsonPath("$.inspectionId").value(originId))
      .andExpect(jsonPath("$.focusRevisionId").value(focusRevisionId)).andExpect(jsonPath("$.focusRevisionVersion").value(1))
      .andExpect(jsonPath("$.blockId").value(blockId)).andExpect(jsonPath("$.problemCode").value("SIGATOKA"))
      .andExpect(jsonPath("$.cause").value(draft.get("cause"))).andExpect(jsonPath("$.authority").value(draft.get("authority")))
      .andExpect(jsonPath("$.protocol").value(draft.get("protocol"))).andExpect(jsonPath("$.protocolVersion").value("2"))
      .andExpect(jsonPath("$.createdByUserId").value(worker.id())).andExpect(jsonPath("$.createdAt").isNotEmpty())
      .andExpect(jsonPath("$.evidence[0].sourceId").value(String.valueOf(evidenceId)))
      .andExpect(jsonPath("$.evidence[0].inspectionId").value(followUpId))
      .andExpect(jsonPath("$.evidence[0].label").isNotEmpty());
    postAs(originNotices, worker, draft).andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(noticeId));
    getAs(followUpNotices, worker).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
    var recommendation = event("RECOMMEND", 0);
    recommendation.put("reason", "Revisar el hallazgo y remitir las evidencias");
    postAs(followUpPath + "/events", agronomist, recommendation).andExpect(status().isCreated())
      .andExpect(jsonPath("$.status").value("RECOMMENDED"));
    postAs(noticePath + "/events", admin, event("AUTHORIZE", 1)).andExpect(status().isCreated())
      .andExpect(jsonPath("$.status").value("AUTHORIZED"));
    var dispatch = event("SEND", 2);
    postAs(followUpPath + "/events", admin, dispatch).andExpect(status().isBadRequest());
    dispatch.put("channel", "Ventanilla");
    postAs(followUpPath + "/events", admin, dispatch).andExpect(status().isCreated())
      .andExpect(jsonPath("$.status").value("SENT"));
    var receipt = event("ACKNOWLEDGE", 3);
    postAs(noticePath + "/events", admin, receipt).andExpect(status().isBadRequest());
    receipt.put("receiptReference", "QA-RAD-42");
    postAs(noticePath + "/events", admin, receipt).andExpect(status().isCreated())
      .andExpect(jsonPath("$.status").value("ACKNOWLEDGED"));
    postAs(noticePath + "/events", admin, receipt).andExpect(status().isCreated());

    var saved = body(getAs(followUpPath, worker).andExpect(status().isOk()));
    assertThat(saved.get("version").asInt()).isEqualTo(4);
    var history = saved.get("events");
    assertThat(history).hasSize(4);
    assertThat(history.get(0).get("action").asText()).isEqualTo("RECOMMEND");
    assertThat(history.get(0).get("inspectionId").asLong()).isEqualTo(followUpId);
    assertThat(history.get(0).get("recordedByUserId").asLong()).isEqualTo(agronomist.id());
    assertThat(history.get(0).get("reason").asText()).isEqualTo(recommendation.get("reason"));
    assertThat(history.get(1).get("action").asText()).isEqualTo("AUTHORIZE");
    assertThat(history.get(1).get("recordedByUserId").asLong()).isEqualTo(admin.id());
    assertThat(history.get(2).get("channel").asText()).isEqualTo("Ventanilla");
    assertThat(history.get(3).get("receiptReference").asText()).isEqualTo("QA-RAD-42");
    for (JsonNode decision : history) {
      assertThat(Instant.parse(decision.get("occurredAt").asText())).isAfter(Instant.EPOCH);
      assertThat(Instant.parse(decision.get("recordedAt").asText())).isAfter(Instant.EPOCH);
    }
    getAs("/api/v1/inspections/" + originId, worker).andExpect(status().isOk())
      .andExpect(jsonPath("$.assessmentStatus").value("SUSPECTED")).andExpect(jsonPath("$.version").value(0));
    getAs("/api/v1/inspections/" + followUpId + "/reviews", worker).andExpect(status().isOk())
      .andExpect(jsonPath("$.length()").value(0));
  }

  @Test
  void retainsSelectedPhotoAndLaboratoryEvidenceAsRecordedAtCreation() throws Exception {
    String photoId = UUID.randomUUID().toString();
    queries.execute("""
      INSERT INTO photo_asset(id, inspection_id, original_name, content_type, size_bytes, image_data, created_by_user_id)
      VALUES (?, ?, 'hoja.jpg', 'image/jpeg', 4, decode('ffd8ffd9', 'hex'), ?)
      """, photoId, originId, worker.id());
    long resultId = queries.insert("""
      INSERT INTO inspection_laboratory_result(inspection_id, sample_reference, laboratory, sampled_on, result_on,
        outcome, created_by_user_id)
      VALUES (?, 'M-45', 'Laboratorio QA', DATE '2025-12-01', DATE '2025-12-04', 'INCONCLUSIVE', ?)
      """, followUpId, agronomist.id());
    var photo = Map.of("kind", "PHOTO", "sourceId", photoId);
    var result = Map.of("kind", "LAB_RESULT", "sourceId", String.valueOf(resultId));
    String base = notices(originId);

    long noticeId = body(postAs(base, worker, draft(List.of(photo, result))).andExpect(status().isCreated()))
      .get("id").asLong();
    queries.execute("UPDATE photo_asset SET original_name = 'nuevo.jpg' WHERE id = ?", photoId);
    var recorded = body(getAs(base + "/" + noticeId, worker).andExpect(status().isOk())).get("evidence");
    assertThat(recorded).hasSize(2);
    assertThat(recorded.get(0).get("kind").asText()).isEqualTo("PHOTO");
    assertThat(recorded.get(0).get("sourceId").asText()).isEqualTo(photoId);
    assertThat(recorded.get(0).get("label").asText()).isEqualTo("hoja.jpg");
    assertThat(recorded.get(1).get("kind").asText()).isEqualTo("LAB_RESULT");
    assertThat(recorded.get(1).get("inspectionId").asLong()).isEqualTo(followUpId);
    assertThat(recorded.get(1).get("sourceId").asText()).isEqualTo(String.valueOf(resultId));
    assertThat(recorded.get(1).get("label").asText()).contains("M-45", "Laboratorio QA");
  }

  @Test
  void restrictsDecisionsByFarmAndRoleAndPreservesTheLastAcceptedVersion() throws Exception {
    String base = notices(originId);
    var draft = draft(List.of());
    mvc.perform(get(base)).andExpect(status().isUnauthorized());
    mvc.perform(post(base).with(authentication(login(worker))).contentType(MediaType.APPLICATION_JSON)
      .content(json.writeValueAsBytes(draft))).andExpect(status().isForbidden());
    postAs(base, outsider, draft).andExpect(status().isForbidden());
    long noticeId = body(postAs(base, worker, draft).andExpect(status().isCreated())).get("id").asLong();
    String notice = base + "/" + noticeId;
    String events = notice + "/events";
    getAs(notice, outsider).andExpect(status().isForbidden());
    getAs(notices(otherFocusId) + "/" + noticeId, admin).andExpect(status().isNotFound());

    var alteredDraft = new LinkedHashMap<>(draft);
    alteredDraft.put("cause", "Otra causa");
    postAs(base, worker, alteredDraft).andExpect(status().isConflict());
    postAs(events, admin, event("AUTHORIZE", 0)).andExpect(status().isConflict());
    var review = event("RECOMMEND", 0);
    review.put("reason", "Recomendación técnica QA");
    postAs(events, worker, review).andExpect(status().isForbidden());
    postAs(events, agronomist, review).andExpect(status().isCreated());
    var changed = new LinkedHashMap<>(review);
    changed.put("reason", "Un motivo distinto");
    postAs(events, agronomist, changed).andExpect(status().isConflict());
    postAs(events, agronomist, event("AUTHORIZE", 1)).andExpect(status().isForbidden());
    postAs(events, admin, event("AUTHORIZE", 0)).andExpect(status().isConflict());
    postAs(events, admin, event("AUTHORIZE", 1)).andExpect(status().isCreated());
    var dispatch = event("SEND", 2);
    dispatch.put("channel", "Ventanilla");
    dispatch.put("occurredAt", "2024-01-01T12:00:00Z");
    postAs(events, admin, dispatch).andExpect(status().isBadRequest());
    dispatch.put("occurredAt", Instant.now().plusSeconds(600).toString());
    postAs(events, admin, dispatch).andExpect(status().isBadRequest());
    dispatch.remove("occurredAt");
    dispatch.put("receiptReference", "Radicado en ventanilla");
    postAs(events, worker, dispatch).andExpect(status().isForbidden());
    postAs(events, admin, dispatch).andExpect(status().isCreated())
      .andExpect(jsonPath("$.status").value("ACKNOWLEDGED")).andExpect(jsonPath("$.version").value(3));
    var secondReceipt = event("ACKNOWLEDGE", 3);
    secondReceipt.put("receiptReference", "Otra referencia");
    postAs(events, admin, secondReceipt).andExpect(status().isConflict());
    getAs(notice, worker).andExpect(status().isOk())
      .andExpect(jsonPath("$.events.length()").value(3));
  }

  @Test
  void rejectsInvalidDraftsAndUnrelatedEvidenceWithoutSavingANotice() throws Exception {
    var base = notices(originId);
    var invalid = draft(List.of());
    invalid.put("authority", " ");
    postAs(base, agronomist, invalid).andExpect(status().isBadRequest());
    invalid = draft(List.of());
    invalid.put("protocolVersion", "x".repeat(101));
    postAs(base, agronomist, invalid).andExpect(status().isBadRequest());
    invalid = draft(List.of());
    invalid.remove("cause");
    postAs(base, agronomist, invalid).andExpect(status().isBadRequest());
    long unrelatedId = addEvidence(otherFocusId);
    var wrong = Map.of("kind", "EVIDENCE", "sourceId", String.valueOf(unrelatedId));
    postAs(base, agronomist, draft(List.of(wrong))).andExpect(status().isBadRequest());
    var selected = Map.of("kind", "EVIDENCE", "sourceId", String.valueOf(addEvidence(originId)));
    postAs(base, agronomist, draft(List.of(selected, selected))).andExpect(status().isBadRequest());
    getAs(base, worker).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
  }

  @Test
  void requiresReasonsForDismissalAndCancellationAndKeepsTheDossierAfterAnnulment() throws Exception {
    var base = notices(originId);
    long dismissedId = body(postAs(base, agronomist, draft(List.of())).andExpect(status().isCreated())).get("id").asLong();
    String dismissed = base + "/" + dismissedId;
    var dismissal = event("DISMISS", 0);
    postAs(dismissed + "/events", agronomist, dismissal).andExpect(status().isBadRequest());
    dismissal.put("reason", "El caso quedó bajo seguimiento interno");
    postAs(dismissed + "/events", agronomist, dismissal).andExpect(status().isCreated())
      .andExpect(jsonPath("$.status").value("DISMISSED"));
    long canceledId = body(postAs(base, agronomist, draft(List.of())).andExpect(status().isCreated())).get("id").asLong();
    String canceled = base + "/" + canceledId;
    var cancellation = event("CANCEL", 0);
    postAs(canceled + "/events", admin, cancellation).andExpect(status().isBadRequest());
    cancellation.put("reason", "Se abrió un expediente duplicado");
    postAs(canceled + "/events", admin, cancellation).andExpect(status().isCreated())
      .andExpect(jsonPath("$.status").value("CANCELED"));

    long pendingId = body(postAs(base, worker, draft(List.of())).andExpect(status().isCreated())).get("id").asLong();
    postAs("/api/v1/inspections/" + originId + "/cancel", admin, Map.of("reason", "Anulación de la inspección", "version", 0))
      .andExpect(status().isOk());
    postAs(base, worker, draft(List.of())).andExpect(status().isConflict());
    postAs(base + "/" + pendingId + "/events", admin, cancellation).andExpect(status().isConflict());
    getAs(dismissed, worker).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DISMISSED"));
    getAs(canceled, worker).andExpect(status().isOk()).andExpect(jsonPath("$.events[0].reason").value(cancellation.get("reason")));
  }

  @Test
  void changingFieldDiagnosisAfterCreationPreservesTheDraftAndItsWorkflow() throws Exception {
    String base = notices(originId);
    var originalDraft = draft(List.of());
    var dossier = body(postAs(base, worker, originalDraft).andExpect(status().isCreated()));
    long noticeId = dossier.get("id").asLong();
    var review = Map.of("assessmentStatus", "CONFIRMED", "resolved", false, "reviewNotes", "Dictamen de campo QA", "version", 0);
    mvc.perform(patch("/api/v1/inspections/" + originId).with(authentication(login(agronomist))).with(csrf())
      .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(review))).andExpect(status().isOk());
    postAs(base, worker, draft(List.of())).andExpect(status().isConflict());
    postAs(base, worker, originalDraft).andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(noticeId));
    var recommendation = event("RECOMMEND", 0);
    recommendation.put("reason", "Remitir el expediente abierto");
    postAs(base + "/" + noticeId + "/events", agronomist, recommendation).andExpect(status().isCreated())
      .andExpect(jsonPath("$.status").value("RECOMMENDED"));
    getAs("/api/v1/inspections/" + originId, worker).andExpect(status().isOk())
      .andExpect(jsonPath("$.assessmentStatus").value("CONFIRMED")).andExpect(jsonPath("$.version").value(1));
  }

  private String notices(long inspectionId) {
    return "/api/v1/inspections/" + inspectionId + "/focus/notices";
  }

  private Map<String, Object> draft(List<Map<String, String>> evidence) {
    return new LinkedHashMap<>(Map.of("requestId", UUID.randomUUID(), "cause", "Hallazgo que requiere revisión",
      "authority", "Entidad receptora QA", "protocol", "Guía interna QA", "protocolVersion", "2", "evidence", evidence));
  }

  private Map<String, Object> event(String action, int version) {
    return new LinkedHashMap<>(Map.of("requestId", UUID.randomUUID(), "version", version, "action", action));
  }

  private long addEvidence(long inspectionId) {
    return queries.insert("""
      INSERT INTO inspection_evidence (inspection_id, kind, s3_key, content_type, created_by_user_id)
      VALUES (?, 'DOCUMENT', ?, 'application/pdf', ?)
      """, inspectionId, "inspeccion/" + inspectionId + "/reporte.pdf", agronomist.id());
  }

  private AuthDtos.User member(long farmId, String name, String role) {
    String email = UUID.randomUUID() + "@example.com";
    long id = queries.insert("INSERT INTO app_user(name, email, password_hash) VALUES (?, ?, 'fixture')", name, email);
    queries.execute("INSERT INTO farm_membership(farm_id, user_id, role) VALUES (?, ?, ?)", farmId, id, role);
    return new AuthDtos.User(id, name, email);
  }

  private long createVisit(Long parentId) {
    return inspections.create(new InspectionDtos.CreateRequest(blockId, null, "SIGATOKA",
      Instant.parse("2025-12-01T12:00:00Z"), 20, 3, 0.5, "Inspección de QA", 15.0,
      "Evaluación visual", LocalDate.of(2025, 12, 10), parentId)).id();
  }

  private UsernamePasswordAuthenticationToken login(AuthDtos.User user) {
    return UsernamePasswordAuthenticationToken.authenticated(user, null, List.of());
  }

  private ResultActions postAs(String path, AuthDtos.User user, Object body) throws Exception {
    return mvc.perform(post(path).with(authentication(login(user))).with(csrf())
      .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(body)));
  }

  private ResultActions getAs(String path, AuthDtos.User user) throws Exception {
    return mvc.perform(get(path).with(authentication(login(user))));
  }

  private JsonNode body(ResultActions response) throws Exception {
    return json.readTree(response.andReturn().getResponse().getContentAsByteArray());
  }
}
