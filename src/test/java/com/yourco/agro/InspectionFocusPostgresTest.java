package com.yourco.agro;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yourco.agro.auth.AuthDtos;
import com.yourco.agro.auth.UserService;
import com.yourco.agro.inspections.InspectionDtos;
import com.yourco.agro.inspections.InspectionFocusDtos.*;
import com.yourco.agro.inspections.InspectionFocusService;
import com.yourco.agro.inspections.InspectionSampleDtos.CollectSample;
import com.yourco.agro.inspections.InspectionSampleService;
import com.yourco.agro.inspections.InspectionService;
import com.yourco.agro.persistence.JpaSql;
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

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class InspectionFocusPostgresTest {
  @Autowired UserService users;
  @Autowired JpaSql queries;
  @Autowired InspectionService inspections;
  @Autowired InspectionFocusService focuses;
  @Autowired InspectionSampleService samples;
  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;

  private long farmId;
  private long blockId;
  private long rowId;
  private AuthDtos.User inspector;
  private UsernamePasswordAuthenticationToken login;

  @BeforeEach
  void createInspectionLocation() {
    inspector = users.register(new AuthDtos.RegisterRequest("Inspector QA",
      "focus-" + UUID.randomUUID() + "@example.com", "test-password-123"));
    login = UsernamePasswordAuthenticationToken.authenticated(inspector, null, List.of());
    SecurityContextHolder.getContext().setAuthentication(login);
    farmId = queries.insert("INSERT INTO farm(name) VALUES ('Finca QA de focos')");
    queries.execute("INSERT INTO farm_membership VALUES (?, ?, 'AGRONOMIST')", farmId, inspector.id());
    long fieldId = queries.insert("""
      INSERT INTO field(farm_id, name, geom)
      VALUES (?, 'Campo QA', ST_MakeEnvelope(-75, 4, -74.99, 4.01, 4326))
      """, farmId);
    blockId = queries.insert("""
      INSERT INTO block(field_id, code, geom, area_ha) SELECT id, 'B-QA', geom, 12 FROM field WHERE id = ?
      """, fieldId);
    rowId = queries.insert("""
      INSERT INTO row_line(block_id, row_code, geom)
      VALUES (?, 'S-QA', ST_GeomFromText('LINESTRING(-75 4.005, -74.99 4.005)', 4326))
      """, blockId);
  }

  @AfterEach
  void clearIdentity() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void recordsRevisionsAcrossFollowUpsAndKeepsHistoryAfterCancellation() {
    long origin = createVisit(rowId, null);
    long followUp = createVisit(rowId, origin);
    long lastVisit = createVisit(rowId, followUp);
    assertThat(focuses.getHistory(lastVisit)).isEqualTo(new FocusHistory(origin, List.of()));
    var firstRequest = capture(new FocusPoint(List.of(-74.995, 4.005)), 0);
    var first = focuses.recordRevision(origin, firstRequest);
    var secondRequest = capture(new FocusPolygon(List.of(List.of(
      List.of(-74.997, 4.004), List.of(-74.993, 4.004), List.of(-74.995, 4.007), List.of(-74.997, 4.004)))), 1);
    var second = focuses.recordRevision(lastVisit, secondRequest);

    assertThat(second.focusId()).isEqualTo(origin);
    assertThat(second.inspectionId()).isEqualTo(lastVisit);
    assertThat(second.recordedByUserId()).isEqualTo(inspector.id());
    assertThat(second.geometry()).isEqualTo(secondRequest.geometry());
    assertThat(second.version()).isEqualTo(2);
    assertThat(focuses.listLatest(farmId)).containsExactly(second);
    assertThat(focuses.getHistory(followUp).revisions()).containsExactly(second, first);
    assertThat(focuses.recordRevision(origin, firstRequest)).isEqualTo(first);
    assertThatThrownBy(() -> focuses.recordRevision(followUp, firstRequest))
      .isInstanceOfSatisfying(ResponseStatusException.class, ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
    assertThatThrownBy(() -> focuses.recordRevision(followUp, capture(first.geometry(), 1)))
      .isInstanceOfSatisfying(ResponseStatusException.class, ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));

    inspections.cancel(lastVisit, new InspectionDtos.CancelRequest("Registro de prueba", 0L));
    assertThat(focuses.recordRevision(lastVisit, secondRequest)).isEqualTo(second);
    assertThatThrownBy(() -> focuses.recordRevision(lastVisit, capture(first.geometry(), 2)))
      .isInstanceOfSatisfying(ResponseStatusException.class, ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
    assertThat(focuses.getHistory(lastVisit).revisions()).containsExactly(second, first);
  }

  @Test
  void rejectsInvalidGeometryOutsideBlockOrAwayFromAssignedRow() {
    long inspectionId = createVisit(rowId, null);
    List<FocusGeometry> invalid = List.of(
      new FocusPoint(List.of(-74.0, 4.005)), new FocusPoint(List.of(-74.995, 4.006)),
      new FocusPoint(List.of(181.0, 4.005)), new FocusPoint(List.of(-74.995, 4.005, 2.0)),
      new FocusPolygon(List.of(List.of(List.of(-74.999, 4.003), List.of(-74.992, 4.008),
        List.of(-74.999, 4.008), List.of(-74.992, 4.003), List.of(-74.999, 4.003)))),
      new FocusPolygon(List.of(List.of(List.of(-75.001, 4.004), List.of(-74.992, 4.004),
        List.of(-74.992, 4.008), List.of(-75.001, 4.004)))),
      new FocusPolygon(List.of(List.of(List.of(-74.999, 4.006), List.of(-74.992, 4.006),
        List.of(-74.992, 4.008), List.of(-74.999, 4.006)))));
    for (var geometry : invalid) {
      assertThatThrownBy(() -> focuses.recordRevision(inspectionId, capture(geometry, 0)))
        .isInstanceOfSatisfying(ResponseStatusException.class, ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
    }
    assertThat(focuses.getHistory(inspectionId).revisions()).isEmpty();
    assertThat(focuses.recordRevision(inspectionId, capture(new FocusPoint(List.of(-75.0, 4.005)), 0)).version())
      .isEqualTo(1);
  }

  @Test
  void getEvolutionFromAFollowUpComparesOnlyVisitsAndInterventionsOfItsFocus() throws Exception {
    long origin = createVisit(rowId, null);
    long otherFocus = createVisit(rowId, null);
    long laterBranch = createVisit(rowId, origin, LocalDate.of(2026, 1, 13));
    long earlyBranch = createVisit(rowId, origin, LocalDate.of(2026, 1, 12));
    long descendant = createVisit(rowId, earlyBranch, LocalDate.of(2026, 1, 13));
    queries.execute("UPDATE phytosanitary_inspection SET affected_area_ha = NULL WHERE id = ?", origin);
    var collectionTime = Instant.parse("2026-01-12T14:30:00Z");
    samples.collectSample(earlyBranch, new CollectSample(UUID.randomUUID(), "M-1", "Hoja", "Surco QA",
      collectionTime, "Inspector QA"));
    samples.collectSample(otherFocus, new CollectSample(UUID.randomUUID(), "M-2", "Suelo", "Surco QA",
      collectionTime, "Inspector QA"));
    var treatment = new InspectionDtos.TreatmentRequest(Instant.parse("2026-01-13T09:00:00Z"),
      "Intervención registrada", null, null, null, null, null);
    inspections.addTreatment(descendant, treatment);
    inspections.addTreatment(otherFocus, treatment);
    inspections.cancel(earlyBranch, new InspectionDtos.CancelRequest("Inspección duplicada", 0L));

    var response = mvc.perform(get("/api/v1/inspections/{id}/focus/evolution", descendant).with(authentication(login)))
      .andExpect(status().isOk()).andReturn().getResponse();
    var history = json.readValue(response.getContentAsByteArray(), FocusEvolution.class);
    assertThat(history.focusId()).isEqualTo(origin);
    assertThat(history.visits()).extracting(EvolutionVisit::inspectionId)
      .containsExactly(origin, earlyBranch, laterBranch, descendant);
    var initial = history.visits().get(0);
    assertThat(initial.parentInspectionId()).isNull();
    assertThat(initial.affectedAreaHa()).isNull();
    assertThat(initial.inspectedPlants()).isEqualTo(20);
    assertThat(initial.affectedPlants()).isEqualTo(4);
    assertThat(initial.incidencePercent()).isEqualTo(20);
    assertThat(initial.severityPercent()).isEqualTo(10);
    assertThat(initial.severityMethod()).isEqualTo("Visual");
    assertThat(initial.samples()).isEmpty();
    assertThat(initial.treatments()).isEmpty();
    var annulled = history.visits().get(1);
    assertThat(annulled.canceledAt()).isNotNull();
    assertThat(annulled.samples()).singleElement().satisfies(sample -> {
      assertThat(sample.reference()).isEqualTo("M-1");
      assertThat(sample.matrix()).isEqualTo("Hoja");
      assertThat(sample.collectedAt()).isEqualTo(collectionTime);
    });
    var followed = history.visits().get(3);
    assertThat(followed.parentInspectionId()).isEqualTo(earlyBranch);
    assertThat(followed.treatments()).singleElement().satisfies(applied -> {
      assertThat(applied.description()).isEqualTo(treatment.description());
      assertThat(applied.occurredAt()).isEqualTo(treatment.occurredAt());
    });
  }

  @Test
  void returnsGeoJsonAndScopesFocusRoutesToFarmMembers() throws Exception {
    long inspectionId = createVisit(null, null);
    String historyPath = "/api/v1/inspections/" + inspectionId + "/focus";
    String request = json.writeValueAsString(capture(new FocusPoint(List.of(-74.995, 4.004)), 0));
    mvc.perform(post(historyPath + "/revisions").with(authentication(login)).contentType("application/json").content(request))
      .andExpect(status().isForbidden());
    String wrongCrs = request.replace("\"type\":\"Point\"", "\"type\":\"Point\",\"crs\":\"EPSG:3857\"");
    mvc.perform(post(historyPath + "/revisions").with(authentication(login)).with(csrf())
      .contentType("application/json").content(wrongCrs)).andExpect(status().isBadRequest());
    var response = mvc.perform(post(historyPath + "/revisions").with(authentication(login)).with(csrf())
        .contentType("application/json").content(request))
      .andExpect(status().isCreated()).andExpect(jsonPath("$.geometry.type").value("Point"))
      .andExpect(jsonPath("$.geometry.coordinates[0]").value(-74.995))
      .andExpect(jsonPath("$.focusId").value(inspectionId)).andReturn().getResponse();
    String location = response.getHeader("Location");
    assertThat(location).startsWith(historyPath + "/revisions/");
    mvc.perform(get(location).with(authentication(login))).andExpect(status().isOk());
    mvc.perform(get("/api/v1/inspection-focuses").param("farmId", Long.toString(farmId)).with(authentication(login)))
      .andExpect(status().isOk()).andExpect(jsonPath("$[0].recordedByName").value("Inspector QA"));
    var otherUser = new AuthDtos.User(-1L, "Externo", "externo@example.com");
    var otherLogin = UsernamePasswordAuthenticationToken.authenticated(otherUser, null, List.of());
    mvc.perform(get(historyPath).with(authentication(otherLogin))).andExpect(status().isForbidden());
    mvc.perform(get(historyPath + "/evolution").with(authentication(otherLogin))).andExpect(status().isForbidden());
    mvc.perform(get(historyPath + "/evolution").with(anonymous())).andExpect(status().isUnauthorized());
    mvc.perform(post(historyPath + "/revisions").with(authentication(otherLogin)).with(csrf())
      .contentType("application/json").content(request)).andExpect(status().isForbidden());
    mvc.perform(get("/api/v1/inspection-focuses").param("farmId", Long.toString(farmId)).with(authentication(otherLogin)))
      .andExpect(status().isForbidden());
  }

  private long createVisit(Long targetRow, Long parent) {
    return createVisit(targetRow, parent, LocalDate.of(2026, 1, 10));
  }

  private long createVisit(Long targetRow, Long parent, LocalDate day) {
    return inspections.create(new InspectionDtos.CreateRequest(blockId, targetRow, "SIGATOKA",
      day.atStartOfDay(ZoneOffset.UTC).toInstant(), 20, 4, 0.5, "Observación QA", 10.0, "Visual",
      day.plusDays(2), parent)).id();
  }

  @Test
  void recordRevisionAcceptsAPointSnappedToADiagonalRowAndRejectsOneBesideIt() {
    long diagonalRowId = queries.insert("""
      INSERT INTO row_line(block_id, row_code, geom)
      VALUES (?, 'S-DIAGONAL', ST_GeomFromText('LINESTRING(-74.999 4.001, -74.991 4.009)', 4326))
      """, blockId);
    long inspectionId = createVisit(diagonalRowId, null);
    var onRow = new FocusPoint(List.of(-74.99502477335982, 4.00497522664018));
    var besideRow = new FocusPoint(List.of(-74.99502477335982, 4.00498522664018));

    assertThatThrownBy(() -> focuses.recordRevision(inspectionId, capture(besideRow, 0)))
      .isInstanceOfSatisfying(ResponseStatusException.class,
        error -> assertThat(error.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
    assertThat(focuses.recordRevision(inspectionId, capture(onRow, 0)).geometry()).isEqualTo(onRow);
  }

  private RecordRevision capture(FocusGeometry geometry, long version) {
    return new RecordRevision(geometry, "Recorrido en campo", new BigDecimal("1.500"), version, UUID.randomUUID());
  }
}
