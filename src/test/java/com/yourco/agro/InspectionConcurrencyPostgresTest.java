package com.yourco.agro;

import com.yourco.agro.auth.AuthDtos;
import com.yourco.agro.auth.UserService;
import com.yourco.agro.inspections.InspectionDtos;
import com.yourco.agro.inspections.InspectionLaboratoryDtos;
import com.yourco.agro.inspections.InspectionLaboratoryService;
import com.yourco.agro.inspections.InspectionMeasurementDtos;
import com.yourco.agro.inspections.InspectionMeasurementService;
import com.yourco.agro.inspections.InspectionService;
import com.yourco.agro.media.PhotoService;
import com.yourco.agro.persistence.JpaSql;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Two people act on the same inspection at once. The transactions commit, so the data is removed after each test. */
@SpringBootTest
class InspectionConcurrencyPostgresTest {
  private static final Instant INSPECTED_AT = Instant.parse("2025-12-01T12:00:00Z");

  @Autowired UserService users;
  @Autowired JpaSql queries;
  @Autowired InspectionService inspections;
  @Autowired InspectionLaboratoryService laboratory;
  @Autowired InspectionMeasurementService measurements;
  @Autowired PhotoService photos;
  @Autowired PlatformTransactionManager transactions;

  private AuthDtos.User user;
  private long farmId;
  private long blockId;
  private long inspectionId;

  @BeforeEach
  void createInspection() {
    user = users.register(new AuthDtos.RegisterRequest("Agrónoma QA",
      "simultaneo-" + UUID.randomUUID() + "@example.com", "test-password-123"));
    signIn();
    farmId = queries.insert("INSERT INTO farm(name) VALUES ('Finca QA simultánea')");
    queries.execute("INSERT INTO farm_membership(farm_id, user_id, role) VALUES (?, ?, 'AGRONOMIST')", farmId, user.id());
    long fieldId = queries.insert("""
      INSERT INTO field(farm_id, name, geom)
      VALUES (?, 'Campo QA', ST_MakeEnvelope(-75, 4, -74.99, 4.01, 4326))
      """, farmId);
    blockId = queries.insert("""
      INSERT INTO block(field_id, code, geom, area_ha) SELECT id, 'B-SIM', geom, 10 FROM field WHERE id = ?
      """, fieldId);
    inspectionId = inspections.create(visit(null)).id();
  }

  @AfterEach
  void removeCommittedData() {
    SecurityContextHolder.clearContext();
    queries.execute("DELETE FROM phytosanitary_inspection WHERE parent_inspection_id = ?", inspectionId);
    queries.execute("DELETE FROM phytosanitary_inspection WHERE block_id = ?", blockId);
    queries.execute("DELETE FROM farm WHERE id = ?", farmId);
    queries.execute("DELETE FROM app_user WHERE id = ?", user.id());
  }

  @Test
  void annulmentWinsOverASimultaneousReview() throws Exception {
    rejectsWhile(this::cancel, this::resolve);
    var saved = inspections.get(inspectionId);
    assertThat(saved.canceledAt()).isNotNull();
    assertThat(saved.resolved()).isFalse();
    assertThat(saved.version()).isEqualTo(1);
    assertThat(inspections.findReviewHistory(inspectionId)).isEmpty();
  }

  @Test
  void reviewWinsOverASimultaneousAnnulment() throws Exception {
    rejectsWhile(this::resolve, this::cancel);
    var saved = inspections.get(inspectionId);
    assertThat(saved.canceledAt()).isNull();
    assertThat(saved.resolved()).isTrue();
    assertThat(inspections.findReviewHistory(inspectionId)).hasSize(1);
  }

  @Test
  void onlyOneOfTwoSimultaneousClosuresIsRecorded() throws Exception {
    rejectsWhile(this::resolve, this::resolve);
    assertThat(inspections.findReviewHistory(inspectionId)).hasSize(1);
  }

  @Test
  void onlyOneOfTwoSimultaneousAnnulmentsIsRecorded() throws Exception {
    rejectsWhile(this::cancel, this::cancel);
    assertThat(inspections.get(inspectionId).version()).isEqualTo(1);
  }

  @Test
  void annulmentBlocksRecordsThatWereBeingAdded() throws Exception {
    var photo = photo();
    rejectsWhile(this::cancel,
      () -> inspections.create(visit(inspectionId)),
      () -> inspections.addTreatment(inspectionId, new InspectionDtos.TreatmentRequest(INSPECTED_AT.plusSeconds(60),
        "Deshoje", null, null, null, null, UUID.randomUUID())),
      () -> laboratory.record(inspectionId, new InspectionLaboratoryDtos.RecordResult("M-1", "Laboratorio QA",
        LocalDate.of(2025, 12, 1), LocalDate.of(2025, 12, 2), InspectionLaboratoryDtos.Outcome.INCONCLUSIVE,
        null, null, UUID.randomUUID())),
      () -> photos.upload(new PhotoService.Target(null, inspectionId, null, null), photo));
    assertThat(queries.value("SELECT count(*) FROM phytosanitary_inspection WHERE block_id = ?", Long.class, blockId)).isEqualTo(1);
    assertThat(inspections.treatments(inspectionId)).isEmpty();
    assertThat(laboratory.list(inspectionId)).isEmpty();
    assertThat(photos.list(new PhotoService.Target(null, inspectionId, null, null))).isEmpty();
  }

  @Test
  void annulmentBlocksAMeasurementThatWasBeingAdded() throws Exception {
    rejectsWhile(this::cancel, () -> measure("3"));
    assertThat(measurements.list(inspectionId)).isEmpty();
  }

  @Test
  void onlyOneOfTwoSimultaneousMeasurementsIsRecorded() throws Exception {
    rejectsWhile(() -> measure("3"), () -> measure("4"));
    assertThat(measurements.list(inspectionId)).singleElement()
      .satisfies(saved -> assertThat(saved.observedAmount()).isEqualByComparingTo("3"));
  }

  /** Starts the late actions while the first one is uncommitted, and expects each to wait and then get a conflict. */
  private void rejectsWhile(Runnable first, Runnable... late) throws Exception {
    var pending = new java.util.ArrayList<CompletableFuture<Void>>();
    new TransactionTemplate(transactions).executeWithoutResult(status -> {
      first.run();
      for (var action : late) {
        var result = CompletableFuture.runAsync(() -> {
          signIn();
          try {
            action.run();
          } finally {
            SecurityContextHolder.clearContext();
          }
        }, task -> new Thread(task).start());
        pending.add(result);
        // The pool has four connections, so only the actions that hold one can be seen waiting.
        if (pending.size() == 1) {
          assertThatThrownBy(() -> result.get(700, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
        }
      }
    });
    for (var result : pending) {
      assertThatThrownBy(() -> result.get(20, TimeUnit.SECONDS)).cause()
        .isInstanceOfSatisfying(ResponseStatusException.class,
          error -> assertThat(error.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
    }
  }

  private void cancel() {
    inspections.cancel(inspectionId, new InspectionDtos.CancelRequest("Registro duplicado", 0L));
  }

  private void measure(String observedLeaves) {
    measurements.record(inspectionId, new InspectionMeasurementDtos.RecordMeasurement(
      InspectionMeasurementDtos.ObservationUnit.LEAVES, new BigDecimal(observedLeaves), BigDecimal.TEN, null, "Hoja 3"));
  }

  private void resolve() {
    inspections.review(inspectionId, new InspectionDtos.ReviewRequest(InspectionDtos.AssessmentStatus.CONFIRMED, true,
      "Hallazgo atendido", 0L));
  }

  private void signIn() {
    SecurityContextHolder.getContext().setAuthentication(
      UsernamePasswordAuthenticationToken.authenticated(user, null, List.of()));
  }

  private InspectionDtos.CreateRequest visit(Long parentId) {
    return new InspectionDtos.CreateRequest(blockId, null, "SIGATOKA", INSPECTED_AT, 20, 4, 1.0, "Observación QA", 10.0,
      "Evaluación visual", LocalDate.of(2025, 12, 10), parentId);
  }

  private static MockMultipartFile photo() throws Exception {
    var output = new ByteArrayOutputStream();
    ImageIO.write(new BufferedImage(12, 8, BufferedImage.TYPE_INT_RGB), "png", output);
    return new MockMultipartFile("file", "campo.png", "image/png", output.toByteArray());
  }
}
