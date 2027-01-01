package com.yourco.agro;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yourco.agro.auth.AuthDtos;
import com.yourco.agro.auth.UserService;
import com.yourco.agro.persistence.JpaSql;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Simultaneous stock movements on PostgreSQL, committed by independent transactions. */
@SpringBootTest
@AutoConfigureMockMvc
class InventoryPostgresTest {
  private static final int SIMULTANEOUS_REQUESTS = 4;

  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;
  @Autowired JpaSql queries;
  @Autowired UserService users;

  private AuthDtos.User supervisor;
  private long farmId;
  private long lotId;

  @BeforeEach
  void createLotWithTenKilograms() throws Exception {
    supervisor = users.register(new AuthDtos.RegisterRequest("Supervisor", UUID.randomUUID() + "@example.com", "test-password-123"));
    farmId = queries.insert("INSERT INTO farm(name) VALUES ('Simultaneous stock QA')");
    queries.execute("INSERT INTO farm_membership(farm_id,user_id,role) VALUES (?,?,'SUPERVISOR')", farmId, supervisor.id());
    long productId = queries.insert("""
      INSERT INTO inventory_product(farm_id,code,name,category,unit,minimum) VALUES (?,'NPK','NPK','Fertilizantes','kg',0)
      """, farmId);
    lotId = queries.insert("INSERT INTO inventory_lot(farm_id,product_id,code) VALUES (?,?,'LOTE-1')", farmId, productId);
    assertThat(send("/movements", movement(UUID.randomUUID(), "IN", "10")).status()).isEqualTo(201);
  }

  @AfterEach
  void deleteFarm() {
    queries.execute("DELETE FROM farm WHERE id=?", farmId);
  }

  @Test
  void simultaneousRetriesOfOneWithdrawalAreRecordedOnce() throws Exception {
    var request = movement(UUID.randomUUID(), "OUT", "4");

    var responses = together(() -> send("/movements", request));

    assertThat(responses).extracting(Response::status).containsOnly(201);
    assertThat(responses).extracting(response -> response.body().get("id").asLong()).containsOnly(responses.get(0).body().get("id").asLong());
    assertLedger(2, "6");
  }

  @Test
  void simultaneousWithdrawalsStopAtTheLotBalance() throws Exception {
    var responses = together(() -> send("/movements", movement(UUID.randomUUID(), "OUT", "4")));

    assertThat(responses).extracting(Response::status).containsExactlyInAnyOrder(201, 201, 409, 409);
    assertLedger(3, "2");
  }

  @Test
  void applicationCostsInTheHistoryAreOnlyForManagers() throws Exception {
    queries.execute("UPDATE inventory_lot SET unit_cost_cop=250 WHERE id=?", lotId);
    queries.execute("""
      INSERT INTO inventory_movement(farm_id,lot_id,request_id,direction,quantity,balance_after,created_by_user_id,applied_on,unit_cost_cop,cost_cop)
      VALUES (?,?,?,'OUT',2,8,?,'2026-11-20',250,500)
      """, farmId, lotId, UUID.randomUUID(), supervisor.id());

    for (String path : List.of("", "/movements")) {
      assertThat(send(get("/api/v1/inventory" + path).param("farmId", String.valueOf(farmId)), supervisor).body().toString()).contains("\"costCop\":500");
      for (String role : List.of("AGRONOMIST", "WORKER")) {
        var response = send(get("/api/v1/inventory" + path).param("farmId", String.valueOf(farmId)), member(role));
        assertThat(response.status()).isEqualTo(200);
        assertThat(response.body().toString()).contains("\"appliedOn\":\"2026-11-20\"")
          .doesNotContain("costCop", "unitCostCop", "stockValueCop");
      }
    }
  }

  @Test
  void adjustmentChangesTheBalanceAndKeepsItsReasonAndAuthor() throws Exception {
    var saved = send("/adjustments", adjustment(UUID.randomUUID(), "OUT", "2.5", "  Conteo físico  "));

    assertThat(saved.status()).isEqualTo(201);
    assertThat(saved.body().get("balanceAfter").decimalValue()).isEqualByComparingTo("7.5");
    assertLedger(2, "7.5");
    for (var user : List.of(supervisor, member("WORKER"))) {
      var history = send(get("/api/v1/inventory/movements").param("farmId", String.valueOf(farmId)), user).body().get("entries");
      assertThat(history.get(0).get("adjustmentReason").asText()).isEqualTo("Conteo físico");
      assertThat(history.get(0).get("createdBy").asText()).isEqualTo("Supervisor");
      assertThat(history.get(1).get("adjustmentReason").isNull()).isTrue();
    }
  }

  @Test
  void simultaneousRetriesOfOneAdjustmentAreRecordedOnce() throws Exception {
    var request = adjustment(UUID.randomUUID(), "IN", "3", "Saco sin registrar");

    var responses = together(() -> send("/adjustments", request));

    assertThat(responses).extracting(Response::status).containsOnly(201);
    assertLedger(2, "13");
  }

  @Test
  void adjustmentRequiresAReasonAManagerAndEnoughStock() throws Exception {
    for (String reason : List.of("", "   ", "\u2003", "\u3000\t", "x".repeat(1001))) {
      assertThat(send("/adjustments", adjustment(UUID.randomUUID(), "OUT", "1", reason)).status()).isEqualTo(400);
    }
    assertThat(send("/adjustments", movement(UUID.randomUUID(), "OUT", "1")).status()).isEqualTo(400);
    assertThat(send("/adjustments", adjustment(UUID.randomUUID(), "OUT", "0", "Conteo")).status()).isEqualTo(400);
    assertThat(send("/adjustments", adjustment(UUID.randomUUID(), "OUT", "10.000001", "Conteo")).status()).isEqualTo(409);
    for (String role : List.of("AGRONOMIST", "WORKER")) {
      var request = post("/api/v1/inventory/adjustments").contentType("application/json")
        .content(json.writeValueAsString(adjustment(UUID.randomUUID(), "OUT", "1", "Conteo")));
      assertThat(send(request, member(role)).status()).isEqualTo(403);
    }
    assertLedger(1, "10");
  }

  @Test
  void anIdentifierCannotBeReusedWithAnotherReasonOrAsAMovement() throws Exception {
    var requestId = UUID.randomUUID();
    assertThat(send("/adjustments", adjustment(requestId, "OUT", "1", "Conteo")).status()).isEqualTo(201);

    assertThat(send("/adjustments", adjustment(requestId, "OUT", "1", "Derrame")).status()).isEqualTo(409);
    assertThat(send("/movements", movement(requestId, "OUT", "1")).status()).isEqualTo(409);
    assertLedger(2, "9");
  }

  @Test
  void adjustmentBasedOnAnOutdatedBalanceIsRejected() throws Exception {
    var count = adjustment(UUID.randomUUID(), "OUT", "4", "Conteo físico");
    assertThat(send("/movements", movement(UUID.randomUUID(), "OUT", "4")).status()).isEqualTo(201);

    var rejected = send("/adjustments", count);

    assertThat(rejected.status()).isEqualTo(409);
    assertThat(rejected.body().get("detail").asText()).contains("saldo del lote cambió");
    assertLedger(2, "6");
    for (String invalidBalance : List.of("-1", "0.0000001")) {
      count.put("expectedBalance", invalidBalance);
      assertThat(send("/adjustments", count).status()).isEqualTo(400);
    }
    count.remove("expectedBalance");
    assertThat(send("/adjustments", count).status()).isEqualTo(400);
    assertLedger(2, "6");
  }

  @Test
  void retriedAdjustmentReturnsTheSavedOneAfterTheBalanceChanged() throws Exception {
    var request = adjustment(UUID.randomUUID(), "OUT", "4", "Conteo físico");
    var saved = send("/adjustments", request);
    assertThat(send("/movements", movement(UUID.randomUUID(), "IN", "1")).status()).isEqualTo(201);

    var retried = send("/adjustments", request);

    assertThat(retried.status()).isEqualTo(201);
    assertThat(retried.body().get("id")).isEqualTo(saved.body().get("id"));
    assertLedger(3, "7");
  }

  @Test
  void onlyOneOfSeveralSimultaneousAdjustmentsOfTheSameBalanceIsSaved() throws Exception {
    var responses = together(() -> send("/adjustments", adjustment(UUID.randomUUID(), "OUT", "2", "Conteo físico")));

    assertThat(responses).extracting(Response::status).containsExactlyInAnyOrder(201, 409, 409, 409);
    assertLedger(2, "8");
  }

  @Test
  void adjustmentCanEmptyTheLot() throws Exception {
    assertThat(send("/adjustments", adjustment(UUID.randomUUID(), "OUT", "10", "Derrame")).status()).isEqualTo(201);
    assertLedger(2, "0");
  }

  @Test
  void managersOfAnotherFarmCannotAdjustTheLot() throws Exception {
    var outsider = users.register(new AuthDtos.RegisterRequest("Otra persona", UUID.randomUUID() + "@example.com", "test-password-123"));
    long otherFarmId = queries.insert("INSERT INTO farm(name) VALUES ('Other stock QA')");
    queries.execute("INSERT INTO farm_membership(farm_id,user_id,role) VALUES (?,?,'ADMIN')", otherFarmId, outsider.id());
    try {
      for (var target : Map.of(farmId, 403, otherFarmId, 404).entrySet()) {
        var body = adjustment(UUID.randomUUID(), "OUT", "1", "Conteo");
        body.put("farmId", target.getKey());
        var request = post("/api/v1/inventory/adjustments").contentType("application/json").content(json.writeValueAsString(body));
        assertThat(send(request, outsider).status()).isEqualTo(target.getValue());
      }
      assertLedger(1, "10");
    } finally {
      queries.execute("DELETE FROM farm WHERE id=?", otherFarmId);
    }
  }

  /** An adjustment made while the screen shows the initial ten kilograms. */
  private Map<String, Object> adjustment(UUID requestId, String direction, String quantity, String reason) {
    var request = new HashMap<>(movement(requestId, direction, quantity));
    request.put("expectedBalance", 10);
    request.put("reason", reason);
    return request;
  }

  private AuthDtos.User member(String role) {
    var user = users.register(new AuthDtos.RegisterRequest("Integrante", UUID.randomUUID() + "@example.com", "test-password-123"));
    queries.execute("INSERT INTO farm_membership(farm_id,user_id,role) VALUES (?,?,?)", farmId, user.id(), role);
    return user;
  }

  private void assertLedger(int movements, String balance) {
    assertThat(queries.value("SELECT balance FROM inventory_lot WHERE id=?", BigDecimal.class, lotId)).isEqualByComparingTo(balance);
    assertThat(queries.value("SELECT SUM(CASE direction WHEN 'IN' THEN quantity ELSE -quantity END) FROM inventory_movement WHERE lot_id=?",
      BigDecimal.class, lotId)).isEqualByComparingTo(balance);
    assertThat(queries.value("SELECT COUNT(*) FROM inventory_movement WHERE lot_id=?", Integer.class, lotId)).isEqualTo(movements);
  }

  private Map<String, Object> movement(UUID requestId, String direction, String quantity) {
    return Map.of("farmId", farmId, "lotId", lotId, "requestId", requestId, "direction", direction, "quantity", quantity);
  }

  private List<Response> together(Callable<Response> request) throws Exception {
    var start = new CyclicBarrier(SIMULTANEOUS_REQUESTS);
    var workers = Executors.newFixedThreadPool(SIMULTANEOUS_REQUESTS);
    try {
      var pending = IntStream.range(0, SIMULTANEOUS_REQUESTS).mapToObj(index -> workers.submit(() -> {
        start.await(10, TimeUnit.SECONDS);
        return request.call();
      })).toList();
      var responses = new ArrayList<Response>();
      for (var response : pending) responses.add(response.get(15, TimeUnit.SECONDS));
      return responses;
    } finally {
      workers.shutdownNow();
    }
  }

  private Response send(String path, Map<String, Object> body) throws Exception {
    return send(post("/api/v1/inventory" + path).contentType("application/json").content(json.writeValueAsString(body)), supervisor);
  }

  private Response send(MockHttpServletRequestBuilder request, AuthDtos.User user) throws Exception {
    var principal = UsernamePasswordAuthenticationToken.authenticated(user, null, List.of());
    var response = mvc.perform(request.with(authentication(principal)).with(csrf())).andReturn().getResponse();
    return new Response(response.getStatus(), json.readTree(response.getContentAsByteArray()));
  }

  private record Response(int status, JsonNode body) {}
}
