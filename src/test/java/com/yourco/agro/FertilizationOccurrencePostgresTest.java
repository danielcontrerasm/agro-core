package com.yourco.agro;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yourco.agro.auth.AuthDtos;
import com.yourco.agro.farm.FarmBusinessDate;
import com.yourco.agro.fertilization.FertilizationDtos.Analysis;
import com.yourco.agro.fertilization.FertilizationDtos.Application;
import com.yourco.agro.fertilization.FertilizationDtos.Decision;
import com.yourco.agro.fertilization.FertilizationDtos.DoseUnit;
import com.yourco.agro.fertilization.FertilizationDtos.Nutrient;
import com.yourco.agro.fertilization.FertilizationDtos.Plan;
import com.yourco.agro.fertilization.FertilizationDtos.Recurrence;
import com.yourco.agro.fertilization.FertilizationDtos.Result;
import com.yourco.agro.fertilization.FertilizationDtos.SampleType;
import com.yourco.agro.fertilization.FertilizationDtos.Unit;
import com.yourco.agro.persistence.JpaSql;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class FertilizationOccurrencePostgresTest {
  private static final String PLANS = "/api/v1/fertilization/plans";

  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;
  @Autowired JpaSql queries;

  private long farmId;
  private long lotId;
  private long planId;
  private long firstTaskId;
  private long secondTaskId;
  private LocalDate firstDate;
  private LocalDate secondDate;
  private AuthDtos.User supervisor;
  private AuthDtos.User worker;
  private AuthDtos.User outsider;
  private AuthDtos.User admin;

  @BeforeEach
  void createApprovedWeeklyPlanWithTwoOccurrences() throws Exception {
    firstDate = FarmBusinessDate.today().minusDays(1);
    secondDate = firstDate.plusWeeks(1);
    farmId = queries.insert("INSERT INTO farm(name) VALUES ('Finca QA de reprogramación')");
    long otherFarmId = queries.insert("INSERT INTO farm(name) VALUES ('Otra finca QA de reprogramación')");
    supervisor = member(farmId, "Supervisora QA", "SUPERVISOR");
    admin = member(farmId, "Administradora QA", "ADMIN");
    worker = member(farmId, "Operario QA", "WORKER");
    outsider = member(otherFarmId, "Administrador de otra finca", "ADMIN");
    long fieldId = queries.insert("""
      INSERT INTO field(farm_id, name, geom)
      VALUES (?, 'Campo QA', ST_MakeEnvelope(-75, 4, -74.99, 4.01, 4326))
      """, farmId);
    long blockId = queries.insert("""
      INSERT INTO block(field_id, code, geom, area_ha)
      SELECT id, 'OCURRENCIA-QA', geom, 10 FROM field WHERE id = ?
      """, fieldId);
    long productId = queries.insert("""
      INSERT INTO inventory_product(farm_id, code, name, category, unit, minimum)
      VALUES (?, 'FERT-QA', 'Producto QA', 'Fertilizante', 'kg', 0)
      """, farmId);
    lotId = queries.insert("""
      INSERT INTO inventory_lot(farm_id, product_id, code, balance, unit_cost_cop)
      VALUES (?, ?, 'LOTE-QA', 16, 250)
      """, farmId, productId);
    var sample = new Analysis(blockId, SampleType.SOIL, firstDate.minusDays(1), "Laboratorio QA", "MUESTRA-QA",
      BigDecimal.valueOf(15), null, null,
      List.of(new Result(Nutrient.B, new BigDecimal("0.4"), Unit.MG_KG, "Agua caliente")), null);
    long analysisId = body(send(post("/api/v1/fertilization/analyses"), worker, sample)
      .andExpect(status().isCreated())).get("id").asLong();
    var plan = new Plan(blockId, analysisId, null, "Vegetativo", "Diagnóstico QA", "Practicar reprogramación",
      "Producto QA", "Composición QA", BigDecimal.TEN, DoseUnit.KG_HA, BigDecimal.ONE, "Manual",
      firstDate, LocalTime.of(8, 0), worker.id(), secondDate, null, Recurrence.WEEKLY, secondDate, productId);
    planId = body(send(post(PLANS), supervisor, plan).andExpect(status().isCreated())).get("id").asLong();
    var approved = body(send(post(planPath() + "/approve"), supervisor, new Decision(0L, "Revisión QA"))
      .andExpect(status().isOk()));
    firstTaskId = approved.path("tasks").get(0).path("taskId").asLong();
    secondTaskId = approved.path("tasks").get(1).path("taskId").asLong();
  }

  @Test
  void reschedulesTheSameTaskAndCancelsOnlyTheUnappliedBalanceWithHistory() throws Exception {
    var request = application(firstTaskId, "4", UUID.randomUUID());
    String applications = planPath() + "/applications";
    var application = body(send(post(applications), worker, request).andExpect(status().isCreated()));
    LocalDate newDate = secondDate.plusDays(2);
    UUID rescheduleId = UUID.randomUUID();
    String rescheduleReason = "La cuadrilla cambia de turno";
    var reschedule = Map.of("operationId", rescheduleId, "version", 0, "scheduledOn", newDate, "reason", rescheduleReason);
    String reschedulePath = occurrencePath(secondTaskId) + "/reschedule";
    var rescheduled = body(send(post(reschedulePath), supervisor, reschedule).andExpect(status().isOk())
      .andExpect(jsonPath("$.taskId").value(secondTaskId))
      .andExpect(jsonPath("$.originalOccurrenceOn").value(secondDate.toString()))
      .andExpect(jsonPath("$.occurrenceOn").value(newDate.toString()))
      .andExpect(jsonPath("$.version").value(1))
      .andExpect(jsonPath("$.plannedQuantity").value(10))
      .andExpect(jsonPath("$.pendingQuantity").value(10))
      .andExpect(jsonPath("$.history.length()").value(1))
      .andExpect(jsonPath("$.history[0].operationId").value(rescheduleId.toString()))
      .andExpect(jsonPath("$.history[0].action").value("RESCHEDULE"))
      .andExpect(jsonPath("$.history[0].changedBy").value(supervisor.id()))
      .andExpect(jsonPath("$.history[0].changedAt").isString())
      .andExpect(jsonPath("$.history[0].reason").value(rescheduleReason))
      .andExpect(jsonPath("$.history[0].previousOccurrenceOn").value(secondDate.toString()))
      .andExpect(jsonPath("$.history[0].occurrenceOn").value(newDate.toString())));
    assertThat(body(send(post(reschedulePath), supervisor, reschedule).andExpect(status().isOk())))
      .isEqualTo(rescheduled);
    send(post(reschedulePath), supervisor,
      Map.of("operationId", rescheduleId, "version", 0, "scheduledOn", newDate.plusDays(1), "reason", rescheduleReason))
      .andExpect(status().isConflict());

    UUID cancelId = UUID.randomUUID();
    String cancelReason = "Se revisó el saldo de la primera aplicación";
    var cancel = Map.of("operationId", cancelId, "version", 1, "reason", cancelReason);
    String cancelPath = occurrencePath(firstTaskId) + "/cancel-balance";
    var canceled = body(send(post(cancelPath), admin, cancel).andExpect(status().isOk())
      .andExpect(jsonPath("$.taskId").value(firstTaskId))
      .andExpect(jsonPath("$.taskStatus").value("progress"))
      .andExpect(jsonPath("$.plannedQuantity").value(10))
      .andExpect(jsonPath("$.appliedQuantity").value(4))
      .andExpect(jsonPath("$.canceledQuantity").value(6))
      .andExpect(jsonPath("$.pendingQuantity").value(0))
      .andExpect(jsonPath("$.canCancelBalance").value(false))
      .andExpect(jsonPath("$.history.length()").value(1))
      .andExpect(jsonPath("$.history[0].operationId").value(cancelId.toString()))
      .andExpect(jsonPath("$.history[0].action").value("CANCEL_BALANCE"))
      .andExpect(jsonPath("$.history[0].reason").value(cancelReason))
      .andExpect(jsonPath("$.history[0].changedBy").value(admin.id()))
      .andExpect(jsonPath("$.history[0].changedAt").isString())
      .andExpect(jsonPath("$.history[0].appliedQuantity").value(4))
      .andExpect(jsonPath("$.history[0].previousPendingQuantity").value(6))
      .andExpect(jsonPath("$.history[0].pendingQuantity").value(0))
      .andExpect(jsonPath("$.history[0].canceledQuantity").value(6)));
    assertThat(body(send(post(cancelPath), admin, cancel).andExpect(status().isOk()))).isEqualTo(canceled);
    send(post(applications), worker, application(firstTaskId, "1", UUID.randomUUID())).andExpect(status().isConflict());
    assertThat(body(send(post(applications), worker, request).andExpect(status().isCreated())).path("id"))
      .isEqualTo(application.path("id"));

    send(post(planPath() + "/task"), supervisor, Map.of()).andExpect(status().isOk())
      .andExpect(jsonPath("$.tasks.length()").value(2));
    var persisted = body(getAs("/api/v1/fertilization?farmId=" + farmId, admin).andExpect(status().isOk())
      .andExpect(jsonPath("$.plans[0].id").value(planId))
      .andExpect(jsonPath("$.plans[0].totalQuantity").value(20))
      .andExpect(jsonPath("$.plans[0].appliedQuantity").value(4))
      .andExpect(jsonPath("$.plans[0].pendingQuantity").value(10))
      .andExpect(jsonPath("$.plans[0].canceledQuantity").value(6))
      .andExpect(jsonPath("$.plans[0].tasks[0].history.length()").value(1))
      .andExpect(jsonPath("$.plans[0].tasks[1].history.length()").value(1))
      .andExpect(jsonPath("$.applications.length()").value(1))).path("applications").get(0);
    assertThat(persisted.path("id")).isEqualTo(application.path("id"));
    assertThat(persisted.path("eventId")).isEqualTo(application.path("eventId"));
    assertThat(persisted.path("costCop").decimalValue()).isEqualByComparingTo("1000");
    assertThat(queries.value("SELECT balance FROM inventory_lot WHERE id = ?", BigDecimal.class, lotId))
      .isEqualByComparingTo("12");
    assertThat(queries.value("SELECT COUNT(*) FROM inventory_movement WHERE lot_id = ?", Long.class, lotId)).isEqualTo(1L);
    assertThat(queries.value("SELECT COUNT(*) FROM farm_financial_entry WHERE farm_id = ?", Long.class, farmId)).isEqualTo(1L);
    assertThat(queries.value("SELECT event_type FROM field_event WHERE id = ?", String.class, persisted.path("eventId").asLong()))
      .isEqualTo("FERTILIZER_APPLICATION");

    getAs("/api/v1/tasks?farmId=" + farmId, worker).andExpect(status().isOk())
      .andExpect(jsonPath("$.length()").value(2))
      .andExpect(jsonPath("$[1].id").value(Long.toString(secondTaskId)))
      .andExpect(jsonPath("$[1].date").value(newDate.toString()));
    send(patch("/api/v1/tasks/" + firstTaskId), worker,
      Map.of("version", canceled.path("version").asLong(), "status", "review", "notes", "Enviar ejecución parcial a revisión"))
      .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("review"));
  }

  @Test
  void rejectsUnauthorizedAndStaleOccurrenceChanges() throws Exception {
    String reschedulePath = occurrencePath(secondTaskId) + "/reschedule";
    var requested = Map.of("operationId", UUID.randomUUID(), "version", 0, "scheduledOn", secondDate.plusDays(2), "reason", "Lluvia");
    send(post(reschedulePath), worker, requested).andExpect(status().isForbidden());
    send(post(reschedulePath), outsider, requested).andExpect(status().isForbidden());
    mvc.perform(post(reschedulePath).with(authentication(login(supervisor))).contentType(MediaType.APPLICATION_JSON)
      .content(json.writeValueAsBytes(requested))).andExpect(status().isForbidden());
    send(post(reschedulePath), supervisor,
      Map.of("operationId", UUID.randomUUID(), "version", 20, "scheduledOn", secondDate.plusDays(2), "reason", "Lluvia"))
      .andExpect(status().isConflict());
    send(post(reschedulePath), supervisor,
      Map.of("operationId", UUID.randomUUID(), "version", 0, "scheduledOn", secondDate.plusDays(2), "reason", " "))
      .andExpect(status().isBadRequest());
    send(post(occurrencePath(firstTaskId) + "/cancel-balance"), worker,
      Map.of("operationId", UUID.randomUUID(), "version", 0, "reason", "No permitido"))
      .andExpect(status().isForbidden());
    getAs("/api/v1/fertilization?farmId=" + farmId, admin).andExpect(status().isOk())
      .andExpect(jsonPath("$.plans[0].tasks[1].occurrenceOn").value(secondDate.toString()))
      .andExpect(jsonPath("$.plans[0].tasks[1].version").value(0))
      .andExpect(jsonPath("$.plans[0].tasks[1].pendingQuantity").value(10))
      .andExpect(jsonPath("$.plans[0].tasks[1].history.length()").value(0));
  }

  @Test
  void cancelingAnUnstartedOccurrenceCannotBeUndoneFromTheTaskBoard() throws Exception {
    var canceled = body(send(post(occurrencePath(secondTaskId) + "/cancel-balance"), supervisor,
      Map.of("operationId", UUID.randomUUID(), "version", 0, "reason", "Bloque sin acceso"))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.taskStatus").value("blocked"))
      .andExpect(jsonPath("$.appliedQuantity").value(0))
      .andExpect(jsonPath("$.canceledQuantity").value(10))
      .andExpect(jsonPath("$.pendingQuantity").value(0))
      .andExpect(jsonPath("$.canReschedule").value(false)));
    send(patch("/api/v1/tasks/" + secondTaskId), worker,
      Map.of("version", canceled.path("version").asLong(), "status", "progress"))
      .andExpect(status().isConflict());
    send(post(planPath() + "/applications"), worker, application(secondTaskId, "1", UUID.randomUUID()))
      .andExpect(status().isConflict());
    getAs("/api/v1/tasks?farmId=" + farmId, worker).andExpect(status().isOk())
      .andExpect(jsonPath("$[1].status").value("blocked"))
      .andExpect(jsonPath("$[1].fertilizationCanceled").value(true));
    assertThat(queries.value("SELECT balance FROM inventory_lot WHERE id = ?", BigDecimal.class, lotId))
      .isEqualByComparingTo("16");
  }

  @Test
  void correctingAnApplicationKeepsTheOriginalMovementAndReconcilesStockAndCost() throws Exception {
    String applications = planPath() + "/applications";
    var request = application(firstTaskId, "4", UUID.randomUUID());
    var original = body(send(post(applications), worker, request).andExpect(status().isCreated()));
    long movementId = original.path("inventoryMovementId").asLong();
    String corrections = "/api/v1/fertilization/applications/" + original.path("id").asLong() + "/corrections";
    var correction = Map.of("operationId", UUID.randomUUID(), "version", 0, "quantity", 3, "reason", "La bitácora registra 3 kg");
    send(post(corrections), worker, correction).andExpect(status().isForbidden());
    send(post(corrections), outsider, correction).andExpect(status().isForbidden());
    send(post(corrections), supervisor, correction).andExpect(status().isCreated())
      .andExpect(jsonPath("$.quantity").value(3))
      .andExpect(jsonPath("$.version").value(1))
      .andExpect(jsonPath("$.inventoryMovementId").value(movementId))
      .andExpect(jsonPath("$.corrections[0].previousQuantity").value(4))
      .andExpect(jsonPath("$.corrections[0].quantity").value(3))
      .andExpect(jsonPath("$.corrections[0].reason").value("La bitácora registra 3 kg"))
      .andExpect(jsonPath("$.corrections[0].correctedBy").value(supervisor.id()))
      .andExpect(jsonPath("$.corrections[0].costCop").doesNotExist());
    send(post(corrections), supervisor, correction).andExpect(status().isCreated()).andExpect(jsonPath("$.corrections.length()").value(1));
    assertStockAndCost("13", "750");
    assertThat(queries.value("SELECT quantity FROM inventory_movement WHERE id = ? AND direction = 'OUT'", BigDecimal.class, movementId))
      .isEqualByComparingTo("4");
    assertThat(queries.value("""
      SELECT m.quantity FROM fertilization_application_correction c JOIN inventory_movement m ON m.id = c.inventory_movement_id
      WHERE c.application_id = ? AND m.direction = 'IN'
      """, BigDecimal.class, original.path("id").asLong())).isEqualByComparingTo("1");
    assertThat(queries.value("SELECT notes FROM field_event WHERE id = ?", String.class, original.path("eventId").asLong()))
      .contains("4 kg").endsWith("Corrección: 3 kg");
    send(post(applications), worker, request).andExpect(status().isCreated())
      .andExpect(jsonPath("$.id").value(original.path("id").asLong())).andExpect(jsonPath("$.quantity").value(3));

    queries.execute("UPDATE inventory_lot SET unit_cost_cop = 999 WHERE id = ?", lotId);
    var increase = Map.of("operationId", UUID.randomUUID(), "version", 1, "quantity", "5.5", "reason", "Segunda revisión");
    send(post(corrections), admin, increase).andExpect(status().isCreated())
      .andExpect(jsonPath("$.costCop").value(1375)).andExpect(jsonPath("$.corrections[0].previousCostCop").value(750))
      .andExpect(jsonPath("$.corrections[1].quantity").value(3));
    assertStockAndCost("10.5", "1375");
    getAs("/api/v1/fertilization?farmId=" + farmId, admin).andExpect(status().isOk())
      .andExpect(jsonPath("$.plans[0].appliedQuantity").value(5.5))
      .andExpect(jsonPath("$.plans[0].tasks[0].pendingQuantity").value(4.5))
      .andExpect(jsonPath("$.applications[0].corrections.length()").value(2));
  }

  @Test
  void rejectsCorrectionsThatAreStaleUnjustifiedOrBeyondThePlanAndTheStock() throws Exception {
    var original = body(send(post(planPath() + "/applications"), worker, application(firstTaskId, "4", UUID.randomUUID()))
      .andExpect(status().isCreated()));
    String corrections = "/api/v1/fertilization/applications/" + original.path("id").asLong() + "/corrections";
    correct(corrections, 0, "3", " ").andExpect(status().isBadRequest());
    correct(corrections, 0, "0", "Sin ejecución").andExpect(status().isBadRequest());
    correct(corrections, 0, "4", "Sin cambio").andExpect(status().isBadRequest());
    correct(corrections, 0, "10.1", "Supera el plan").andExpect(status().isBadRequest());
    correct(corrections, 1, "3", "Versión anterior").andExpect(status().isConflict());
    correct("/api/v1/fertilization/applications/0/corrections", 0, "3", "No existe").andExpect(status().isNotFound());
    queries.execute("UPDATE inventory_lot SET balance = 1 WHERE id = ?", lotId);
    correct(corrections, 0, "6", "Supera el lote").andExpect(status().isConflict())
      .andExpect(jsonPath("$.detail").value("La cantidad supera las existencias del lote."));
  }

  @Test
  void cancelingAgainAfterACorrectionKeepsTheBalanceAlreadyCanceled() throws Exception {
    var original = body(send(post(planPath() + "/applications"), worker, application(firstTaskId, "4", UUID.randomUUID()))
      .andExpect(status().isCreated()));
    String corrections = "/api/v1/fertilization/applications/" + original.path("id").asLong() + "/corrections";
    String cancelPath = occurrencePath(firstTaskId) + "/cancel-balance";
    long version = body(send(post(cancelPath), supervisor, Map.of("operationId", UUID.randomUUID(),
      "version", queries.value("SELECT version FROM farm_task WHERE id = ?", Long.class, firstTaskId), "reason", "Fin del ciclo"))
      .andExpect(status().isOk())).path("version").asLong();
    correct(corrections, 0, "5", "El saldo ya se canceló").andExpect(status().isBadRequest());
    correct(corrections, 0, "3", "Bitácora revisada").andExpect(status().isCreated());
    send(post(cancelPath), supervisor, Map.of("operationId", UUID.randomUUID(), "version", version, "reason", "Ajuste del saldo"))
      .andExpect(status().isOk()).andExpect(jsonPath("$.appliedQuantity").value(3))
      .andExpect(jsonPath("$.canceledQuantity").value(7)).andExpect(jsonPath("$.pendingQuantity").value(0));
  }

  private ResultActions correct(String path, long version, String quantity, String reason) throws Exception {
    return send(post(path), supervisor,
      Map.of("operationId", UUID.randomUUID(), "version", version, "quantity", quantity, "reason", reason));
  }

  private void assertStockAndCost(String balance, String cost) {
    assertThat(queries.value("SELECT balance FROM inventory_lot WHERE id = ?", BigDecimal.class, lotId)).isEqualByComparingTo(balance);
    assertThat(queries.value("SELECT SUM(amount) FROM farm_financial_entry WHERE farm_id = ?", BigDecimal.class, farmId))
      .isEqualByComparingTo(cost);
  }

  private Application application(long taskId, String quantity, UUID operationId) {
    return new Application(Instant.now().minusSeconds(60), new BigDecimal(quantity), new BigDecimal("0.4"),
      "Manual", lotId, "Aplicación QA", taskId, operationId);
  }

  private String planPath() {
    return PLANS + "/" + planId;
  }

  private String occurrencePath(long taskId) {
    return planPath() + "/occurrences/" + taskId;
  }

  private AuthDtos.User member(long memberFarmId, String name, String role) {
    String email = UUID.randomUUID() + "@test.local";
    long userId = queries.insert("INSERT INTO app_user(name, email, password_hash) VALUES (?, ?, 'unused')", name, email);
    queries.execute("INSERT INTO farm_membership(farm_id, user_id, role) VALUES (?, ?, ?)", memberFarmId, userId, role);
    return new AuthDtos.User(userId, name, email);
  }

  private ResultActions send(MockHttpServletRequestBuilder request, AuthDtos.User user, Object payload) throws Exception {
    return mvc.perform(request.with(authentication(login(user))).with(csrf()).contentType(MediaType.APPLICATION_JSON)
      .content(json.writeValueAsString(payload)));
  }

  private ResultActions getAs(String path, AuthDtos.User user) throws Exception {
    return mvc.perform(get(path).with(authentication(login(user))));
  }

  private UsernamePasswordAuthenticationToken login(AuthDtos.User user) {
    return UsernamePasswordAuthenticationToken.authenticated(user, null, List.of());
  }

  private JsonNode body(ResultActions response) throws Exception {
    return json.readTree(response.andReturn().getResponse().getContentAsByteArray());
  }
}
