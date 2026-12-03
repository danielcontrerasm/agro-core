package com.yourco.agro;

import com.yourco.agro.auth.AuthDtos;
import com.yourco.agro.auth.UserService;
import com.yourco.agro.inspections.InspectionDtos;
import com.yourco.agro.inspections.InspectionLaboratoryService;
import com.yourco.agro.inspections.InspectionSampleService;
import com.yourco.agro.inspections.InspectionService;
import com.yourco.agro.persistence.JpaSql;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static com.yourco.agro.inspections.InspectionLaboratoryDtos.*;
import static com.yourco.agro.inspections.InspectionSampleDtos.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Transactional
class InspectionLaboratoryPostgresTest {
  @Autowired UserService users;
  @Autowired JpaSql queries;
  @Autowired InspectionService inspections;
  @Autowired InspectionLaboratoryService laboratory;
  @Autowired InspectionSampleService samples;

  private long block;
  private long inspectorId;

  @BeforeEach
  void createLocation() {
    var user = users.register(new AuthDtos.RegisterRequest("Laboratorio QA",
      "lab-" + UUID.randomUUID() + "@example.com", "test-password-123"));
    inspectorId = user.id();
    SecurityContextHolder.getContext().setAuthentication(
      UsernamePasswordAuthenticationToken.authenticated(user, null, List.of()));
    long farm = queries.insert("INSERT INTO farm(name) VALUES ('Finca QA de laboratorio')");
    queries.execute("INSERT INTO farm_membership VALUES (?, ?, 'AGRONOMIST')", farm, inspectorId);
    long field = queries.insert("""
      INSERT INTO field(farm_id, name, geom)
      VALUES (?, 'Campo QA', ST_GeomFromText('POLYGON((-75 4,-74.9 4,-74.9 4.1,-75 4))',4326))
      """, farm);
    block = queries.insert("""
      INSERT INTO block(field_id, code, geom, area_ha) SELECT id, 'B-QA', geom, 10 FROM field WHERE id = ?
      """, field);
  }

  @AfterEach
  void clearIdentity() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void persistsLinkedLaboratoryResultWithNativeUuidAndDates() {
    long inspectionId = visit(null);
    var request = new RecordResult("MUESTRA-QA-1", "Laboratorio QA", LocalDate.of(2025, 12, 2),
      LocalDate.of(2025, 12, 4), Outcome.CONFIRMED, null, "Informe QA 001", UUID.randomUUID());
    var saved = laboratory.record(inspectionId, request);
    assertThat(saved.createdByUserId()).isEqualTo(inspectorId);
    assertThat(saved.sampledOn()).isEqualTo(request.sampledOn());
    assertThat(saved.resultOn()).isEqualTo(request.resultOn());
    assertThat(laboratory.record(inspectionId, request)).isEqualTo(saved);
    assertThat(laboratory.list(inspectionId)).containsExactly(saved);
    assertThat(inspections.get(inspectionId).assessmentStatus()).isEqualTo(InspectionDtos.AssessmentStatus.SUSPECTED);
    inspections.cancel(inspectionId, new InspectionDtos.CancelRequest("Inspección duplicada", 0L));
    assertThat(laboratory.list(inspectionId)).containsExactly(saved);
  }

  @Test
  void associatesAnExistingResultAndRecordsANewResultThroughAnotherVisitAfterReceipt() {
    long original = visit(null);
    long followUp = visit(original);
    long unrelated = visit(null);
    var sample = samples.collectSample(original, new CollectSample(UUID.randomUUID(), "LAB-01", "Raíz",
      "Sur del bloque", Instant.parse("2025-12-03T04:00:00Z"), "Recolectora QA"));
    var request = new RecordSampleResult("Laboratorio QA", LocalDate.of(2025, 12, 4),
      Outcome.NOT_DETECTED, "Informe de la muestra", null, UUID.randomUUID());

    assertThatThrownBy(() -> laboratory.recordForSample(followUp, sample.id(), request))
      .isInstanceOfSatisfying(ResponseStatusException.class, error -> assertThat(error.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
    samples.recordEvent(original, sample.id(), new RecordCustodyEvent(UUID.randomUUID(), 0L, CustodyEventType.DISPATCHED,
      Instant.parse("2025-12-03T12:00:00Z"), "Transporte QA", null));
    samples.recordEvent(followUp, sample.id(), new RecordCustodyEvent(UUID.randomUUID(), 1L, CustodyEventType.RECEIVED,
      Instant.parse("2025-12-05T04:00:00Z"), "Laboratorio QA", null));

    // At 23:00 in Colombia the receipt and result share a business day across UTC midnight.
    var result = laboratory.recordForSample(followUp, sample.id(), request);
    assertThat(result.sampledOn()).isEqualTo(LocalDate.of(2025, 12, 2));
    assertThat(result.sampleReference()).isEqualTo("LAB-01");
    assertThat(result.sampleId()).isEqualTo(sample.id());
    assertThat(laboratory.recordForSample(followUp, sample.id(), request)).isEqualTo(result);
    assertThat(laboratory.listForSample(original, sample.id())).containsExactly(result);

    var legacyRequest = new RecordResult("LAB-01", "Laboratorio QA", result.sampledOn(), request.resultOn(),
      Outcome.CONFIRMED, null, "REF-01", UUID.randomUUID());
    var previous = laboratory.record(original, legacyRequest);
    var linked = laboratory.linkSample(original, previous.id(), sample.id());
    assertThat(linked.sampleLinkedByUserId()).isEqualTo(inspectorId);
    assertThat(linked.sampleLinkedAt()).isNotNull();
    assertThat(laboratory.linkSample(original, previous.id(), sample.id())).isEqualTo(linked);
    assertThat(laboratory.record(original, legacyRequest)).isEqualTo(linked);
    assertThat(laboratory.listForSample(followUp, sample.id())).containsExactly(linked, result);
    assertThatThrownBy(() -> laboratory.listForSample(unrelated, sample.id()))
      .isInstanceOfSatisfying(ResponseStatusException.class, error -> assertThat(error.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    var early = new RecordSampleResult("Laboratorio QA", LocalDate.of(2025, 12, 3),
      Outcome.INCONCLUSIVE, null, null, UUID.randomUUID());
    assertThatThrownBy(() -> laboratory.recordForSample(original, sample.id(), early))
      .isInstanceOfSatisfying(ResponseStatusException.class, error -> assertThat(error.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
    var incorrect = laboratory.record(original, new RecordResult("OTRA", "Laboratorio QA", result.sampledOn(),
      request.resultOn(), Outcome.CONFIRMED, null, null, UUID.randomUUID()));
    assertThatThrownBy(() -> laboratory.linkSample(original, incorrect.id(), sample.id()))
      .isInstanceOfSatisfying(ResponseStatusException.class, error -> assertThat(error.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
    assertThat(laboratory.get(original, incorrect.id()).sampleId()).isNull();
  }

  private long visit(Long parent) {
    return inspections.create(new InspectionDtos.CreateRequest(block, null, "SIGATOKA",
      Instant.parse("2025-12-01T12:00:00Z"), 20, 4, 1.0, "Observación QA", 10.0,
      "Evaluación visual", LocalDate.of(2025, 12, 10), parent)).id();
  }
}
