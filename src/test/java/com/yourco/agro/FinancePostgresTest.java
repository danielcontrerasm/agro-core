package com.yourco.agro;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/** Farm finances on PostgreSQL, with requests committed by independent transactions. */
@SpringBootTest
@AutoConfigureMockMvc
class FinancePostgresTest {
  private static final LocalDate APPLIED_ON = LocalDate.of(2025, 10, 31);
  private static final String ENTRIES = "/api/v1/finances/entries";

  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;
  @Autowired JpaSql queries;
  @Autowired UserService users;
  @Autowired FertilizationService fertilization;

  private AuthDtos.User admin;
  private long farmId;
  private long blockId;

  @BeforeEach
  void createFarm() {
    admin = users.register(new AuthDtos.RegisterRequest("Administradora", UUID.randomUUID() + "@example.com", "test-password-123"));
    farmId = queries.insert("INSERT INTO farm(name) VALUES ('Finances QA')");
    queries.execute("INSERT INTO farm_membership(farm_id,user_id,role) VALUES (?,?,'ADMIN')", farmId, admin.id());
    long fieldId = queries.insert("""
      INSERT INTO field(farm_id,name,geom) VALUES (?,'División',ST_MakeEnvelope(-75,4,-74.99,4.01,4326))
      """, farmId);
    blockId = queries.insert("INSERT INTO block(field_id,code,geom,area_ha) SELECT id,'A',geom,10 FROM field WHERE id=?", fieldId);
    SecurityContextHolder.getContext().setAuthentication(login(admin));
  }

  @AfterEach
  void signOut() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void simultaneousRetriesOfOneExpenseAreCountedOnce() throws Exception {
    var body = Map.of("farmId", farmId, "operationId", UUID.randomUUID(), "entry", expense("125000", "Jornal"));

    var responses = together(() -> send(post(ENTRIES), body), () -> send(post(ENTRIES), body));

    assertThat(responses).extracting(Response::status).containsOnly(201);
    assertThat(responses.get(0).body().get("id")).isEqualTo(responses.get(1).body().get("id"));
    assertThat(monthExpenses()).isEqualByComparingTo("125000");
  }

  @Test
  void applicationRetriesAndManualEntriesWithItsIdentifierCountTheExpenseOnce() throws Exception {
    long planId = approvedPlan();
    var application = application(stockedLot());

    fertilization.apply(planId, application);
    fertilization.apply(planId, application);
    var manual = send(post(ENTRIES), Map.of("farmId", farmId, "operationId", application.operationId(),
      "entry", expense("1000", "Fertilizante")));

    assertThat(manual.status()).isEqualTo(409);
    assertThat(monthExpenses()).isEqualByComparingTo("1000");
  }

  @Test
  void simultaneousRetriesOfOneTreatmentChargeTheProductOnce() throws Exception {
    var visit = send(post("/api/v1/inspections"), Map.of("blockId", blockId, "problemCode", "SIGATOKA",
      "inspectedAt", "2025-10-31T13:00:00Z", "inspectedPlants", 20, "affectedPlants", 4, "affectedAreaHa", 1,
      "symptoms", "Observación QA", "severityPercent", 10, "severityMethod", "Evaluación visual", "nextVisit", "2025-11-10"));
    assertThat(visit.status()).isBetween(200, 201);
    long lotId = stockedLot();
    var treatment = Map.<String, Object>of("occurredAt", "2025-10-31T14:00:00Z", "description", "Tratamiento QA",
      "inventoryLotId", lotId, "quantity", 4, "operationId", UUID.randomUUID());
    String path = "/api/v1/inspections/" + visit.body().get("id").asLong() + "/treatments";

    var responses = together(() -> send(post(path), treatment), () -> send(post(path), treatment));

    assertThat(responses).extracting(Response::status).containsOnly(200);
    assertThat(responses.get(0).body().get("id")).isEqualTo(responses.get(1).body().get("id"));
    assertThat(monthExpenses()).isEqualByComparingTo("1000");
    assertThat(queries.value("SELECT balance FROM inventory_lot WHERE id=?", BigDecimal.class, lotId)).isEqualByComparingTo("6");
  }

  @Test
  void everyFinanceRequestRequiresAnAdministratorOfTheFarm() throws Exception {
    var created = send(post(ENTRIES), Map.of("farmId", farmId, "operationId", UUID.randomUUID(), "entry", expense("100", "Jornal")));
    long entryId = created.body().get("id").asLong();
    var outsider = users.register(new AuthDtos.RegisterRequest("Otra persona", UUID.randomUUID() + "@example.com", "test-password-123"));

    for (var user : List.of(member("SUPERVISOR"), member("AGRONOMIST"), member("WORKER"), outsider)) {
      for (var request : List.of(
        get("/api/v1/finances").param("month", "2025-10"),
        get("/api/v1/finances/report"),
        get(ENTRIES + "/" + entryId + "/corrections"),
        post(ENTRIES).content(json.writeValueAsString(Map.of("farmId", farmId, "operationId", UUID.randomUUID(), "entry", expense("90", "Jornal")))),
        patch(ENTRIES + "/" + entryId).content(json.writeValueAsString(Map.of("farmId", farmId, "version", 0, "entry", expense("90", "Jornal")))),
        put("/api/v1/finances/budget").content(json.writeValueAsString(Map.of("farmId", farmId, "month", "2025-10", "amount", 10))))) {
        request.param("farmId", String.valueOf(farmId)).contentType("application/json");
        assertThat(send(request, user).status()).isEqualTo(403);
      }
    }
    assertThat(monthExpenses()).isEqualByComparingTo("100");
  }

  @Test
  void correctionKeepsAuthorDateReasonAndPreviousValuesAcrossMonths() throws Exception {
    long entryId = createdExpense();
    var startedAt = Instant.now().minusSeconds(1);
    var changed = Map.of("entryDate", "2025-11-02", "type", "EXPENSE", "category", "LABOR", "amount", "110000.50", "description", "Jornal de poda");

    var response = send(patch(ENTRIES + "/" + entryId), Map.of("farmId", farmId, "version", 0, "entry", changed, "reason", "  Factura revisada  "));

    assertThat(response.status()).isEqualTo(200);
    assertThat(response.body().get("version").asLong()).isEqualTo(1);
    var corrections = corrections(entryId, admin).body();
    assertThat(corrections).hasSize(1);
    var correction = corrections.get(0);
    assertThat(correction.get("correctedByName").asText()).isEqualTo("Administradora");
    assertThat(Instant.parse(correction.get("correctedAt").asText())).isBetween(startedAt, Instant.now());
    assertThat(correction.get("reason").asText()).isEqualTo("Factura revisada");
    var before = correction.get("before");
    assertThat(before.get("entryDate").asText()).isEqualTo("2025-10-31");
    assertThat(before.get("category").asText()).isEqualTo("FERTILIZERS");
    assertThat(before.get("amount").decimalValue()).isEqualByComparingTo("125000");
    assertThat(before.get("description").asText()).isEqualTo("Jornal");
    assertThat(before.get("blockCode").asText()).isEqualTo("A");
    var after = correction.get("after");
    assertThat(after.get("entryDate").asText()).isEqualTo("2025-11-02");
    assertThat(after.get("amount").decimalValue()).isEqualByComparingTo("110000.50");
    assertThat(after.get("blockId").isNull()).isTrue();
  }

  @Test
  void clientsWithoutAReasonStillCorrectAndUnchangedValuesLeaveNoCorrection() throws Exception {
    long entryId = createdExpense();

    assertThat(send(patch(ENTRIES + "/" + entryId), correction(0, "125000.00", null)).status()).isEqualTo(200);
    assertThat(corrections(entryId, admin).body()).isEmpty();
    assertThat(send(patch(ENTRIES + "/" + entryId), correction(1, "90000", "  ")).status()).isEqualTo(400);
    assertThat(send(patch(ENTRIES + "/" + entryId), correction(1, "90000", "x".repeat(1001))).status()).isEqualTo(400);
    assertThat(send(patch(ENTRIES + "/" + entryId), correction(1, "90000", null)).status()).isEqualTo(200);
    assertThat(send(patch(ENTRIES + "/" + entryId), correction(2, "80000", "Descuento")).status()).isEqualTo(200);

    var corrections = corrections(entryId, admin).body();
    assertThat(corrections).hasSize(2);
    assertThat(corrections.get(0).get("before").get("amount").decimalValue()).isEqualByComparingTo("90000");
    assertThat(corrections.get(1).get("reason").isNull()).isTrue();
  }

  @Test
  void onlyOneOfTwoSimultaneousCorrectionsIsSavedWithItsHistory() throws Exception {
    long entryId = createdExpense();

    var responses = together(() -> send(patch(ENTRIES + "/" + entryId), correction(0, "90000", "Primera")),
      () -> send(patch(ENTRIES + "/" + entryId), correction(0, "80000", "Segunda")));

    assertThat(responses).extracting(Response::status).containsExactlyInAnyOrder(200, 409);
    boolean isFirstSaved = responses.get(0).status() == 200;
    assertThat(monthExpenses()).isEqualByComparingTo(isFirstSaved ? "90000" : "80000");
    var corrections = corrections(entryId, admin).body();
    assertThat(corrections).hasSize(1);
    assertThat(corrections.get(0).get("reason").asText()).isEqualTo(isFirstSaved ? "Primera" : "Segunda");
    assertThat(corrections.get(0).get("before").get("amount").decimalValue()).isEqualByComparingTo("125000");
  }

  @Test
  void correctionHistoryOfAnotherFarmIsNotFound() throws Exception {
    long entryId = createdExpense();
    var outsider = users.register(new AuthDtos.RegisterRequest("Otra persona", UUID.randomUUID() + "@example.com", "test-password-123"));
    long otherFarmId = queries.insert("INSERT INTO farm(name) VALUES ('Other finances QA')");
    queries.execute("INSERT INTO farm_membership(farm_id,user_id,role) VALUES (?,?,'ADMIN')", otherFarmId, outsider.id());
    var foreign = send(get(ENTRIES + "/" + entryId + "/corrections").param("farmId", String.valueOf(otherFarmId)), outsider);
    assertThat(foreign.status()).isEqualTo(404);
    var body = new HashMap<>(correction(0, "1", "Otra finca"));
    body.put("farmId", otherFarmId);
    body.put("entry", Map.of("entryDate", APPLIED_ON, "type", "EXPENSE", "category", "LABOR", "amount", 1, "description", "Ajeno"));
    var rewritten = send(patch(ENTRIES + "/" + entryId).contentType("application/json").content(json.writeValueAsString(body)), outsider);
    assertThat(rewritten.status()).isEqualTo(404);
    assertThat(monthExpenses()).isEqualByComparingTo("125000");
  }

  @Test
  void expenseOfACorrectedApplicationShowsThatCorrection() throws Exception {
    long planId = approvedPlan();
    var applied = fertilization.apply(planId, application(stockedLot()));
    long applicationId = ((Number) applied.get("id")).longValue();
    long entryId = ((Number) applied.get("financialEntryId")).longValue();
    fertilization.correctApplication(applicationId, new ApplicationCorrectionRequest(UUID.randomUUID(), 0L, new BigDecimal("3"), "Bitácora revisada"));

    var corrections = corrections(entryId, admin).body();

    assertThat(corrections).hasSize(1);
    assertThat(corrections.get(0).get("correctedByName").asText()).isEqualTo("Administradora");
    assertThat(corrections.get(0).get("reason").asText()).isEqualTo("Bitácora revisada");
    assertThat(corrections.get(0).get("before").get("amount").decimalValue()).isEqualByComparingTo("1000");
    assertThat(corrections.get(0).get("after").get("amount").decimalValue()).isEqualByComparingTo("750");
    assertThat(send(patch(ENTRIES + "/" + entryId), correction(1, "1", "No permitido")).status()).isEqualTo(409);
  }

  private long createdExpense() throws Exception {
    return send(post(ENTRIES), Map.of("farmId", farmId, "operationId", UUID.randomUUID(), "entry", expense("125000", "Jornal")))
      .body().get("id").asLong();
  }

  private Map<String, Object> correction(long version, String amount, String reason) {
    var body = new HashMap<String, Object>(Map.of("farmId", farmId, "version", version, "entry", expense(amount, "Jornal")));
    if (reason != null) body.put("reason", reason);
    return body;
  }

  private Response corrections(long entryId, AuthDtos.User user) throws Exception {
    return send(get(ENTRIES + "/" + entryId + "/corrections").param("farmId", String.valueOf(farmId)), user);
  }

  private AuthDtos.User member(String role) {
    var user = users.register(new AuthDtos.RegisterRequest("Integrante", UUID.randomUUID() + "@example.com", "test-password-123"));
    queries.execute("INSERT INTO farm_membership(farm_id,user_id,role) VALUES (?,?,?)", farmId, user.id(), role);
    return user;
  }

  private BigDecimal monthExpenses() throws Exception {
    var response = send(get("/api/v1/finances").param("farmId", String.valueOf(farmId)).param("month", "2025-10"), admin);
    assertThat(response.status()).isEqualTo(200);
    return response.body().get("totals").get("expenses").decimalValue();
  }

  private Map<String, Object> expense(String amount, String description) {
    return Map.of("entryDate", APPLIED_ON, "type", "EXPENSE", "category", "FERTILIZERS", "amount", amount,
      "description", description, "blockId", blockId);
  }

  private long stockedLot() {
    long productId = queries.insert("""
      INSERT INTO inventory_product(farm_id,code,name,category,unit,minimum) VALUES (?,'FERT','Producto QA','Fertilizante','kg',0)
      """, farmId);
    return queries.insert("INSERT INTO inventory_lot(farm_id,product_id,code,balance,unit_cost_cop) VALUES (?,?,'LOTE-QA',10,250)",
      farmId, productId);
  }

  private Application application(long lotId) {
    return new Application(Instant.parse("2025-10-31T14:00:00Z"), new BigDecimal("4"), BigDecimal.ONE, "Manual", lotId,
      "Aplicación QA", null, UUID.randomUUID());
  }

  private long approvedPlan() {
    var sample = fertilization.createAnalysis(new Analysis(blockId, SampleType.SOIL, APPLIED_ON.minusDays(1), "Laboratorio QA",
      "QA-1", BigDecimal.valueOf(20), null, null,
      List.of(new Result(Nutrient.B, new BigDecimal("0.4"), Unit.MG_KG, "Agua caliente")), null));
    var plan = fertilization.createPlan(new Plan(blockId, ((Number) sample.get("id")).longValue(), null, "Vegetativo",
      "Diagnóstico QA", "Objetivo QA", "Producto QA", "Composición QA", BigDecimal.TEN, DoseUnit.KG_HA, BigDecimal.ONE,
      "Manual", APPLIED_ON, LocalTime.of(8, 0), admin.id(), APPLIED_ON.plusDays(10)));
    long planId = ((Number) plan.get("id")).longValue();
    fertilization.decision(planId, new Decision(0L, "Revisado"), true);
    fertilization.task(planId);
    return planId;
  }

  private List<Response> together(Callable<Response> first, Callable<Response> second) throws Exception {
    var start = new CyclicBarrier(2);
    var workers = Executors.newFixedThreadPool(2);
    try {
      var pending = List.of(first, second).stream().map(request -> workers.submit(() -> {
        start.await(10, TimeUnit.SECONDS);
        return request.call();
      })).toList();
      return List.of(pending.get(0).get(15, TimeUnit.SECONDS), pending.get(1).get(15, TimeUnit.SECONDS));
    } finally {
      workers.shutdownNow();
    }
  }

  private Response send(MockHttpServletRequestBuilder request, Map<String, Object> body) throws Exception {
    return send(request.contentType("application/json").content(json.writeValueAsString(body)), admin);
  }

  private Response send(MockHttpServletRequestBuilder request, AuthDtos.User user) throws Exception {
    var response = mvc.perform(request.with(authentication(login(user))).with(csrf())).andReturn().getResponse();
    return new Response(response.getStatus(), json.readTree(response.getContentAsByteArray()));
  }

  private static UsernamePasswordAuthenticationToken login(AuthDtos.User user) {
    return UsernamePasswordAuthenticationToken.authenticated(user, null, List.of());
  }

  private record Response(int status, JsonNode body) {}
}
