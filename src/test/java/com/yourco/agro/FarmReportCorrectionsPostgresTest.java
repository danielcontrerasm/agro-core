package com.yourco.agro;

import com.yourco.agro.analytics.InputReportDtos.InventoryReport;
import com.yourco.agro.analytics.InputReportDtos.NutritionReport;
import com.yourco.agro.analytics.InputReportDtos.ProductFlow;
import com.yourco.agro.analytics.InputReportDtos.Use;
import com.yourco.agro.analytics.InputReportService;
import com.yourco.agro.auth.AuthDtos;
import com.yourco.agro.auth.UserService;
import com.yourco.agro.farm.FarmBusinessDate;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

/** Commits its own farm, because a report read during a correction needs a transaction of its own. */
@SpringBootTest
class FarmReportCorrectionsPostgresTest {
  private static final LocalDate APPLIED_ON = LocalDate.of(2026, 3, 31);

  @Autowired FertilizationService fertilization;
  @Autowired InputReportService reports;
  @Autowired UserService users;
  @Autowired JpaSql queries;
  @Autowired PlatformTransactionManager transactions;

  private AuthDtos.User admin;
  private long farmId;
  private long blockId;
  private long lotId;

  @BeforeEach
  void createFarmWithTwentyKilogramsInStock() {
    admin = users.register(new AuthDtos.RegisterRequest("Correcciones QA", UUID.randomUUID() + "@test.local", "Password123!"));
    farmId = queries.insert("INSERT INTO farm(name) VALUES ('Correcciones QA')");
    queries.execute("INSERT INTO farm_membership VALUES (?,?,'ADMIN')", farmId, admin.id());
    long fieldId = queries.insert("""
      INSERT INTO field(farm_id,name,geom) VALUES (?,'Campo QA',ST_MakeEnvelope(-75,4,-74.99,4.01,4326))
      """, farmId);
    blockId = queries.insert("INSERT INTO block(field_id,code,geom,area_ha) SELECT id,'A',geom,10 FROM field WHERE id=?", fieldId);
    long productId = queries.insert("""
      INSERT INTO inventory_product(farm_id,code,name,category,unit,minimum) VALUES (?,'UREA','Urea QA','Fertilizantes','kg',0)
      """, farmId);
    lotId = queries.insert("""
      INSERT INTO inventory_lot(farm_id,product_id,code,balance,unit_cost_cop) VALUES (?,?,'LOTE-QA',20,250)
      """, farmId, productId);
  }

  @Test
  void correctionsChangeTheAppliedQuantityOnItsDayAndTheStockOnTheDayTheyAreRecorded() throws Exception {
    long applicationId = asAdmin(this::recordFourKilograms);

    new TransactionTemplate(transactions).executeWithoutResult(ignored -> {
      asAdmin(() -> correct(applicationId, 0, "6"));
      // Another user reads the reports before the correction is committed.
      var during = CompletableFuture.supplyAsync(() -> asAdmin(this::readReports)).orTimeout(20, TimeUnit.SECONDS).join();
      assertThat(during.appliedQuantity()).isEqualByComparingTo("4");
      assertMovements(during.recordedToday(), "0", "0", "16");
    });

    var increased = asAdmin(this::readReports);
    assertThat(increased.appliedQuantity()).isEqualByComparingTo("6");
    assertMovements(increased.onApplicationDay(), "0", "4", "14");
    assertMovements(increased.recordedToday(), "0", "2", "14");

    asAdmin(() -> correct(applicationId, 1, "5"));

    var reduced = asAdmin(this::readReports);
    assertThat(reduced.appliedQuantity()).isEqualByComparingTo("5");
    assertMovements(reduced.onApplicationDay(), "0", "4", "15");
    assertMovements(reduced.recordedToday(), "1", "2", "15");
  }

  private ReportsRead readReports() {
    NutritionReport nutrition = reports.nutrition(farmId, APPLIED_ON, APPLIED_ON, null, null);
    assertThat(nutrition.products()).singleElement().satisfies(row -> assertThat(row.current().applications()).isEqualTo(1));
    Use ofBlock = nutrition.blocks().get(0).use();
    assertThat(ofBlock).isEqualTo(nutrition.products().get(0).current());
    LocalDate today = FarmBusinessDate.today();
    assertThat(reports.nutrition(farmId, today.minusDays(1), today, null, null).products()).isEmpty();
    return new ReportsRead(ofBlock.quantity(), onlyProduct(reports.inventory(farmId, APPLIED_ON, APPLIED_ON)),
      onlyProduct(reports.inventory(farmId, today.minusDays(1), today)));
  }

  private static ProductFlow onlyProduct(InventoryReport report) {
    assertThat(report.products()).hasSize(1);
    return report.products().get(0);
  }

  private static void assertMovements(ProductFlow product, String entries, String exits, String available) {
    assertThat(product.entries()).isEqualByComparingTo(entries);
    assertThat(product.exits()).isEqualByComparingTo(exits);
    assertThat(product.available()).isEqualByComparingTo(available);
  }

  private long recordFourKilograms() {
    var sample = fertilization.createAnalysis(new Analysis(blockId, SampleType.SOIL, APPLIED_ON.minusDays(1), "Laboratorio QA",
      "QA-1", BigDecimal.valueOf(20), null, null, List.of(new Result(Nutrient.B, new BigDecimal("0.4"), Unit.MG_KG, "Agua caliente")), null));
    var plan = fertilization.createPlan(new Plan(blockId, ((Number) sample.get("id")).longValue(), null, "Vegetativo",
      "Diagnóstico QA", "Objetivo QA", "Urea QA", "Composición QA", BigDecimal.TEN, DoseUnit.KG_HA, BigDecimal.ONE,
      "Manual", APPLIED_ON, LocalTime.of(8, 0), admin.id(), APPLIED_ON.plusDays(10)));
    long planId = ((Number) plan.get("id")).longValue();
    fertilization.decision(planId, new Decision(0L, "Revisado"), true);
    fertilization.task(planId);
    // 23:59 on March 31 in Colombia, already April in UTC.
    var application = fertilization.apply(planId, new Application(Instant.parse("2026-04-01T04:59:00Z"), new BigDecimal("4"),
      BigDecimal.ONE, "Manual", lotId, "Aplicación QA", null, UUID.randomUUID()));
    return ((Number) application.get("id")).longValue();
  }

  private Object correct(long applicationId, long version, String quantity) {
    return fertilization.correctApplication(applicationId,
      new ApplicationCorrectionRequest(UUID.randomUUID(), version, new BigDecimal(quantity), "Bitácora revisada"));
  }

  private <T> T asAdmin(Supplier<T> operation) {
    SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(admin, null, List.of()));
    try {
      return operation.get();
    } finally {
      SecurityContextHolder.clearContext();
    }
  }

  private record ReportsRead(BigDecimal appliedQuantity, ProductFlow onApplicationDay, ProductFlow recordedToday) {}
}
