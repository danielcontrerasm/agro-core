package com.yourco.agro;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yourco.agro.auth.AuthDtos;
import com.yourco.agro.auth.UserService;
import com.yourco.agro.inspections.InspectionDtos;
import com.yourco.agro.inspections.InspectionSampleService;
import com.yourco.agro.inspections.InspectionService;
import com.yourco.agro.persistence.JpaSql;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static com.yourco.agro.inspections.InspectionSampleDtos.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class InspectionSamplePostgresTest {
  private static final Instant COLLECTED = Instant.parse("2025-02-01T14:15:00Z");
  @Autowired UserService users;
  @Autowired JpaSql queries;
  @Autowired InspectionService inspections;
  @Autowired InspectionSampleService samples;
  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;
  private long blockId;
  private long originId;
  private long followUpId;
  private AuthDtos.User user;
  private UsernamePasswordAuthenticationToken login;

  @BeforeEach
  void createSampleFocus() {
    user = users.register(new AuthDtos.RegisterRequest("Inspectora QA", UUID.randomUUID() + "@example.com", "qa-password-123"));
    login = UsernamePasswordAuthenticationToken.authenticated(user, null, List.of());
    SecurityContextHolder.getContext().setAuthentication(login);
    long farmId = queries.insert("INSERT INTO farm(name) VALUES ('Finca QA de custodia')");
    queries.execute("INSERT INTO farm_membership VALUES (?, ?, 'WORKER')", farmId, user.id());
    long fieldId = queries.insert("""
      INSERT INTO field(farm_id, name, geom)
      VALUES (?, 'Campo QA de muestras', ST_MakeEnvelope(-75, 4, -74.99, 4.01, 4326))
      """, farmId);
    blockId = queries.insert("""
      INSERT INTO block(field_id, code, geom, area_ha) SELECT id, 'B-MUESTRAS', geom, 12 FROM field WHERE id = ?
      """, fieldId);
    originId = createVisit(null);
    followUpId = createVisit(originId);
  }

  @AfterEach
  void clearIdentity() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void recordsIndependentSamplesAndChronologicalCustodyFromRelatedVisits() {
    var collect = new CollectSample(UUID.randomUUID(), "SUELO-1", "Suelo", "Bloque norte", COLLECTED, "Equipo QA");
    var soil = samples.collectSample(originId, collect);
    var root = samples.collectSample(followUpId, new CollectSample(UUID.randomUUID(), "RAIZ-1", "Raíz",
      "Surco oeste", COLLECTED, "Equipo QA"));
    assertThat(samples.listSamples(followUpId)).extracting(Sample::id).containsExactly(root.id(), soil.id());

    var transfer = event(CustodyEventType.TRANSFERRED, 0, 30, "Custodio QA");
    samples.recordEvent(followUpId, soil.id(), transfer);
    var dispatch = event(CustodyEventType.DISPATCHED, 1, 60, "Transporte QA");
    samples.recordEvent(originId, soil.id(), dispatch);
    var receipt = new RecordCustodyEvent(UUID.randomUUID(), 2L, CustodyEventType.RECEIVED,
      COLLECTED.plusSeconds(90), "Laboratorio QA", "Sello íntegro");
    samples.recordEvent(followUpId, soil.id(), receipt);

    var stored = samples.getSample(originId, soil.id());
    assertThat(stored.status()).isEqualTo(SampleStatus.RECEIVED);
    assertThat(stored.version()).isEqualTo(3);
    assertThat(stored.currentHolder()).isEqualTo("Laboratorio QA");
    assertThat(stored.events()).extracting(CustodyEvent::sender).containsExactly("Equipo QA", "Custodio QA", "Transporte QA");
    assertThat(stored.events()).extracting(CustodyEvent::recordedByUserId).containsOnly(user.id());
    assertThat(stored.events().get(2).notes()).isEqualTo("Sello íntegro");
    assertThat(stored.events().get(2).inspectionId()).isEqualTo(followUpId);
    assertThat(samples.recordEvent(followUpId, soil.id(), receipt)).isEqualTo(stored);
    assertThat(samples.recordEvent(followUpId, soil.id(), transfer)).isEqualTo(stored);
    assertThat(samples.collectSample(originId, collect)).isEqualTo(stored);
    assertThat(samples.getSample(originId, root.id()).status()).isEqualTo(SampleStatus.COLLECTED);
  }

  @Test
  void rejectsReferenceReuseInvalidCustodySequenceAndStaleRequests() {
    var collect = new CollectSample(UUID.randomUUID(), "REF-01", "Hoja", "Bloque", COLLECTED, "Equipo QA");
    var sample = samples.collectSample(originId, collect);
    expectStatus(HttpStatus.CONFLICT, () -> samples.collectSample(followUpId, collect));
    expectStatus(HttpStatus.CONFLICT, () -> samples.collectSample(followUpId,
      new CollectSample(UUID.randomUUID(), "REF-01", "Raíz", "Bloque", COLLECTED, "Equipo QA")));
    expectStatus(HttpStatus.BAD_REQUEST, () -> samples.collectSample(followUpId,
      new CollectSample(UUID.randomUUID(), "FUTURA", "Hoja", "Bloque", Instant.now().plusSeconds(600), "Equipo QA")));
    expectStatus(HttpStatus.CONFLICT, () -> samples.recordEvent(originId, sample.id(), event(CustodyEventType.RECEIVED, 0, 30, "Laboratorio")));
    expectStatus(HttpStatus.BAD_REQUEST, () -> samples.recordEvent(originId, sample.id(), event(CustodyEventType.DISPATCHED, 0, -1, "Mensajería")));
    var dispatch = event(CustodyEventType.DISPATCHED, 0, 60, "Mensajería");
    samples.recordEvent(originId, sample.id(), dispatch);
    expectStatus(HttpStatus.CONFLICT, () -> samples.recordEvent(originId, sample.id(),
      new RecordCustodyEvent(dispatch.requestId(), 0L, dispatch.type(), dispatch.occurredAt(), "Otra persona", null)));
    expectStatus(HttpStatus.CONFLICT, () -> samples.recordEvent(followUpId, sample.id(), event(CustodyEventType.TRANSFERRED, 0, 65, "Mensajería")));
    expectStatus(HttpStatus.CONFLICT, () -> samples.recordEvent(followUpId, sample.id(), event(CustodyEventType.DISPATCHED, 1, 65, "Mensajería")));
    expectStatus(HttpStatus.BAD_REQUEST, () -> samples.recordEvent(followUpId, sample.id(), event(CustodyEventType.RECEIVED, 1, 59, "Laboratorio")));
    samples.recordEvent(followUpId, sample.id(), event(CustodyEventType.RECEIVED, 1, 60, "Laboratorio"));
    expectStatus(HttpStatus.CONFLICT, () -> samples.recordEvent(followUpId, sample.id(), event(CustodyEventType.TRANSFERRED, 2, 68, "Otro custodio")));
    assertThat(samples.getSample(originId, sample.id()).events()).hasSize(2);
  }

  @Test
  void scopesSampleRoutesToFocusAndMembershipAndPreservesReadAccessAfterAnnulment() throws Exception {
    long separateFocusId = createVisit(null);
    var collect = new CollectSample(UUID.randomUUID(), "REF-HTTP", "Suelo", "Sector sur", COLLECTED, "Equipo QA");
    String payload = json.writeValueAsString(collect);
    String collection = sampleUrl(originId);
    mvc.perform(post(collection).with(authentication(login)).contentType("application/json").content(payload))
      .andExpect(status().isForbidden());
    mvc.perform(post(collection).with(authentication(login)).with(csrf()).contentType("application/json").content("{}"))
      .andExpect(status().isBadRequest());
    var created = mvc.perform(post(collection).with(authentication(login)).with(csrf())
        .contentType("application/json").content(payload)).andExpect(status().isCreated())
      .andExpect(jsonPath("$.collectedBy").value("Equipo QA")).andReturn().getResponse();
    long sampleId = json.readTree(created.getContentAsString()).path("id").longValue();
    mvc.perform(get(created.getHeader("Location")).with(authentication(login)))
      .andExpect(status().isOk()).andExpect(jsonPath("$.focusId").value(originId));
    mvc.perform(get(sampleUrl(separateFocusId) + "/" + sampleId).with(authentication(login)))
      .andExpect(status().isNotFound());
    String history = sampleUrl(followUpId) + "/" + sampleId + "/custody-events";
    String dispatch = json.writeValueAsString(event(CustodyEventType.DISPATCHED, 0, 120, "Transporte"));
    mvc.perform(post(sampleUrl(separateFocusId) + "/" + sampleId + "/custody-events")
        .with(authentication(login)).with(csrf()).contentType("application/json").content(dispatch))
      .andExpect(status().isNotFound());
    var dispatched = mvc.perform(post(history).with(authentication(login)).with(csrf())
        .contentType("application/json").content(dispatch)).andExpect(status().isCreated()).andReturn().getResponse();
    mvc.perform(get(dispatched.getHeader("Location")).with(authentication(login)))
      .andExpect(status().isOk()).andExpect(jsonPath("$.sender").value("Equipo QA"));
    queries.execute("UPDATE phytosanitary_inspection SET canceled_at = now(), canceled_by_user_id = ?, cancellation_reason = 'QA' WHERE id = ?",
      user.id(), followUpId);
    mvc.perform(get(sampleUrl(followUpId)).with(authentication(login))).andExpect(status().isOk())
      .andExpect(jsonPath("$[0].events[0].recipient").value("Transporte"));
    mvc.perform(post(history).with(authentication(login)).with(csrf()).contentType("application/json")
        .content(json.writeValueAsString(event(CustodyEventType.RECEIVED, 1, 160, "Laboratorio"))))
      .andExpect(status().isConflict());
    var outsider = UsernamePasswordAuthenticationToken.authenticated(new AuthDtos.User(-1L, "Externo", "qa@example.com"), null, List.of());
    mvc.perform(get(collection).with(authentication(outsider))).andExpect(status().isForbidden());
    mvc.perform(post(history).with(authentication(outsider)).with(csrf()).contentType("application/json").content(dispatch))
      .andExpect(status().isForbidden());
  }

  private String sampleUrl(long inspectionId) {
    return "/api/v1/inspections/" + inspectionId + "/focus/samples";
  }

  private long createVisit(Long parentId) {
    return inspections.create(new InspectionDtos.CreateRequest(blockId, null, "SIGATOKA", COLLECTED, 10, 1,
      0.2, "Observación QA", 10.0, "Visual", LocalDate.of(2025, 2, 5), parentId)).id();
  }

  private RecordCustodyEvent event(CustodyEventType type, long version, long secondsFromCollection, String recipient) {
    return new RecordCustodyEvent(UUID.randomUUID(), version, type, COLLECTED.plusSeconds(secondsFromCollection), recipient, null);
  }

  private void expectStatus(HttpStatus status, org.assertj.core.api.ThrowableAssert.ThrowingCallable operation) {
    assertThatThrownBy(operation).isInstanceOfSatisfying(ResponseStatusException.class,
      ex -> assertThat(ex.getStatusCode()).isEqualTo(status));
  }
}
