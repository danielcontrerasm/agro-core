package com.yourco.agro;

import com.yourco.agro.auth.AuthDtos;
import com.yourco.agro.auth.UserService;
import com.yourco.agro.fertilization.FertilizationDtos.Analysis;
import com.yourco.agro.fertilization.FertilizationDtos.Application;
import com.yourco.agro.fertilization.FertilizationDtos.ApplicationCorrectionRequest;
import com.yourco.agro.fertilization.FertilizationDtos.Decision;
import com.yourco.agro.fertilization.FertilizationDtos.DoseUnit;
import com.yourco.agro.fertilization.FertilizationDtos.Nutrient;
import com.yourco.agro.fertilization.FertilizationDtos.Plan;
import com.yourco.agro.fertilization.FertilizationDtos.Result;
import com.yourco.agro.fertilization.FertilizationDtos.SampleType;
import com.yourco.agro.fertilization.FertilizationDtos.Unit;
import com.yourco.agro.fertilization.FertilizationService;
import com.yourco.agro.persistence.JpaSql;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;

/** Commits its own farm, because each simultaneous request needs a transaction of its own. */
@SpringBootTest
class FertilizationConcurrencyPostgresTest {
  private static final LocalDate APPLIED_ON = LocalDate.of(2025, 10, 31);

  @Autowired FertilizationService service;
  @Autowired UserService users;
  @Autowired JpaSql queries;

  private AuthDtos.User admin;
  private long farmId;
  private long blockId;
  private long lotId;

  @BeforeEach
  void createFarmWithTenKilogramsInStock() {
    admin = users.register(new AuthDtos.RegisterRequest("Concurrency QA", UUID.randomUUID() + "@test.local", "Password123!"));
    farmId = queries.insert("INSERT INTO farm(name) VALUES ('Concurrency QA')");
    queries.execute("INSERT INTO farm_membership VALUES (?,?,'ADMIN')", farmId, admin.id());
    long fieldId = queries.insert("""
      INSERT INTO field(farm_id, name, geom) VALUES (?, 'Concurrency QA', ST_MakeEnvelope(-75, 4, -74.99, 4.01, 4326))
      """, farmId);
    blockId = queries.insert("""
      INSERT INTO block(field_id, code, geom, area_ha) SELECT id, 'CONCURRENCY', geom, 10 FROM field WHERE id = ?
      """, fieldId);
    long productId = queries.insert("""
      INSERT INTO inventory_product(farm_id, code, name, category, unit, minimum)
      VALUES (?, 'FERT', 'Producto QA', 'Fertilizante', 'kg', 0)
      """, farmId);
    lotId = queries.insert("""
      INSERT INTO inventory_lot(farm_id, product_id, code, balance, unit_cost_cop) VALUES (?, ?, 'LOTE-QA', 10, 250)
      """, farmId, productId);
  }

  @Test
  void simultaneousRetriesOfOneApplicationTakeStockOnce() throws Exception {
    long planId = approvedPlan();
    var request = application("6");

    var results = runTogether(() -> service.apply(planId, request), () -> service.apply(planId, request));

    assertThat(results).doesNotHaveAnyElementsOfTypes(ResponseStatusException.class).hasSize(2);
    assertRecordedOnce();
  }

  @Test
  void simultaneousApplicationsOfTwoPlansCannotTakeMoreThanTheLotBalance() throws Exception {
    long firstPlanId = approvedPlan();
    long secondPlanId = approvedPlan();

    var results = runTogether(() -> service.apply(firstPlanId, application("6")),
      () -> service.apply(secondPlanId, application("6")));

    assertThat(results).filteredOn(ResponseStatusException.class::isInstance).singleElement()
      .isInstanceOfSatisfying(ResponseStatusException.class, failure -> {
        assertThat(failure.getStatusCode().value()).isEqualTo(409);
        assertThat(failure.getReason()).isEqualTo("La cantidad supera las existencias del lote.");
      });
    assertRecordedOnce();
  }

  @Test
  void simultaneousCorrectionsOfOneApplicationAdjustStockOnce() throws Exception {
    long applicationId = recordedApplication(approvedPlan(), "6");

    var results = runTogether(() -> service.correctApplication(applicationId, correction("5")),
      () -> service.correctApplication(applicationId, correction("5")));

    assertThat(results).filteredOn(ResponseStatusException.class::isInstance).singleElement()
      .isInstanceOfSatisfying(ResponseStatusException.class, failure ->
        assertThat(failure.getStatusCode().value()).isEqualTo(409));
    assertStockAndExpense("5", "1250");
  }

  @Test
  void simultaneousCorrectionAndApplicationCannotExceedThePlan() throws Exception {
    long planId = approvedPlan();
    long applicationId = recordedApplication(planId, "4");
    queries.execute("UPDATE inventory_lot SET balance = 100 WHERE id = ?", lotId);

    var results = runTogether(() -> service.correctApplication(applicationId, correction("8")),
      () -> service.apply(planId, application("4")));

    assertThat(results).filteredOn(ResponseStatusException.class::isInstance).singleElement()
      .isInstanceOfSatisfying(ResponseStatusException.class, failure ->
        assertThat(failure.getStatusCode().value()).isEqualTo(400));
    assertStockAndExpense("96", "2000");
  }

  private long recordedApplication(long planId, String quantity) throws Exception {
    return asAdmin(() -> ((Number) service.apply(planId, application(quantity)).get("id")).longValue()).call();
  }

  private static ApplicationCorrectionRequest correction(String quantity) {
    return new ApplicationCorrectionRequest(UUID.randomUUID(), 0L, new BigDecimal(quantity), "Bitácora revisada");
  }

  private void assertStockAndExpense(String balance, String expense) {
    assertThat(queries.value("SELECT balance FROM inventory_lot WHERE id = ?", BigDecimal.class, lotId))
      .isEqualByComparingTo(balance);
    assertThat(queries.value("SELECT SUM(amount) FROM farm_financial_entry WHERE farm_id = ?", BigDecimal.class, farmId))
      .isEqualByComparingTo(expense);
  }

  private void assertRecordedOnce() {
    assertThat(queries.value("SELECT balance FROM inventory_lot WHERE id = ?", BigDecimal.class, lotId))
      .isEqualByComparingTo("4");
    assertThat(queries.value("SELECT COUNT(*) FROM inventory_movement WHERE lot_id = ?", Long.class, lotId)).isEqualTo(1L);
    assertThat(queries.value("SELECT COUNT(*) FROM farm_financial_entry WHERE farm_id = ?", Long.class, farmId)).isEqualTo(1L);
    assertThat(queries.value("SELECT COUNT(*) FROM field_event WHERE block_id = ?", Long.class, blockId)).isEqualTo(1L);
  }

  private Application application(String quantity) {
    return new Application(Instant.parse("2025-10-31T14:00:00Z"), new BigDecimal(quantity), BigDecimal.ONE, "Manual",
      lotId, "Aplicación QA", null, UUID.randomUUID());
  }

  private long approvedPlan() throws Exception {
    return asAdmin(() -> {
      var sample = service.createAnalysis(new Analysis(blockId, SampleType.SOIL, APPLIED_ON.minusDays(1), "Laboratorio QA",
        "QA-1", BigDecimal.valueOf(20), null, null,
        List.of(new Result(Nutrient.B, new BigDecimal("0.4"), Unit.MG_KG, "Agua caliente")), null));
      var plan = service.createPlan(new Plan(blockId, ((Number) sample.get("id")).longValue(), null, "Vegetativo",
        "Diagnóstico QA", "Objetivo QA", "Producto QA", "Composición QA", BigDecimal.TEN, DoseUnit.KG_HA, BigDecimal.ONE,
        "Manual", APPLIED_ON, LocalTime.of(8, 0), admin.id(), APPLIED_ON.plusDays(10)));
      long planId = ((Number) plan.get("id")).longValue();
      service.decision(planId, new Decision(0L, "Revisado"), true);
      service.task(planId);
      return planId;
    }).call();
  }

  private List<Object> runTogether(Supplier<Object> first, Supplier<Object> second) throws Exception {
    var barrier = new CyclicBarrier(2);
    var executor = Executors.newFixedThreadPool(2);
    try {
      var pending = List.of(first, second).stream().map(operation -> executor.submit(asAdmin(() -> {
        barrier.await();
        try {
          return operation.get();
        } catch (ResponseStatusException failure) {
          return failure;
        }
      }))).toList();
      return List.of(pending.get(0).get(), pending.get(1).get());
    } finally {
      executor.shutdownNow();
    }
  }

  private <T> Callable<T> asAdmin(Callable<T> operation) {
    return () -> {
      SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(admin, null, List.of()));
      try {
        return operation.call();
      } finally {
        SecurityContextHolder.clearContext();
      }
    };
  }
}
