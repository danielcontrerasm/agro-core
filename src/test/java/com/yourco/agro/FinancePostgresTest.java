package com.yourco.agro;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yourco.agro.auth.AuthDtos;
import com.yourco.agro.auth.UserService;
import com.yourco.agro.fertilization.FertilizationDtos.Analysis;
import com.yourco.agro.fertilization.FertilizationDtos.Application;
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
  void everyFinanceRequestRequiresAnAdministratorOfTheFarm() throws Exception {
    var created = send(post(ENTRIES), Map.of("farmId", farmId, "operationId", UUID.randomUUID(), "entry", expense("100", "Jornal")));
    long entryId = created.body().get("id").asLong();
    var outsider = users.register(new AuthDtos.RegisterRequest("Otra persona", UUID.randomUUID() + "@example.com", "test-password-123"));

    for (var user : List.of(member("SUPERVISOR"), member("AGRONOMIST"), member("WORKER"), outsider)) {
      for (var request : List.of(
        get("/api/v1/finances").param("month", "2025-10"),
        get("/api/v1/finances/report"),
        post(ENTRIES).content(json.writeValueAsString(Map.of("farmId", farmId, "operationId", UUID.randomUUID(), "entry", expense("90", "Jornal")))),
        patch(ENTRIES + "/" + entryId).content(json.writeValueAsString(Map.of("farmId", farmId, "version", 0, "entry", expense("90", "Jornal")))),
        put("/api/v1/finances/budget").content(json.writeValueAsString(Map.of("farmId", farmId, "month", "2025-10", "amount", 10))))) {
        request.param("farmId", String.valueOf(farmId)).contentType("application/json");
        assertThat(send(request, user).status()).isEqualTo(403);
      }
    }
    assertThat(monthExpenses()).isEqualByComparingTo("100");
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
