package com.yourco.agro;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yourco.agro.auth.AuthDtos;
import com.yourco.agro.auth.UserService;
import com.yourco.agro.persistence.JpaSql;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static java.util.Map.entry;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class PlantingPostgresTest {
  private static final LocalDate FIRST_DAY = LocalDate.of(2024, 8, 1);
  private static final LocalDate SECOND_DAY = FIRST_DAY.plusDays(1);
  private static final LocalDate CHECK_DAY = SECOND_DAY.plusDays(5);
  private static final LocalDate RESOWING_DAY = CHECK_DAY.plusDays(2);
  private static final LocalDate VERIFICATION_DAY = RESOWING_DAY.plusDays(10);
  private static final Map<String, Object> APPROVAL = Map.of("version", 0, "reason", "Revisión de campo aprobada");

  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;
  @Autowired UserService users;
  @Autowired JpaSql queries;

  private AuthDtos.User farmOwner;
  private long responsibleId;
  private long farmId;
  private long blockId;
  private long cycleId;
  private long lotId;

  @BeforeEach
  void prepareHistoricalCycleWithAcceptedPlants() throws Exception {
    farmOwner = users.register(new AuthDtos.RegisterRequest("Responsable de siembra",
      UUID.randomUUID() + "@example.com", "test-password-123"));
    responsibleId = farmOwner.id();
    var polygon = Map.of("coordinates", List.of(List.of(
      List.of(-74.1, 10.5), List.of(-74.11, 10.5), List.of(-74.11, 10.51))));
    farmId = save("farms", Map.of("name", "Finca de siembra QA"), 200).required("id").asLong();
    long fieldId = save("fields", Map.of("farmId", farmId, "name", "Campo QA", "polygon", polygon), 200)
      .required("id").asLong();
    blockId = save("blocks", Map.of("fieldId", fieldId, "code", "NORTE", "polygon", polygon, "areaHa", 2), 200)
      .required("id").asLong();
    cycleId = createHistoricalCycle("CICLO-QA");
    lotId = save("planting/material-lots", Map.of("farmId", farmId, "materialType", "COLINO",
      "crop", "Plátano", "variety", "Hartón", "supplier", "Vivero QA", "sourceReference", "Recepción 1",
      "quantityReceived", 1000, "healthInspection", "Inspección conforme"), 201).required("id").asLong();
    save("planting/material-lots/" + lotId + "/decision", Map.of("version", 0, "status", "ACCEPTED",
      "quantityAccepted", 1000, "quantityRejected", 0, "reason", "Conteo verificado"), 200);
  }

  @Test
  void retryingSecondExecutionPreservesOneConsumptionAndFieldEventPerWorkday() throws Exception {
    long planId = createDraft(cycleId, 1000);
    String planPath = "planting/plans/" + planId;
    save(planPath + "/approve", APPROVAL, 200);
    var reservedLot = overview().required("materialLots").required(0);
    assertThat(reservedLot.required("quantityReserved").decimalValue()).isEqualByComparingTo("1000");
    assertThat(reservedLot.required("quantityAvailable").decimalValue()).isEqualByComparingTo("0");
    save(planPath + "/task", Map.of(), 200);
    String executionsPath = planPath + "/executions";
    var first = save(executionsPath, execution(FIRST_DAY, "0.40", 400, 0, UUID.randomUUID()), 201);
    UUID secondKey = UUID.randomUUID();
    var secondDay = execution(SECOND_DAY, "0.35", 350, 0, secondKey);
    var second = save(executionsPath, secondDay, 201);
    var replay = save(executionsPath, secondDay, 201);
    assertThat(replay).isEqualTo(second);
    assertThat(first.required("eventId")).isNotEqualTo(second.required("eventId"));
    write(executionsPath, execution(SECOND_DAY, "0.35", 351, 0, secondKey)).andExpect(status().isConflict());
    write(executionsPath, execution(SECOND_DAY, "0.25", 250, 1, UUID.randomUUID())).andExpect(status().isConflict());

    save("planting/cycles/" + cycleId + "/stages", Map.of("stage", "CLOSED", "observedOn", FIRST_DAY), 201);
    save("planting/cycles/" + cycleId + "/establishment-checks", Map.of("checkedOn", SECOND_DAY.plusDays(7),
      "plantsChecked", 100, "survivingPlants", 96, "deadPlants", 4, "replacedPlants", 0), 201);
    var persisted = overview();
    assertThat(persisted.required("executions").size()).isEqualTo(2);
    var lot = persisted.required("materialLots").required(0);
    assertThat(lot.required("quantityConsumed").decimalValue()).isEqualByComparingTo("750");
    assertThat(lot.required("quantityRemaining").decimalValue()).isEqualByComparingTo("250");
    assertThat(lot.required("quantityReserved").decimalValue()).isEqualByComparingTo("250");
    assertThat(lot.required("quantityAvailable").decimalValue()).isEqualByComparingTo("0");
    var plan = persisted.required("plans").required(0);
    assertThat(plan.required("quantityReserved").asLong()).isEqualTo(250);
    assertThat(plan.required("quantityConsumed").asLong()).isEqualTo(750);
    var cycle = persisted.required("cycles").required(0);
    assertThat(cycle.required("status").asText()).isEqualTo("ESTABLISHING");
    assertThat(cycle.required("currentStage").asText()).isEqualTo("ESTABLISHMENT");
    assertThat(cycle.required("closedOn").isNull()).isTrue();
    var summary = cycle.required("summary");
    assertThat(summary.required("plannedAreaHa").decimalValue()).isEqualByComparingTo("1");
    assertThat(summary.required("executedAreaHa").decimalValue()).isEqualByComparingTo("0.75");
    assertThat(summary.required("remainingAreaHa").decimalValue()).isEqualByComparingTo("0.25");
    assertThat(summary.required("targetPlants").asInt()).isEqualTo(1000);
    assertThat(summary.required("plantsPlanted").asInt()).isEqualTo(750);
    assertThat(summary.required("remainingPlants").asInt()).isEqualTo(250);
    assertThat(summary.required("firstExecutionOn").asText()).isEqualTo(FIRST_DAY.toString());
    assertThat(summary.required("lastExecutionOn").asText()).isEqualTo(SECOND_DAY.toString());
    assertThat(summary.required("plantsChecked").asInt()).isEqualTo(100);
    assertThat(summary.required("survivingPlants").asInt()).isEqualTo(96);
    assertThat(summary.required("lastCheckOn").asText()).isEqualTo(SECOND_DAY.plusDays(7).toString());
    assertThat(queries.value("SELECT count(*) FROM field_event WHERE block_id=?", Long.class, blockId)).isEqualTo(2);
  }

  @Test
  void closingCycleReleasesUnspentMaterialAndPreservesFieldDiscards() throws Exception {
    long planId = createDraft(cycleId, 600);
    String planPath = "planting/plans/" + planId;
    save(planPath + "/approve", APPROVAL, 200);
    save(planPath + "/task", Map.of(), 200);
    var workday = execution(FIRST_DAY, "0.50", 300, 10, UUID.randomUUID());
    var receipt = save(planPath + "/executions", workday, 201);
    var beforeClose = overview();
    var summary = beforeClose.required("cycles").required(0).required("summary");
    assertThat(summary.required("plantsPlanted").asInt()).isEqualTo(300);
    assertThat(summary.required("plantsRejected").asInt()).isEqualTo(10);
    assertThat(summary.required("remainingPlants").asInt()).isEqualTo(300);
    assertThat(summary.required("survivingPlants").isNull()).isTrue();
    var lot = beforeClose.required("materialLots").required(0);
    assertThat(lot.required("quantityConsumed").decimalValue()).isEqualByComparingTo("310");
    assertThat(lot.required("quantityReserved").decimalValue()).isEqualByComparingTo("290");
    assertThat(lot.required("quantityAvailable").decimalValue()).isEqualByComparingTo("400");

    String stagesPath = "planting/cycles/" + cycleId + "/stages";
    save(stagesPath, Map.of("stage", "VEGETATIVE", "observedOn", SECOND_DAY), 201);
    save(stagesPath, Map.of("stage", "CLOSED", "observedOn", FIRST_DAY), 201);
    var afterHistoricalClose = overview();
    assertThat(afterHistoricalClose.required("cycles").required(0).required("currentStage").asText()).isEqualTo("VEGETATIVE");
    assertThat(afterHistoricalClose.required("materialLots").required(0).required("quantityReserved").asInt()).isEqualTo(290);
    save(stagesPath, Map.of("stage", "CLOSED", "observedOn", SECOND_DAY.plusDays(1)), 201);
    save(stagesPath, Map.of("stage", "FLOWERING", "observedOn", SECOND_DAY), 201);
    assertThat(save(planPath + "/executions", workday, 201)).isEqualTo(receipt);
    var closed = overview();
    assertThat(closed.required("cycles").required(0).required("status").asText()).isEqualTo("CLOSED");
    assertThat(closed.required("cycles").required(0).required("closedOn").asText()).isEqualTo(SECOND_DAY.plusDays(1).toString());
    assertThat(closed.required("cycles").required(0).required("stageHistory"))
      .extracting(observation -> observation.required("stage").asText()).contains("FLOWERING");
    var releasedLot = closed.required("materialLots").required(0);
    assertThat(releasedLot.required("quantityConsumed").decimalValue()).isEqualByComparingTo("310");
    assertThat(releasedLot.required("quantityReserved").decimalValue()).isEqualByComparingTo("0");
    assertThat(releasedLot.required("quantityAvailable").decimalValue()).isEqualByComparingTo("690");
  }

  @Test
  void concurrentApprovalsReserveOnlyOnePlanWhenBothExceedSharedAvailability() throws Exception {
    long firstPlan = createDraft(cycleId, 700);
    long secondCycleId = createHistoricalCycle("CICLO-SUR");
    long secondPlan = createDraft(secondCycleId, 700);
    var start = new CyclicBarrier(2);
    var workers = Executors.newFixedThreadPool(2);
    try {
      var first = workers.submit(() -> approveWhenReady(firstPlan, start));
      var second = workers.submit(() -> approveWhenReady(secondPlan, start));
      assertThat(List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS)))
        .containsExactlyInAnyOrder(200, 409);
    } finally {
      workers.shutdownNow();
    }
    var persisted = overview();
    var lot = persisted.required("materialLots").required(0);
    assertThat(lot.required("quantityReserved").decimalValue()).isEqualByComparingTo("700");
    assertThat(lot.required("quantityAvailable").decimalValue()).isEqualByComparingTo("300");
    assertThat(persisted.required("plans")).extracting(plan -> plan.required("status").asText())
      .containsExactlyInAnyOrder("APPROVED", "DRAFT");
  }

  @Test
  void resowingFromRowMortalityConsumesActualMaterialAndVerifiesEstablishedPlantsOnce() throws Exception {
    long planId = createDraft(cycleId, 300);
    String planPath = "planting/plans/" + planId;
    save(planPath + "/approve", APPROVAL, 200);
    save(planPath + "/task", Map.of(), 200);
    save(planPath + "/executions", execution(FIRST_DAY, "1", 300, 0, UUID.randomUUID()), 201);
    long rowId = createRow(blockId, "S-1");
    var worker = addMember("Operario de campo", "WORKER");
    var fieldAgronomist = addMember("Agrónoma de campo", "AGRONOMIST");
    long checkId = save("planting/cycles/" + cycleId + "/establishment-checks", mortalityCheck(rowId), 201)
      .required("id").asLong();
    String schedulePath = "planting/establishment-checks/" + checkId + "/resowings";
    var schedule = schedule(worker.id(), 8);
    writeAs(worker, schedulePath, schedule).andExpect(status().isForbidden());
    var creation = writeAs(fieldAgronomist, schedulePath, schedule).andExpect(status().isCreated()).andReturn().getResponse();
    var scheduled = json.readTree(creation.getContentAsByteArray());
    assertThat(scheduled.required("status").asText()).isEqualTo("SCHEDULED");
    long resowingId = scheduled.required("id").asLong();
    long taskId = scheduled.required("taskId").asLong();
    String location = creation.getHeader("Location");
    assertThat(location).isEqualTo("/api/v1/planting/resowings/" + resowingId);
    var detail = mvc.perform(get(location).with(authentication(principal(fieldAgronomist))))
      .andExpect(status().isOk()).andReturn().getResponse();
    assertThat(json.readTree(detail.getContentAsByteArray())).isEqualTo(scheduled);
    var outsider = users.register(new AuthDtos.RegisterRequest("Operario externo", UUID.randomUUID() + "@example.com", "test-password-123"));
    mvc.perform(get(location).with(authentication(principal(outsider)))).andExpect(status().isForbidden());
    assertThat(saveAs(fieldAgronomist, schedulePath, schedule, 201).required("taskId").asLong()).isEqualTo(taskId);
    write(schedulePath, schedule(worker.id(), 7)).andExpect(status().isConflict());
    var reservedLot = overview().required("materialLots").required(0);
    assertThat(reservedLot.required("quantityReserved").asInt()).isEqualTo(8);
    assertThat(reservedLot.required("quantityAvailable").asInt()).isEqualTo(692);
    var task = readAssignedTask(worker, taskId);
    assertThat(task.required("status").asText()).isEqualTo("pending");
    assertThat(task.required("resowingCycleId").asLong()).isEqualTo(cycleId);
    assertThat(task.required("resowingCheckId").asLong()).isEqualTo(checkId);
    assertThat(task.required("blockId").asLong()).isEqualTo(blockId);
    assertThat(task.required("assigneeId").asLong()).isEqualTo(worker.id());
    assertThat(task.required("date").asText()).isEqualTo(RESOWING_DAY.toString());
    assertThat(task.required("instructions").asText()).contains("S-1", "#" + lotId);
    assertTaskCannotSkipResowingTransition(task, "review");

    String resowingPath = "planting/resowings/" + resowingId;
    var verification = Map.of("verifiedOn", VERIFICATION_DAY, "establishedPlants", 6);
    write(resowingPath + "/verification", verification).andExpect(status().isConflict());
    var execution = Map.of("executedOn", RESOWING_DAY, "replantedPlants", 7);
    var executed = saveAs(worker, resowingPath + "/execution", execution, 200);
    assertThat(executed.required("status").asText()).isEqualTo("EXECUTED");
    assertThat(saveAs(worker, resowingPath + "/execution", execution, 200).required("id").asLong()).isEqualTo(resowingId);
    write(resowingPath + "/execution", Map.of("executedOn", RESOWING_DAY, "replantedPlants", 5))
      .andExpect(status().isConflict());
    var taskForReview = readAssignedTask(worker, taskId);
    assertThat(taskForReview.required("status").asText()).isEqualTo("review");
    assertTaskCannotSkipResowingTransition(taskForReview, "completed");
    writeAs(worker, resowingPath + "/verification", verification).andExpect(status().isForbidden());
    write(resowingPath + "/verification", Map.of("verifiedOn", VERIFICATION_DAY, "establishedPlants", 8))
      .andExpect(status().isBadRequest());
    write(resowingPath + "/verification", Map.of("verifiedOn", CHECK_DAY, "establishedPlants", 2))
      .andExpect(status().isBadRequest());
    saveAs(fieldAgronomist, resowingPath + "/verification", verification, 200);
    saveAs(fieldAgronomist, resowingPath + "/verification", verification, 200);
    write(resowingPath + "/verification", Map.of("verifiedOn", VERIFICATION_DAY, "establishedPlants", 5))
      .andExpect(status().isConflict());

    var persisted = overview();
    assertThat(persisted.required("resowings").size()).isEqualTo(1);
    var resowing = persisted.required("resowings").required(0);
    assertThat(resowing.required("status").asText()).isEqualTo("VERIFIED");
    assertThat(resowing.required("rowId").asLong()).isEqualTo(rowId);
    assertThat(resowing.required("checkId").asLong()).isEqualTo(checkId);
    assertThat(resowing.required("materialLotId").asLong()).isEqualTo(lotId);
    assertThat(resowing.required("responsibleId").asLong()).isEqualTo(worker.id());
    assertThat(resowing.required("plannedPlants").asInt()).isEqualTo(8);
    assertThat(resowing.required("replantedPlants").asInt()).isEqualTo(7);
    assertThat(resowing.required("establishedPlants").asInt()).isEqualTo(6);
    assertThat(resowing.required("verifiedOn").asText()).isEqualTo(VERIFICATION_DAY.toString());
    var cycle = persisted.required("cycles").required(0);
    assertThat(cycle.required("establishmentChecks").required(0).required("rowId").asLong()).isEqualTo(rowId);
    assertThat(cycle.required("summary").required("plantsPlanted").asInt()).isEqualTo(300);
    var lot = persisted.required("materialLots").required(0);
    assertThat(lot.required("quantityConsumed").asInt()).isEqualTo(307);
    assertThat(lot.required("quantityReserved").asInt()).isZero();
    assertThat(lot.required("quantityAvailable").asInt()).isEqualTo(693);
    assertThat(readAssignedTask(worker, taskId).required("status").asText()).isEqualTo("completed");
    mvc.perform(delete("/api/v1/rows/" + rowId).with(authentication(principal(farmOwner))).with(csrf()))
      .andExpect(status().isConflict());
    assertThat(queries.value("SELECT count(*) FROM farm_task WHERE farm_id=?", Long.class, farmId)).isEqualTo(2);
  }

  @Test
  void rowMortalityRequiresTheCycleRowAndRejectsExcessiveOrUnfundedResowing() throws Exception {
    String checkPath = "planting/cycles/" + cycleId + "/establishment-checks";
    var control = Map.of("checkedOn", CHECK_DAY, "plantsChecked", 100,
      "survivingPlants", 90, "deadPlants", 10, "replacedPlants", 2);
    long unlocatedCheckId = save(checkPath, control, 201).required("id").asLong();
    write("planting/establishment-checks/" + unlocatedCheckId + "/resowings", schedule(responsibleId, 4))
      .andExpect(status().isBadRequest());
    long otherBlockId = queries.insert("""
      INSERT INTO block(field_id,code,geom) SELECT field_id, 'SUR', geom FROM block WHERE id=?
      """, blockId);
    long otherBlockRow = createRow(otherBlockId, "SUR-1");
    write(checkPath, mortalityCheck(otherBlockRow)).andExpect(status().isBadRequest());
    long rowId = createRow(blockId, "R-2");
    long neighboringRow = createRow(blockId, "R-3");
    queries.execute("UPDATE crop_cycle SET row_id=? WHERE id=?", rowId, cycleId);
    write(checkPath, mortalityCheck(neighboringRow)).andExpect(status().isBadRequest());
    long checkId = save(checkPath, control, 201).required("id").asLong();
    String schedulePath = "planting/establishment-checks/" + checkId + "/resowings";
    write(schedulePath, schedule(responsibleId, 9)).andExpect(status().isBadRequest());
    write(schedulePath, Map.of("scheduledOn", CHECK_DAY.minusDays(1), "responsibleId", responsibleId,
      "materialLotId", lotId, "plannedPlants", 4)).andExpect(status().isBadRequest());
    long planId = createDraft(cycleId, 996);
    save("planting/plans/" + planId + "/approve", APPROVAL, 200);
    write(schedulePath, schedule(responsibleId, 8)).andExpect(status().isConflict());
    var replant = save(schedulePath, schedule(responsibleId, 4), 201);
    assertThat(replant.required("rowId").asLong()).isEqualTo(rowId);
    String executionPath = "planting/resowings/" + replant.required("id").asLong() + "/execution";
    write(executionPath, Map.of("executedOn", RESOWING_DAY, "replantedPlants", 5))
      .andExpect(status().isBadRequest());
    write(executionPath, Map.of("executedOn", CHECK_DAY.minusDays(1), "replantedPlants", 2))
      .andExpect(status().isBadRequest());
    assertThat(overview().required("materialLots").required(0).required("quantityReserved").asInt()).isEqualTo(1000);
    save(executionPath, Map.of("executedOn", RESOWING_DAY, "replantedPlants", 4), 200);
    String verifyPath = "planting/resowings/" + replant.required("id").asLong() + "/verification";
    save(verifyPath, Map.of("verifiedOn", VERIFICATION_DAY, "establishedPlants", 0), 200);
    var resowing = overview().required("resowings").required(0);
    assertThat(resowing.required("status").asText()).isEqualTo("VERIFIED");
    assertThat(resowing.required("establishedPlants").asInt()).isZero();
  }

  @Test
  void schedulingWithAcceptedMaterialOfAnotherVarietyPreservesStockAndCreatesNoTask() throws Exception {
    long rowId = createRow(blockId, "R-4");
    long checkId = save("planting/cycles/" + cycleId + "/establishment-checks", mortalityCheck(rowId), 201)
      .required("id").asLong();
    long otherLotId = save("planting/material-lots", Map.of("farmId", farmId, "materialType", "COLINO",
      "crop", "Plátano", "variety", "Dominico", "supplier", "Vivero QA", "sourceReference", "Recepción 2",
      "quantityReceived", 50, "healthInspection", "Inspección conforme"), 201).required("id").asLong();
    save("planting/material-lots/" + otherLotId + "/decision", Map.of("version", 0, "status", "ACCEPTED",
      "quantityAccepted", 50, "quantityRejected", 0, "reason", "Conteo verificado"), 200);
    var schedule = Map.of("scheduledOn", RESOWING_DAY, "responsibleId", responsibleId,
      "materialLotId", otherLotId, "plannedPlants", 8);
    write("planting/establishment-checks/" + checkId + "/resowings", schedule).andExpect(status().isBadRequest());
    var persisted = overview();
    assertThat(persisted.required("resowings")).isEmpty();
    assertThat(persisted.required("materialLots")).extracting(lot -> lot.required("quantityReserved").asInt())
      .containsExactly(0, 0);
    assertThat(queries.value("SELECT count(*) FROM farm_task WHERE farm_id=?", Long.class, farmId)).isZero();
  }

  @Test
  void agronomistCanReadOnlyPublicAssigneeFieldsAndWorkerCannotListAssignees() throws Exception {
    var fieldAgronomist = addMember("Agrónoma", "AGRONOMIST");
    var worker = addMember("Responsable de resiembra", "WORKER");
    String assigneesPath = "/api/v1/tasks/assignees";
    var response = mvc.perform(get(assigneesPath).param("farmId", String.valueOf(farmId))
        .with(authentication(principal(fieldAgronomist))))
      .andExpect(status().isOk()).andReturn().getResponse();
    var members = json.readTree(response.getContentAsByteArray());
    assertThat(members).extracting(member -> member.required("userId").asLong())
      .containsExactlyInAnyOrder(responsibleId, fieldAgronomist.id(), worker.id());
    for (var member : members) {
      var fields = new HashSet<String>();
      member.fieldNames().forEachRemaining(fields::add);
      assertThat(fields).containsExactlyInAnyOrder("userId", "name");
    }
    mvc.perform(get(assigneesPath).param("farmId", String.valueOf(farmId)).with(authentication(principal(worker))))
      .andExpect(status().isForbidden());
  }

  private void assertTaskCannotSkipResowingTransition(JsonNode task, String nextStatus) throws Exception {
    var update = Map.of("status", nextStatus, "version", task.required("version").asLong());
    mvc.perform(patch("/api/v1/tasks/" + task.required("id").asText()).with(authentication(principal(farmOwner))).with(csrf())
        .contentType("application/json").content(json.writeValueAsBytes(update)))
      .andExpect(status().isConflict());
  }

  private JsonNode readAssignedTask(AuthDtos.User worker, long taskId) throws Exception {
    var result = mvc.perform(get("/api/v1/tasks").param("farmId", String.valueOf(farmId))
        .with(authentication(principal(worker))))
      .andExpect(status().isOk()).andReturn().getResponse();
    for (var task : json.readTree(result.getContentAsByteArray())) {
      if (task.required("id").asLong() == taskId) {
        return task;
      }
    }
    throw new AssertionError("The assigned worker could not find resowing task " + taskId);
  }

  private AuthDtos.User addMember(String name, String role) {
    var member = users.register(new AuthDtos.RegisterRequest(name, UUID.randomUUID() + "@example.com", "test-password-123"));
    queries.execute("INSERT INTO farm_membership(farm_id,user_id,role) VALUES (?,?,?)", farmId, member.id(), role);
    return member;
  }

  private long createRow(long rowBlockId, String code) throws Exception {
    var line = Map.of("coordinates", List.of(List.of(-74.105, 10.501), List.of(-74.108, 10.502)));
    return save("rows", Map.of("blockId", rowBlockId, "rowCode", code, "line", line), 200).required("id").asLong();
  }

  private Map<String, Object> mortalityCheck(long rowId) {
    return Map.of("checkedOn", CHECK_DAY, "rowId", rowId, "plantsChecked", 100,
      "survivingPlants", 90, "deadPlants", 10, "replacedPlants", 2);
  }

  private Map<String, Object> schedule(long assignedUserId, int plannedPlants) {
    return Map.of("scheduledOn", RESOWING_DAY, "responsibleId", assignedUserId, "materialLotId", lotId,
      "plannedPlants", plannedPlants);
  }

  private static UsernamePasswordAuthenticationToken principal(AuthDtos.User user) {
    return UsernamePasswordAuthenticationToken.authenticated(user, null, List.of());
  }

  private JsonNode saveAs(AuthDtos.User actor, String path, Object request, int expectedStatus) throws Exception {
    var response = writeAs(actor, path, request).andExpect(status().is(expectedStatus)).andReturn().getResponse();
    return json.readTree(response.getContentAsByteArray());
  }

  private ResultActions writeAs(AuthDtos.User actor, String path, Object request) throws Exception {
    return mvc.perform(post("/api/v1/" + path).with(authentication(principal(actor))).with(csrf())
      .contentType("application/json").content(json.writeValueAsBytes(request)));
  }

  private int approveWhenReady(long planId, CyclicBarrier start) throws Exception {
    start.await(10, TimeUnit.SECONDS);
    return write("planting/plans/" + planId + "/approve", APPROVAL).andReturn().getResponse().getStatus();
  }

  private long createHistoricalCycle(String code) throws Exception {
    // New cycles must start today or later. A historical fixture lets two distinct workdays be verified.
    long historicalCycleId = queries.insert("""
      INSERT INTO crop_cycle(block_id,code,crop,variety,planned_planting_from,planned_planting_to,created_by)
      VALUES (?, ?, 'Plátano', 'Hartón', ?, ?, ?)
      """, blockId, code, FIRST_DAY, SECOND_DAY, responsibleId);
    String assessmentPath = "planting/cycles/" + historicalCycleId + "/site-assessment";
    save(assessmentPath, Map.of("previousUse", "Barbecho", "drainage", "Bueno", "floodingRisk", "Bajo"), 201);
    save(assessmentPath + "/approve", APPROVAL, 200);
    return historicalCycleId;
  }

  private long createDraft(long cycleId, int targetPlants) throws Exception {
    var plan = Map.ofEntries(entry("cycleId", cycleId), entry("materialLotId", lotId),
      entry("plannedAreaHa", 1), entry("plantingSystem", "Hileras"), entry("rowSpacingM", 4),
      entry("plantSpacingM", 2.5), entry("targetDensityHa", targetPlants), entry("targetPlants", targetPlants),
      entry("windowFrom", FIRST_DAY), entry("windowTo", SECOND_DAY), entry("responsibleId", responsibleId),
      entry("technicalBasis", "Superficie disponible y conteo en vivero"));
    return save("planting/plans", plan, 201).required("id").asLong();
  }

  private Map<String, Object> execution(LocalDate workday, String areaHa, int planted, int rejected, UUID requestId) {
    return Map.of("executedOn", workday, "areaHa", areaHa, "plantsPlanted", planted,
      "plantsRejected", rejected, "requestId", requestId);
  }

  private JsonNode overview() throws Exception {
    var response = mvc.perform(get("/api/v1/planting").param("farmId", String.valueOf(farmId)).with(authentication(principal(farmOwner))))
      .andExpect(status().isOk()).andReturn().getResponse();
    return json.readTree(response.getContentAsByteArray());
  }

  private JsonNode save(String path, Object request, int expectedStatus) throws Exception {
    return saveAs(farmOwner, path, request, expectedStatus);
  }

  private ResultActions write(String path, Object request) throws Exception {
    return writeAs(farmOwner, path, request);
  }
}
