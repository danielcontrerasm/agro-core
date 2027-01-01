package com.yourco.agro;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.yourco.agro.auth.AuthDtos;
import com.yourco.agro.auth.UserService;
import com.yourco.agro.farm.FarmBusinessDate;
import com.yourco.agro.persistence.JpaSql;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.sql.SQLException;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
  void receiveMaterialForCycleComparesFarmIdsByValueAndRejectsForeignCycles() throws Exception {
    long otherFarmId = 4_000_000_000L + farmId;
    queries.execute("INSERT INTO farm(id,name) VALUES (?, 'Finca con identificador grande')", otherFarmId);
    queries.execute("INSERT INTO farm_membership(farm_id,user_id,role) VALUES (?,?,'ADMIN')", otherFarmId, responsibleId);
    long otherField = queries.insert("""
      INSERT INTO field(farm_id,name,geom) SELECT ?, name, geom FROM field WHERE farm_id=?
      """, otherFarmId, farmId);
    long otherBlock = queries.insert("""
      INSERT INTO block(field_id,code,geom) SELECT ?, code, geom FROM block WHERE id=?
      """, otherField, blockId);
    long otherCycle = queries.insert("""
      INSERT INTO crop_cycle(block_id,code,crop,variety,created_by) VALUES (?, 'SUR', 'Plátano', 'Hartón', ?)
      """, otherBlock, responsibleId);
    var request = materialRequest().put("farmId", otherFarmId).put("cycleId", otherCycle);
    var worker = addMember("Operario de otra finca", "WORKER");
    writeAs(worker, "planting/material-lots", request).andExpect(status().isForbidden());
    write("planting/material-lots", request.deepCopy().put("cycleId", cycleId)).andExpect(status().isBadRequest());

    var lot = save("planting/material-lots", request, 201);
    assertThat(lot.required("farmId").asLong()).isEqualTo(otherFarmId);
    assertThat(queries.values("SELECT cycle_id FROM planting_material_lot WHERE farm_id=?", Long.class, otherFarmId))
      .containsExactly(otherCycle);
  }

  @Test
  void receiveMaterialWithCatalogCropRequiresRealVarietyAndPreservesTextOrCanonicalName() throws Exception {
    long cropId = createCrop("PLATANO");
    queries.execute("UPDATE crop_cycle SET crop_catalog_id=?, variety=NULL WHERE id=?", cropId, cycleId);
    var request = materialRequest().put("cropId", cropId).put("cycleId", cycleId);
    var missing = request.deepCopy();
    missing.remove("variety");
    write("planting/material-lots", missing).andExpect(status().isBadRequest());
    for (String invalid : List.of("  ", "Variedad por definir")) {
      write("planting/material-lots", request.deepCopy().put("variety", invalid)).andExpect(status().isBadRequest());
    }
    var received = save("planting/material-lots", request, 201);
    assertThat(received.required("variety").asText()).isEqualTo("Hartón");
    assertThat(received.required("varietyId").isNull()).isTrue();
    long varietyId = save("catalog/crops/" + cropId + "/varieties",
      Map.of("code", "DOM", "name", "Dominico"), 201).required("id").asLong();
    save("planting/material-lots", request.put("varietyId", varietyId), 201);
    assertThat(queries.values("SELECT variety FROM planting_material_lot WHERE cycle_id=? ORDER BY id", String.class, cycleId))
      .containsExactly("Hartón", "Dominico");
    createDraft(cycleId, 200);
  }

  @Test
  void receiveAndPlanRejectDifferentCatalogIdsEvenWhenBothNamesMatch() throws Exception {
    long cycleCropId = createCrop("PLATANO-1");
    long otherCropId = createCrop("PLATANO-2");
    queries.execute("UPDATE crop_cycle SET crop_catalog_id=? WHERE id=?", cycleCropId, cycleId);
    var request = materialRequest().put("cycleId", cycleId).put("cropId", otherCropId);
    write("planting/material-lots", request).andExpect(status().isBadRequest());
    queries.execute("UPDATE planting_material_lot SET crop_catalog_id=? WHERE id=?", otherCropId, lotId);
    write("planting/plans", draftRequest(cycleId, 100)).andExpect(status().isBadRequest());

    queries.execute("UPDATE planting_material_lot SET crop_catalog_id=NULL, variety='Dominico' WHERE id=?", lotId);
    write("planting/plans", draftRequest(cycleId, 100)).andExpect(status().isBadRequest());
    var current = overview();
    assertThat(current.required("plans")).isEmpty();
    assertThat(current.required("materialLots").size()).isOne();
    assertThat(current.required("materialLots").required(0).required("quantityReserved").asLong()).isZero();
  }

  @Test
  void incompatibleLegacyPlansRejectApprovalAndNewConsumptionButKeepOriginalReceipt() throws Exception {
    String draft = "planting/plans/" + createDraft(cycleId, 100);
    String approved = approvePlan(300);
    save(approved + "/task", Map.of(), 200);
    var workday = execution(FIRST_DAY, "0.25", 75, 0, UUID.randomUUID());
    var receipt = save(approved + "/executions", workday, 201);
    queries.execute("UPDATE planting_material_lot SET crop='Café' WHERE id=?", lotId);

    write(draft + "/approve", APPROVAL).andExpect(status().isConflict());
    write(approved + "/executions", execution(SECOND_DAY, "0.25", 75, 0, UUID.randomUUID()))
      .andExpect(status().isConflict());
    assertThat(save(approved + "/executions", workday, 201)).isEqualTo(receipt);
    var current = overview();
    assertThat(current.required("executions").size()).isOne();
    assertThat(current.required("materialLots").required(0).required("quantityReserved").asInt()).isEqualTo(225);
    assertThat(current.required("materialLots").required(0).required("quantityConsumed").asInt()).isEqualTo(75);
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
    var submissions = submitConcurrently(executionsPath, secondDay, executionsPath, secondDay);
    assertThat(submissions).extracting(MockHttpServletResponse::getStatus).containsExactly(201, 201);
    var second = json.readTree(submissions.get(0).getContentAsByteArray());
    assertThat(json.readTree(submissions.get(1).getContentAsByteArray())).isEqualTo(second);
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
  void closeCycleRequiresAgronomicRoleAndSerializesIdenticalAndConflictingRequests() throws Exception {
    String plan = approvePlan(400);
    long taskId = generateTask(plan);
    var worker = addMember("Operario de siembra", "WORKER");
    var agronomist = addMember("Agrónoma de siembra", "AGRONOMIST");
    String stages = "planting/cycles/" + cycleId + "/stages";
    var closure = Map.of("stage", "CLOSED", "observedOn", SECOND_DAY, "notes", "Cierre acordado");
    var before = overview();
    writeAs(worker, stages, closure).andExpect(status().isForbidden());
    assertThat(overview()).isEqualTo(before);

    var responses = submitConcurrently(stages, closure, stages, closure);
    assertThat(responses).extracting(MockHttpServletResponse::getStatus).containsExactly(201, 201);
    var closed = overview();
    var cycle = closed.required("cycles").required(0);
    assertThat(cycle.required("status").asText()).isEqualTo("CLOSED");
    assertThat(cycle.required("version").asLong())
      .isEqualTo(before.required("cycles").required(0).required("version").asLong() + 1);
    assertThat(cycle.required("stageHistory").size()).isOne();
    assertThat(closed.required("materialLots").required(0).required("quantityReserved").asInt()).isZero();
    var blocked = readAssignedTask(farmOwner, taskId);
    assertThat(blocked.required("status").asText()).isEqualTo("blocked");
    assertThat(blocked.required("plantingClosed").asBoolean()).isTrue();
    assertThat(blocked.required("plantingHasExecution").asBoolean()).isFalse();
    assertThat(readAssignedTask(agronomist, taskId)).isEqualTo(blocked);
    var workerTasks = mvc.perform(get("/api/v1/tasks").param("farmId", String.valueOf(farmId))
        .with(authentication(principal(worker))))
      .andExpect(status().isOk()).andReturn().getResponse();
    assertThat(json.readTree(workerTasks.getContentAsByteArray())).isEmpty();

    save(stages, closure, 201);
    writeAs(agronomist, stages, closure).andExpect(status().isConflict());
    write(stages, Map.of("stage", "CLOSED", "observedOn", SECOND_DAY, "notes", "Otro motivo"))
      .andExpect(status().isConflict());
    write(stages, Map.of("stage", "CLOSED", "observedOn", CHECK_DAY)).andExpect(status().isConflict());
    write(stages, Map.of("stage", "VEGETATIVE", "observedOn", SECOND_DAY)).andExpect(status().isConflict());
    writeAs(worker, stages, Map.of("stage", "FLOWERING", "observedOn", CHECK_DAY)).andExpect(status().isConflict());
    assertThat(overview()).isEqualTo(closed);
    assertThat(readAssignedTask(farmOwner, taskId)).isEqualTo(blocked);
  }

  @Test
  void closedCycleRefusesNewChecksAndLinkedMaterialButKeepsOlderStages() throws Exception {
    String cycle = "planting/cycles/" + cycleId;
    var request = materialRequest().put("cycleId", cycleId);
    long pendingLotId = save("planting/material-lots", request, 201).required("id").asLong();
    save(cycle + "/stages", Map.of("stage", "CLOSED", "observedOn", SECOND_DAY), 201);
    var before = overview();
    write(cycle + "/establishment-checks", Map.of("checkedOn", CHECK_DAY, "plantsChecked", 10,
      "survivingPlants", 8, "deadPlants", 2, "replacedPlants", 0)).andExpect(status().isConflict());
    write("planting/material-lots", request).andExpect(status().isConflict());
    write("planting/material-lots/" + pendingLotId + "/decision", Map.of("version", 0,
      "status", "ACCEPTED", "quantityAccepted", 50, "reason", "Revisión")).andExpect(status().isConflict());
    assertThat(overview()).isEqualTo(before);

    var worker = addMember("Observador", "WORKER");
    var history = saveAs(worker, cycle + "/stages", Map.of("stage", "VEGETATIVE", "observedOn", FIRST_DAY), 201);
    assertThat(history.required("status").asText()).isEqualTo("CLOSED");
    assertThat(history.required("closedOn").asText()).isEqualTo(SECOND_DAY.toString());
    assertThat(history.required("stageHistory").size()).isEqualTo(2);
  }

  @Test
  void canceledCycleRejectsCurrentStageChangesAndNewTasks() throws Exception {
    String plan = approvePlan(200);
    queries.execute("UPDATE crop_cycle SET status='CANCELED' WHERE id=?", cycleId);
    String stages = "planting/cycles/" + cycleId + "/stages";
    var before = overview();
    write(stages, Map.of("stage", "VEGETATIVE", "observedOn", SECOND_DAY)).andExpect(status().isConflict());
    write(stages, Map.of("stage", "CLOSED", "observedOn", SECOND_DAY)).andExpect(status().isConflict());
    write(plan + "/task", Map.of()).andExpect(status().isConflict());
    assertThat(overview()).isEqualTo(before);
  }

  @Test
  void closeWhilePlantingPreservesOnlyWorkCommittedBeforeClosure() throws Exception {
    String plan = approvePlan(300);
    long taskId = generateTask(plan);
    var workday = execution(SECOND_DAY, "0.25", 75, 3, UUID.randomUUID());
    var responses = submitConcurrently("planting/cycles/" + cycleId + "/stages",
      Map.of("stage", "CLOSED", "observedOn", SECOND_DAY), plan + "/executions", workday);
    assertThat(responses.get(0).getStatus()).isEqualTo(201);
    int executionStatus = responses.get(1).getStatus();
    assertThat(executionStatus).isIn(201, 409);
    boolean didPlant = executionStatus == 201;
    var current = overview();
    var lot = current.required("materialLots").required(0);
    assertThat(current.required("cycles").required(0).required("status").asText()).isEqualTo("CLOSED");
    assertThat(current.required("executions").size()).isEqualTo(didPlant ? 1 : 0);
    assertThat(queries.value("SELECT count(*) FROM field_event WHERE block_id=?", Long.class, blockId))
      .isEqualTo(didPlant ? 1 : 0);
    assertThat(lot.required("quantityConsumed").asInt()).isEqualTo(didPlant ? 78 : 0);
    assertThat(lot.required("quantityAvailable").asInt()).isEqualTo(didPlant ? 922 : 1000);
    assertThat(lot.required("quantityReserved").asInt()).isZero();
    assertThat(readAssignedTask(farmOwner, taskId).required("status").asText()).isEqualTo("blocked");
    write(plan + "/executions", execution(SECOND_DAY, "0.25", 75, 0, UUID.randomUUID()))
      .andExpect(status().isConflict());
  }

  @Test
  void taskWriteFailureRollsBackWorkdayAndClosureWithoutConsumingTheRetry() throws Exception {
    String plan = approvePlan(300);
    long taskId = generateTask(plan);
    // Only this fixture's task fails when the transaction tries to advance its BIGINT version.
    queries.execute("UPDATE farm_task SET version=? WHERE id=?", Long.MAX_VALUE, taskId);
    var before = overview();
    var workday = execution(SECOND_DAY, "0.25", 75, 3, UUID.randomUUID());
    assertThatThrownBy(() -> write(plan + "/executions", workday)).hasRootCauseInstanceOf(SQLException.class);
    assertThat(overview()).isEqualTo(before);
    assertThat(queries.value("SELECT count(*) FROM field_event WHERE block_id=?", Long.class, blockId)).isZero();

    String stages = "planting/cycles/" + cycleId + "/stages";
    var closure = Map.of("stage", "CLOSED", "observedOn", SECOND_DAY);
    assertThatThrownBy(() -> write(stages, closure)).hasRootCauseInstanceOf(SQLException.class);
    assertThat(overview()).isEqualTo(before);
    assertThat(readAssignedTask(farmOwner, taskId).required("status").asText()).isEqualTo("pending");
    queries.execute("UPDATE farm_task SET version=0 WHERE id=?", taskId);
    save(plan + "/executions", workday, 201);
    save(stages, closure, 201);
    var persisted = overview();
    assertThat(persisted.required("executions").size()).isOne();
    assertThat(persisted.required("cycles").required(0).required("stageHistory").size()).isOne();
    assertThat(persisted.required("materialLots").required(0).required("quantityConsumed").asInt()).isEqualTo(78);
  }

  @Test
  void closeBlocksUnfinishedTasksAndAllowsOnlyExistingTaskAndReviewOfRecordedWork() throws Exception {
    String noTask = approvePlan(100);
    String pending = approvePlan(100);
    long pendingId = generateTask(pending);
    long blockedId = generateTask(approvePlan(100));
    long legacyReviewId = generateTask(approvePlan(100));
    String planted = approvePlan(100);
    long reviewId = generateTask(planted);
    queries.execute("UPDATE farm_task SET status='blocked', notes='Faltan insumos' WHERE id=?", blockedId);
    queries.execute("UPDATE farm_task SET status='review', notes='Revisión anterior' WHERE id=?", legacyReviewId);
    updateTask(readAssignedTask(farmOwner, legacyReviewId), "completed").andExpect(status().isConflict());
    save(planted + "/executions", execution(FIRST_DAY, "1", 100, 0, UUID.randomUUID()), 201);
    updateTask(readAssignedTask(farmOwner, reviewId), "review").andExpect(status().isOk());
    var previousReview = readAssignedTask(farmOwner, reviewId);

    var supervisor = addMember("Responsable de cierre", "SUPERVISOR");
    saveAs(supervisor, "planting/cycles/" + cycleId + "/stages",
      Map.of("stage", "CLOSED", "observedOn", SECOND_DAY), 201);
    write(noTask + "/task", Map.of()).andExpect(status().isConflict());
    assertThat(generateTask(pending)).isEqualTo(pendingId);
    for (long taskId : List.of(pendingId, blockedId, legacyReviewId)) {
      var task = readAssignedTask(farmOwner, taskId);
      assertThat(task.required("status").asText()).isEqualTo("blocked");
      updateTask(task, "progress").andExpect(status().isConflict());
    }
    assertThat(readAssignedTask(farmOwner, pendingId).required("notes").asText())
      .isEqualTo("Siembra bloqueada por cierre del ciclo.");
    assertThat(readAssignedTask(farmOwner, blockedId).required("notes").asText()).contains("Faltan insumos");
    assertThat(readAssignedTask(farmOwner, legacyReviewId).required("notes").asText()).contains("Revisión anterior");
    var review = readAssignedTask(farmOwner, reviewId);
    assertThat(review.required("status").asText()).isEqualTo("review");
    assertThat(review.required("notes")).isEqualTo(previousReview.required("notes"));
    assertThat(readAssignedTask(supervisor, reviewId)).isEqualTo(review);
    assertThat(review.required("version").asLong()).isGreaterThan(previousReview.required("version").asLong());
    updateTask(previousReview, "completed").andExpect(status().isConflict());
    assertThat(review.required("plantingClosed").asBoolean()).isTrue();
    assertThat(review.required("plantingHasExecution").asBoolean()).isTrue();
    updateTask(review, "progress").andExpect(status().isConflict());
    updateTask(review, "completed").andExpect(status().isOk());
    assertThat(readAssignedTask(farmOwner, reviewId).required("status").asText()).isEqualTo("completed");
    assertThat(queries.value("SELECT count(*) FROM farm_task WHERE farm_id=?", Long.class, farmId)).isEqualTo(4);
  }

  @Test
  void planTaskRefusesReviewWithoutExecutionAndCanStillRecordWork() throws Exception {
    String plan = approvePlan(100);
    long taskId = generateTask(plan);
    updateTask(readAssignedTask(farmOwner, taskId), "progress").andExpect(status().isOk());
    var task = readAssignedTask(farmOwner, taskId);
    updateTask(task, "review").andExpect(status().isConflict());
    assertThat(readAssignedTask(farmOwner, taskId)).isEqualTo(task);
    save(plan + "/executions", execution(FIRST_DAY, "1", 100, 0, UUID.randomUUID()), 201);
    updateTask(readAssignedTask(farmOwner, taskId), "review").andExpect(status().isOk());
    updateTask(readAssignedTask(farmOwner, taskId), "completed").andExpect(status().isOk());
  }

  @Test
  void concurrentApprovalsReserveOnlyOnePlanWhenBothExceedSharedAvailability() throws Exception {
    long firstPlan = createDraft(cycleId, 700);
    long secondCycleId = createHistoricalCycle("CICLO-SUR");
    long secondPlan = createDraft(secondCycleId, 700);
    var responses = submitConcurrently("planting/plans/" + firstPlan + "/approve", APPROVAL,
      "planting/plans/" + secondPlan + "/approve", APPROVAL);
    assertThat(responses).extracting(MockHttpServletResponse::getStatus).containsExactlyInAnyOrder(200, 409);
    var persisted = overview();
    var lot = persisted.required("materialLots").required(0);
    assertThat(lot.required("quantityReserved").decimalValue()).isEqualByComparingTo("700");
    assertThat(lot.required("quantityAvailable").decimalValue()).isEqualByComparingTo("300");
    assertThat(persisted.required("plans")).extracting(plan -> plan.required("status").asText())
      .containsExactlyInAnyOrder("APPROVED", "DRAFT");
  }

  @Test
  void simultaneousWorkdaysOfTwoPlansNeverConsumeMoreThanTheSharedLot() throws Exception {
    String first = approvePlan(500);
    generateTask(first);
    long southCycle = createHistoricalCycle("CICLO-SUR");
    String second = "planting/plans/" + createDraft(southCycle, 400);
    save(second + "/approve", APPROVAL, 200);
    generateTask(second);
    // Each workday fits alone by taking the 100 free plants. Together they need 1,100 of 1,000.
    var responses = submitConcurrently(
      first + "/executions", execution(FIRST_DAY, "1", 500, 80, UUID.randomUUID()),
      second + "/executions", execution(FIRST_DAY, "1", 400, 80, UUID.randomUUID()));
    assertThat(responses).extracting(MockHttpServletResponse::getStatus).containsExactlyInAnyOrder(201, 409);
    var current = overview();
    var lot = current.required("materialLots").required(0);
    assertThat(current.required("executions").size()).isOne();
    assertThat(lot.required("quantityRemaining").asInt()).isEqualTo(responses.get(0).getStatus() == 201 ? 420 : 520);
    assertThat(lot.required("quantityReserved").asInt()).isEqualTo(responses.get(0).getStatus() == 201 ? 400 : 500);
    assertThat(lot.required("quantityAvailable").asInt()).isEqualTo(20);
  }

  @Test
  void simultaneousDistinctWorkdaysOfOnePlanStayWithinItsTarget() throws Exception {
    String plan = approvePlan(500);
    generateTask(plan);
    var responses = submitConcurrently(
      plan + "/executions", execution(FIRST_DAY, "0.5", 300, 0, UUID.randomUUID()),
      plan + "/executions", execution(SECOND_DAY, "0.5", 300, 0, UUID.randomUUID()));
    assertThat(responses).extracting(MockHttpServletResponse::getStatus).containsExactlyInAnyOrder(201, 400);
    var lot = overview().required("materialLots").required(0);
    assertThat(lot.required("quantityConsumed").asInt()).isEqualTo(300);
    assertThat(lot.required("quantityReserved").asInt()).isEqualTo(200);
    assertThat(lot.required("quantityAvailable").asInt()).isEqualTo(500);
  }

  @Test
  void simultaneousPlanApprovalAndResowingShareTheFreeBalance() throws Exception {
    long rowId = createRow(blockId, "S-9");
    long checkId = save("planting/cycles/" + cycleId + "/establishment-checks", mortalityCheck(rowId), 201)
      .required("id").asLong();
    long southCycle = createHistoricalCycle("CICLO-SUR");
    long planId = createDraft(southCycle, 996);
    var responses = submitConcurrently("planting/plans/" + planId + "/approve", APPROVAL,
      "planting/establishment-checks/" + checkId + "/resowings", schedule(responsibleId, 8));
    boolean isPlanApproved = responses.get(0).getStatus() == 200;
    assertThat(responses.get(0).getStatus()).isIn(200, 409);
    assertThat(responses.get(1).getStatus()).isEqualTo(isPlanApproved ? 409 : 201);
    var current = overview();
    assertThat(current.required("materialLots").required(0).required("quantityReserved").asInt())
      .isEqualTo(isPlanApproved ? 996 : 8);
    assertThat(current.required("resowings").size()).isEqualTo(isPlanApproved ? 0 : 1);
  }

  @Test
  void closingWhileGeneratingATaskNeverLeavesItOpen() throws Exception {
    String plan = approvePlan(200);
    var responses = submitConcurrently("planting/cycles/" + cycleId + "/stages",
      Map.of("stage", "CLOSED", "observedOn", SECOND_DAY), plan + "/task", Map.of());
    assertThat(responses.get(0).getStatus()).isEqualTo(201);
    assertThat(responses.get(1).getStatus()).isIn(200, 409);
    assertThat(queries.values("SELECT status FROM farm_task WHERE farm_id=?", String.class, farmId))
      .hasSize(responses.get(1).getStatus() == 200 ? 1 : 0).allMatch("blocked"::equals);
  }

  @Test
  void closingBeforeAFuturePlannedWindowTakesEffectAndStopsItsOpenWork() throws Exception {
    var today = FarmBusinessDate.today();
    long futureCycle = save("planting/cycles", Map.of("blockId", blockId, "code", "FUTURO", "crop", "Plátano",
      "variety", "Hartón", "plannedPlantingFrom", today.plusDays(30), "plannedPlantingTo", today.plusDays(40)), 201)
      .required("id").asLong();
    String assessment = "planting/cycles/" + futureCycle + "/site-assessment";
    save(assessment, Map.of("previousUse", "Barbecho", "drainage", "Bueno", "floodingRisk", "Bajo"), 201);
    save(assessment + "/approve", APPROVAL, 200);
    String plan = "planting/plans/" + createDraft(futureCycle, 200);
    save(plan + "/approve", APPROVAL, 200);
    long taskId = generateTask(plan);

    String stages = "planting/cycles/" + futureCycle + "/stages";
    var observed = save(stages, Map.of("stage", "ESTABLISHMENT", "observedOn", today), 201);
    assertThat(observed.required("currentStage").asText()).isEqualTo("ESTABLISHMENT");
    var closed = save(stages, Map.of("stage", "CLOSED", "observedOn", today), 201);
    assertThat(closed.required("status").asText()).isEqualTo("CLOSED");
    assertThat(closed.required("closedOn").asText()).isEqualTo(today.toString());
    assertThat(overview().required("materialLots").required(0).required("quantityReserved").asInt()).isZero();
    assertThat(readAssignedTask(farmOwner, taskId).required("status").asText()).isEqualTo("blocked");
  }

  @Test
  void createCycleRejectsAHarvestExpectedBeforeThePlantingWindow() throws Exception {
    var today = FarmBusinessDate.today();
    var request = new java.util.HashMap<String, Object>(Map.of("blockId", blockId, "code", "COSECHA", "crop", "Plátano",
      "plannedPlantingFrom", today.plusDays(10), "plannedPlantingTo", today.plusDays(20),
      "expectedHarvestOn", today.plusDays(9)));
    write("planting/cycles", request).andExpect(status().isBadRequest());
    request.put("expectedHarvestOn", today.plusDays(10));
    save("planting/cycles", request, 201);
  }

  @Test
  void establishmentCheckRejectsADateBeforeTheFirstWorkday() throws Exception {
    String plan = approvePlan(200);
    generateTask(plan);
    save(plan + "/executions", execution(FIRST_DAY, "1", 100, 0, UUID.randomUUID()), 201);
    String checks = "planting/cycles/" + cycleId + "/establishment-checks";
    var control = new java.util.HashMap<String, Object>(Map.of("checkedOn", FIRST_DAY.minusDays(1),
      "plantsChecked", 10, "survivingPlants", 9, "deadPlants", 1, "replacedPlants", 0));
    write(checks, control).andExpect(status().isBadRequest());
    control.put("checkedOn", FIRST_DAY);
    save(checks, control, 201);
  }

  @Test
  void executionOutsideThePlanWindowIsRejected() throws Exception {
    String plan = approvePlan(200);
    generateTask(plan);
    for (var workday : List.of(FIRST_DAY.minusDays(1), SECOND_DAY.plusDays(1))) {
      write(plan + "/executions", execution(workday, "0.5", 50, 0, UUID.randomUUID())).andExpect(status().isBadRequest());
    }
    assertThat(overview().required("executions")).isEmpty();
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
    updateTask(task, "review").andExpect(status().isConflict());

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
    updateTask(taskForReview, "completed").andExpect(status().isConflict());
    writeAs(worker, resowingPath + "/verification", verification).andExpect(status().isForbidden());
    write(resowingPath + "/verification", Map.of("verifiedOn", VERIFICATION_DAY, "establishedPlants", 8))
      .andExpect(status().isBadRequest());
    write(resowingPath + "/verification", Map.of("verifiedOn", CHECK_DAY, "establishedPlants", 2))
      .andExpect(status().isBadRequest());
    saveAs(fieldAgronomist, "planting/cycles/" + cycleId + "/stages",
      Map.of("stage", "CLOSED", "observedOn", RESOWING_DAY), 201);
    var closed = overview();
    assertThat(closed.required("cycles").required(0).required("status").asText()).isEqualTo("CLOSED");
    assertThat(closed.required("resowings").required(0).required("status").asText()).isEqualTo("EXECUTED");
    saveAs(fieldAgronomist, resowingPath + "/verification", verification, 200);
    saveAs(fieldAgronomist, resowingPath + "/verification", verification, 200);
    write(resowingPath + "/verification", Map.of("verifiedOn", VERIFICATION_DAY, "establishedPlants", 5))
      .andExpect(status().isConflict());

    var persisted = overview();
    assertThat(persisted.required("materialLots")).isEqualTo(closed.required("materialLots"));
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
  void closeCancelsScheduledResowingWithoutConsumingIncompatibleMaterialOrLosingTaskNotes() throws Exception {
    long rowId = createRow(blockId, "S-2");
    long checkId = save("planting/cycles/" + cycleId + "/establishment-checks", mortalityCheck(rowId), 201)
      .required("id").asLong();
    String schedulePath = "planting/establishment-checks/" + checkId + "/resowings";
    var schedule = schedule(responsibleId, 8);
    var scheduled = save(schedulePath, schedule, 201);
    long taskId = scheduled.required("taskId").asLong();
    queries.execute("UPDATE farm_task SET notes='Preparar herramientas' WHERE id=?", taskId);
    queries.execute("UPDATE planting_material_lot SET variety='Dominico' WHERE id=?", lotId);
    String executionPath = "planting/resowings/" + scheduled.required("id").asLong() + "/execution";
    var workday = Map.of("executedOn", RESOWING_DAY, "replantedPlants", 8);
    write(executionPath, workday).andExpect(status().isConflict());
    assertThat(overview().required("materialLots").required(0).required("quantityReserved").asInt()).isEqualTo(8);

    save("planting/cycles/" + cycleId + "/stages", Map.of("stage", "CLOSED", "observedOn", CHECK_DAY), 201);
    var replay = save(schedulePath, schedule, 201);
    assertThat(replay.required("id")).isEqualTo(scheduled.required("id"));
    assertThat(replay.required("status").asText()).isEqualTo("CANCELED");
    write(executionPath, workday).andExpect(status().isConflict());
    var task = readAssignedTask(farmOwner, taskId);
    assertThat(task.required("status").asText()).isEqualTo("blocked");
    assertThat(task.required("notes").asText()).contains("Preparar herramientas");
    updateTask(task, "progress").andExpect(status().isConflict());
    var lot = overview().required("materialLots").required(0);
    assertThat(lot.required("quantityReserved").asInt()).isZero();
    assertThat(lot.required("quantityAvailable").asInt()).isEqualTo(1000);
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

  @Test
  void createdPlanAssessmentAndCheckReturnTheirStoredColumns() throws Exception {
    String planBody = body(write("planting/plans", draftRequest(cycleId, 100)).andExpect(status().isCreated()));
    var plan = json.readTree(planBody);
    assertThat(fieldNames(plan)).containsExactly("id", "cycle_id", "material_lot_id", "planned_area_ha",
      "planting_system", "row_spacing_m", "plant_spacing_m", "target_density_ha", "target_plants", "window_from",
      "window_to", "responsible_id", "technical_basis", "status", "version", "task_id", "created_by", "approved_by",
      "approved_at", "decision_reason", "canceled_by", "canceled_at", "created_at", "reserved_plants");
    assertThat(planBody).contains("\"planned_area_ha\":1.000000", "\"row_spacing_m\":4.0000");
    assertThat(plan.required("window_from").asText()).isEqualTo(FIRST_DAY.toString());
    assertThat(plan.required("status").asText()).isEqualTo("DRAFT");
    assertThat(plan.required("reserved_plants").asLong()).isZero();
    assertThat(plan.required("created_at").isNull()).isFalse();

    var canceled = save("planting/plans/" + plan.required("id").asLong() + "/cancel", APPROVAL, 200);
    assertThat(canceled.required("status").asText()).isEqualTo("CANCELED");
    assertThat(canceled.required("version").asLong()).isOne();
    assertThat(canceled.required("canceled_by").asLong()).isEqualTo(responsibleId);
    assertThat(canceled.required("canceled_at").isNull()).isFalse();

    String lotBody = body(write("planting/material-lots", materialRequest()).andExpect(status().isCreated()));
    assertThat(lotBody).contains("\"quantityReceived\":50.000", "\"quantityRemaining\":0,");

    long rowId = createRow(blockId, "C-1");
    var check = save("planting/cycles/" + cycleId + "/establishment-checks", mortalityCheck(rowId), 201);
    assertThat(fieldNames(check)).containsExactly("id", "cycle_id", "checked_on", "plants_checked",
      "surviving_plants", "dead_plants", "replaced_plants", "uniformity", "causes", "notes", "created_by",
      "created_at", "row_id", "rowId");
    assertThat(check.required("rowId").asLong()).isEqualTo(rowId);
    save("planting/cycles/" + cycleId + "/stages", Map.of("stage", "VEGETATIVE", "observedOn", FIRST_DAY), 201);

    String overviewBody = body(mvc.perform(get("/api/v1/planting").param("farmId", String.valueOf(farmId))
      .with(authentication(principal(farmOwner)))).andExpect(status().isOk()));
    assertThat(overviewBody).contains("\"plannedAreaHa\":0,", "\"executedAreaHa\":0,");
    var cycle = json.readTree(overviewBody).required("cycles").required(0);
    assertThat(fieldNames(cycle.required("siteAssessment"))).containsExactly("id", "cycle_id", "previous_use",
      "neighboring_uses", "soil_analysis_id", "slope", "drainage", "flooding_risk", "wind_risk",
      "contamination_risk", "phytosanitary_risk", "environmental_restrictions", "evidence_notes", "status",
      "version", "created_by", "approved_by", "approved_at", "decision_reason", "created_at");
    assertThat(fieldNames(cycle.required("plans").required(0))).containsExactly("id", "materiallotid",
      "plannedareaha", "plantingsystem", "targetdensityha", "targetplants", "windowfrom", "windowto",
      "responsibleid", "status", "taskid", "version");
    assertThat(fieldNames(cycle.required("stageHistory").required(0)))
      .containsExactly("id", "stage", "observedon", "notes", "createdby");
  }

  @Test
  void siteAssessmentAcceptsOnlySoilAnalysesOfTheCycleBlockAndCanBeRejected() throws Exception {
    long otherBlockId = queries.insert("""
      INSERT INTO block(field_id,code,geom) SELECT field_id, 'OESTE', geom FROM block WHERE id=?
      """, blockId);
    long foreignAnalysis = queries.insert("""
      INSERT INTO soil_analysis(block_id,sampled_on,details,created_by) VALUES (?, ?, 'pH 5.8', ?)
      """, otherBlockId, FIRST_DAY, responsibleId);
    long ownAnalysis = queries.insert("""
      INSERT INTO soil_analysis(block_id,sampled_on,details,created_by) VALUES (?, ?, 'pH 6.1', ?)
      """, blockId, FIRST_DAY, responsibleId);
    long draftCycle = queries.insert("""
      INSERT INTO crop_cycle(block_id,code,crop,variety,planned_planting_from,planned_planting_to,created_by)
      VALUES (?, 'CICLO-SUELO', 'Plátano', 'Hartón', ?, ?, ?)
      """, blockId, FIRST_DAY, SECOND_DAY, responsibleId);
    String assessmentPath = "planting/cycles/" + draftCycle + "/site-assessment";
    var assessment = new java.util.HashMap<String, Object>(Map.of("previousUse", "Pasto", "drainage", "Regular",
      "floodingRisk", "Medio"));

    assessment.put("soilAnalysisId", foreignAnalysis);
    write(assessmentPath, assessment).andExpect(status().isBadRequest());
    assessment.put("soilAnalysisId", ownAnalysis);
    var created = save(assessmentPath, assessment, 201);
    write(assessmentPath, assessment).andExpect(status().isConflict());

    assertThat(created.required("soil_analysis_id").asLong()).isEqualTo(ownAnalysis);
    assertThat(created.required("status").asText()).isEqualTo("DRAFT");
    var rejected = save(assessmentPath + "/reject", APPROVAL, 200);
    assertThat(rejected.required("siteAssessment").required("status").asText()).isEqualTo("REJECTED");
    assertThat(rejected.required("siteAssessment").required("version").asLong()).isOne();
    write(assessmentPath + "/approve", APPROVAL).andExpect(status().isConflict());
    write("planting/plans", draftRequest(draftCycle, 100)).andExpect(status().isBadRequest());
  }

  @Test
  void createCycleFollowsTheBlockRowAndTheActiveRegionalCalendar() throws Exception {
    queries.execute("UPDATE farm SET region='Magdalena' WHERE id=?", farmId);
    long cropId = createCrop("PLATANO-CAL");
    var today = FarmBusinessDate.today();
    var offSeason = today.plusMonths(6);
    var rule = new java.util.HashMap<String, Object>(Map.of("farmId", farmId, "region", " Magdalena ",
      "cropId", cropId, "seasonName", "Lluvias", "windowFromMonth", offSeason.getMonthValue(), "windowFromDay", 1,
      "windowToMonth", offSeason.getMonthValue(), "windowToDay", 28, "perennial", false, "preparationLeadDays", 15));
    var created = save("planting-calendars", rule, 201);
    long ruleId = created.required("id").asLong();
    assertThat(created.required("region").asText()).isEqualTo("Magdalena");
    assertThat(created.required("crop").asText()).isEqualTo("Plátano");
    write("planting-calendars", rule.clone()).andExpect(status().isConflict());

    var cycle = new java.util.HashMap<String, Object>(Map.of("blockId", blockId, "cropId", cropId, "code", " NUEVO ",
      "crop", "Plátano", "plannedPlantingFrom", today, "plannedPlantingTo", today));
    write("planting/cycles", cycle).andExpect(status().isBadRequest());

    rule.putAll(Map.of("windowFromMonth", 1, "windowToMonth", 12, "windowToDay", 31));
    mvc.perform(put("/api/v1/planting-calendars/" + ruleId).with(authentication(principal(farmOwner))).with(csrf())
        .contentType("application/json").content(json.writeValueAsBytes(rule)))
      .andExpect(status().isOk());
    var rules = mvc.perform(get("/api/v1/planting-calendars").param("farmId", String.valueOf(farmId))
        .with(authentication(principal(farmOwner))))
      .andExpect(status().isOk()).andReturn().getResponse();
    var listed = json.readTree(rules.getContentAsByteArray()).required(0);
    assertThat(listed.required("windowToMonth").asInt()).isEqualTo(12);
    assertThat(listed.required("active").asBoolean()).isTrue();

    long otherBlockId = queries.insert("""
      INSERT INTO block(field_id,code,geom) SELECT field_id, 'ESTE', geom FROM block WHERE id=?
      """, blockId);
    cycle.put("rowId", createRow(otherBlockId, "E-1"));
    write("planting/cycles", cycle).andExpect(status().isBadRequest());
    long rowId = createRow(blockId, "N-1");
    cycle.put("rowId", rowId);
    var planned = save("planting/cycles", cycle, 201);
    assertThat(planned.required("code").asText()).isEqualTo("NUEVO");
    assertThat(planned.required("cropId").asLong()).isEqualTo(cropId);
    assertThat(planned.required("rowId").asLong()).isEqualTo(rowId);
    assertThat(planned.required("status").asText()).isEqualTo("DRAFT");
    assertThat(planned.required("stageHistory").required(0).required("observedon").asText()).isEqualTo(today.toString());

    mvc.perform(delete("/api/v1/planting-calendars/" + ruleId).with(authentication(principal(farmOwner))).with(csrf()))
      .andExpect(status().isNoContent());
    var deactivated = mvc.perform(get("/api/v1/planting-calendars").param("farmId", String.valueOf(farmId))
        .with(authentication(principal(farmOwner))))
      .andExpect(status().isOk()).andReturn().getResponse();
    assertThat(json.readTree(deactivated.getContentAsByteArray()).required(0).required("active").asBoolean()).isFalse();
  }

  @Test
  void cycleTimelineGathersDecisionsAndFieldWorkNewestFirstWithItsAuthors() throws Exception {
    var agronomist = addMember("Agrónoma del historial", "AGRONOMIST");
    var worker = addMember("Operario del historial", "WORKER");
    String canceled = "planting/plans/" + createDraft(cycleId, 100);
    save(canceled + "/cancel", Map.of("version", 0, "reason", "Se ajusta la densidad"), 200);
    String plan = "planting/plans/" + createDraft(cycleId, 300);
    saveAs(agronomist, plan + "/approve", APPROVAL, 200);
    generateTask(plan);
    save(plan + "/executions", execution(FIRST_DAY, "0.25", 75, 3, UUID.randomUUID()), 201);
    long rowId = createRow(blockId, "H-1");
    long checkId = save("planting/cycles/" + cycleId + "/establishment-checks", mortalityCheck(rowId), 201)
      .required("id").asLong();
    long resowingId = save("planting/establishment-checks/" + checkId + "/resowings", schedule(responsibleId, 8), 201)
      .required("id").asLong();
    save("planting/resowings/" + resowingId + "/execution", Map.of("executedOn", RESOWING_DAY, "replantedPlants", 7), 200);
    save("planting/resowings/" + resowingId + "/verification",
      Map.of("verifiedOn", VERIFICATION_DAY, "establishedPlants", 6), 200);
    save("planting/cycles/" + cycleId + "/stages",
      Map.of("stage", "CLOSED", "observedOn", VERIFICATION_DAY, "notes", "Renovación terminada"), 201);

    // The database and the application stamp these records, so give each step its own hour.
    stampHour(1, "UPDATE crop_cycle SET created_at=? WHERE id=?", cycleId);
    stampHour(2, "UPDATE crop_cycle_site_assessment SET created_at=? WHERE cycle_id=?", cycleId);
    stampHour(3, "UPDATE crop_cycle_site_assessment SET approved_at=? WHERE cycle_id=?", cycleId);
    stampHour(4, "UPDATE planting_material_lot SET created_at=? WHERE id=?", lotId);
    stampHour(5, "UPDATE planting_material_lot SET decided_at=? WHERE id=?", lotId);
    stampHour(6, "UPDATE planting_plan SET created_at=? WHERE status='CANCELED' AND cycle_id=?", cycleId);
    stampHour(7, "UPDATE planting_plan SET canceled_at=? WHERE status='CANCELED' AND cycle_id=?", cycleId);
    stampHour(8, "UPDATE planting_plan SET created_at=? WHERE status='APPROVED' AND cycle_id=?", cycleId);
    stampHour(9, "UPDATE planting_plan SET approved_at=? WHERE status='APPROVED' AND cycle_id=?", cycleId);
    stampHour(10, "UPDATE farm_task SET created_at=? WHERE title LIKE 'Siembra %' AND farm_id=?", farmId);

    var timeline = readTimeline(worker, cycleId);
    assertThat(timeline).extracting(entry -> entry.required("type").asText()).containsExactly("STAGE_OBSERVED",
      "RESOWING_VERIFIED", "RESOWING_EXECUTED", "RESOWING_SCHEDULED", "ESTABLISHMENT_CHECKED", "PLANTING_EXECUTED",
      "TASK_CREATED", "PLAN_APPROVED", "PLAN_CREATED", "PLAN_CANCELED", "PLAN_CREATED",
      "MATERIAL_ACCEPTED", "MATERIAL_RECEIVED", "SITE_APPROVED", "SITE_ASSESSED", "CYCLE_CREATED");
    var closure = timeline.required(0);
    assertThat(closure.required("stage").asText()).isEqualTo("CLOSED");
    assertThat(closure.required("occurredOn").asText()).isEqualTo(VERIFICATION_DAY.toString());
    assertThat(closure.required("notes").asText()).isEqualTo("Renovación terminada");
    var verification = timeline.required(1);
    assertThat(verification.required("recordedAt").isNull()).isTrue();
    assertThat(verification.required("occurredOn").asText()).isEqualTo(VERIFICATION_DAY.toString());
    assertThat(timeline.required(5).required("detail").asText()).contains("0,25 ha", "Sembradas: 75", "Rechazadas: 3");
    var approval = timeline.required(7);
    assertThat(approval.required("actorName").asText()).isEqualTo("Agrónoma del historial");
    assertThat(approval.required("notes").asText()).isEqualTo("Revisión de campo aprobada");
    assertThat(approval.required("recordedAt").isNull()).isFalse();
    assertThat(timeline.required(8).required("detail").asText()).contains("300 plantas", "01/08/2024 a 02/08/2024");
    assertThat(timeline.required(9).required("notes").asText()).isEqualTo("Se ajusta la densidad");
  }

  @Test
  void cycleTimelineOmitsTheDuplicatedCreationStageAndIsPrivateToTheFarm() throws Exception {
    var today = FarmBusinessDate.today();
    long newCycle = save("planting/cycles", Map.of("blockId", blockId, "code", "HISTORIAL", "crop", "Plátano",
      "plannedPlantingFrom", today, "plannedPlantingTo", today), 201).required("id").asLong();
    assertThat(readTimeline(farmOwner, newCycle)).extracting(entry -> entry.required("type").asText())
      .containsExactly("CYCLE_CREATED");
    var outsider = users.register(new AuthDtos.RegisterRequest("Persona externa", UUID.randomUUID() + "@example.com",
      "test-password-123"));
    mvc.perform(get("/api/v1/planting/cycles/" + newCycle + "/timeline").with(authentication(principal(outsider))))
      .andExpect(status().isForbidden());
    mvc.perform(get("/api/v1/planting/cycles/" + Long.MAX_VALUE + "/timeline").with(authentication(principal(farmOwner))))
      .andExpect(status().isNotFound());
  }

  @Test
  void preparationTaskTakesItsDateFromTheCalendarAndIsCreatedOnce() throws Exception {
    long cropId = prepareCalendarCycle(30);
    long ruleId = createCalendarRule(cropId, "Continua", 15);
    long secondRule = createCalendarRule(cropId, "Renovación", 20);
    createCalendarRule(cropId, "Sin preparación", 0);
    String path = "planting/cycles/" + cycleId + "/preparation-task";
    var worker = addMember("Operario de preparación", "WORKER");
    var options = readPreparation(worker);
    assertThat(options.required("task").isNull()).isTrue();
    assertThat(options.required("options")).extracting(option -> option.required("seasonName").asText())
      .containsExactly("Continua", "Renovación");
    var request = Map.of("calendarId", ruleId, "responsibleId", worker.id());
    writeAs(worker, path, request).andExpect(status().isForbidden());

    var responses = submitConcurrently(path, request, path, request);
    assertThat(responses).extracting(MockHttpServletResponse::getStatus).containsExactly(201, 201);
    var created = json.readTree(responses.get(0).getContentAsByteArray());
    assertThat(json.readTree(responses.get(1).getContentAsByteArray())).isEqualTo(created);
    assertThat(queries.value("SELECT count(*) FROM farm_task WHERE farm_id=?", Long.class, farmId)).isOne();
    var task = readAssignedTask(worker, created.required("taskId").asLong());
    assertThat(task.required("date").asText()).isEqualTo(FarmBusinessDate.today().plusDays(15).toString());
    assertThat(task.required("blockId").asLong()).isEqualTo(blockId);
    assertThat(task.required("instructions").asText()).contains("Continua", "15 días");
    // The cycle owns this task and allows only one, so canceling it alone could not be repaired.
    write("tasks/" + task.required("id").asText() + "/cancel",
      Map.of("reason", "No aplica", "version", task.required("version").asLong())).andExpect(status().isConflict());
    write(path, Map.of("calendarId", secondRule, "responsibleId", worker.id())).andExpect(status().isConflict());
    write(path, Map.of("calendarId", ruleId, "responsibleId", responsibleId)).andExpect(status().isConflict());

    // The task keeps the rule it came from when the calendar changes.
    queries.execute("UPDATE planting_calendar SET preparation_lead_days=40, active=false WHERE id=?", ruleId);
    assertThat(save(path, request, 201)).isEqualTo(created);
    assertThat(readPreparation(worker).required("task").required("preparationLeadDays").asInt()).isEqualTo(15);
    assertThat(readTimeline(worker, cycleId)).extracting(entry -> entry.required("type").asText()).contains("TASK_CREATED");
    assertThat(readAssignedTask(worker, created.required("taskId").asLong()).has("plantingHasExecution")).isFalse();
  }

  @Test
  void preparationTaskRejectsRulesThatDoNotApplyAndCyclesAlreadyPlantedOrClosed() throws Exception {
    long cropId = prepareCalendarCycle(30);
    long withoutLead = createCalendarRule(cropId, "Sin preparación", 0);
    long otherCrop = createCalendarRule(createCrop("OTRO-CULTIVO"), "Otro cultivo", 10);
    long ruleId = createCalendarRule(cropId, "Continua", 15);
    String path = "planting/cycles/" + cycleId + "/preparation-task";
    for (long invalid : List.of(withoutLead, otherCrop, Long.MAX_VALUE)) {
      write(path, Map.of("calendarId", invalid, "responsibleId", responsibleId)).andExpect(status().isBadRequest());
    }
    write(path, Map.of("calendarId", ruleId)).andExpect(status().isBadRequest());
    var outsider = users.register(new AuthDtos.RegisterRequest("Persona externa", UUID.randomUUID() + "@example.com",
      "test-password-123"));
    var request = Map.of("calendarId", ruleId, "responsibleId", responsibleId);
    write(path, Map.of("calendarId", ruleId, "responsibleId", outsider.id())).andExpect(status().isBadRequest());
    writeAs(outsider, path, request).andExpect(status().isForbidden());
    queries.execute("UPDATE crop_cycle SET planted_on=? WHERE id=?", FIRST_DAY, cycleId);
    write(path, request).andExpect(status().isConflict());
    queries.execute("UPDATE crop_cycle SET planted_on=NULL, status='CANCELED' WHERE id=?", cycleId);
    write(path, request).andExpect(status().isConflict());
    assertThat(queries.value("SELECT count(*) FROM farm_task WHERE farm_id=?", Long.class, farmId)).isZero();
  }

  @Test
  void closingBlocksUnfinishedPreparationAndKeepsReviewedWorkApprovable() throws Exception {
    long cropId = prepareCalendarCycle(30);
    long ruleId = createCalendarRule(cropId, "Continua", 15);
    long taskId = save("planting/cycles/" + cycleId + "/preparation-task",
      Map.of("calendarId", ruleId, "responsibleId", responsibleId), 201).required("taskId").asLong();
    String stages = "planting/cycles/" + cycleId + "/stages";
    save(stages, Map.of("stage", "CLOSED", "observedOn", FarmBusinessDate.today()), 201);
    var blocked = readAssignedTask(farmOwner, taskId);
    assertThat(blocked.required("status").asText()).isEqualTo("blocked");
    assertThat(blocked.required("notes").asText()).isEqualTo("Preparación bloqueada por cierre del ciclo.");
    updateTask(blocked, "progress").andExpect(status().isConflict());

    cycleId = createHistoricalCycle("CICLO-REVISION");
    queries.execute("UPDATE crop_cycle SET crop_catalog_id=? WHERE id=?", cropId, cycleId);
    long reviewId = save("planting/cycles/" + cycleId + "/preparation-task",
      Map.of("calendarId", ruleId, "responsibleId", responsibleId), 201).required("taskId").asLong();
    updateTask(readAssignedTask(farmOwner, reviewId), "progress").andExpect(status().isOk());
    updateTask(readAssignedTask(farmOwner, reviewId), "review").andExpect(status().isOk());
    save("planting/cycles/" + cycleId + "/stages", Map.of("stage", "CLOSED", "observedOn", SECOND_DAY), 201);
    var review = readAssignedTask(farmOwner, reviewId);
    assertThat(review.required("status").asText()).isEqualTo("review");
    updateTask(review, "progress").andExpect(status().isConflict());
    updateTask(review, "completed").andExpect(status().isOk());
  }

  private long prepareCalendarCycle(int daysUntilPlanting) throws Exception {
    long cropId = createCrop("PLATANO-PREP");
    var plantingStart = FarmBusinessDate.today().plusDays(daysUntilPlanting);
    queries.execute("UPDATE farm SET region='Magdalena' WHERE id=?", farmId);
    queries.execute("UPDATE crop_cycle SET crop_catalog_id=?, planned_planting_from=?, planned_planting_to=? WHERE id=?",
      cropId, plantingStart, plantingStart.plusDays(5), cycleId);
    return cropId;
  }

  private long createCalendarRule(long cropId, String seasonName, int leadDays) throws Exception {
    return save("planting-calendars", Map.of("farmId", farmId, "region", "Magdalena", "cropId", cropId,
      "seasonName", seasonName, "perennial", true, "preparationLeadDays", leadDays), 201).required("id").asLong();
  }

  private JsonNode readPreparation(AuthDtos.User reader) throws Exception {
    var response = mvc.perform(get("/api/v1/planting/cycles/" + cycleId + "/preparation-task")
        .with(authentication(principal(reader)))).andExpect(status().isOk()).andReturn().getResponse();
    return json.readTree(response.getContentAsByteArray());
  }

  private void stampHour(int hour, String update, long recordId) {
    var moment = FarmBusinessDate.startOf(FIRST_DAY).plus(hour, java.time.temporal.ChronoUnit.HOURS)
      .atOffset(java.time.ZoneOffset.UTC);
    queries.execute(update, moment, recordId);
  }

  private JsonNode readTimeline(AuthDtos.User reader, long timelineCycleId) throws Exception {
    var response = mvc.perform(get("/api/v1/planting/cycles/" + timelineCycleId + "/timeline")
        .with(authentication(principal(reader)))).andExpect(status().isOk()).andReturn().getResponse();
    return json.readTree(response.getContentAsByteArray());
  }

  private static String body(ResultActions result) throws Exception {
    return result.andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
  }

  private static List<String> fieldNames(JsonNode node) {
    var names = new java.util.ArrayList<String>();
    node.fieldNames().forEachRemaining(names::add);
    return names;
  }

  private ResultActions updateTask(JsonNode task, String nextStatus) throws Exception {
    var update = Map.of("status", nextStatus, "version", task.required("version").asLong());
    return mvc.perform(patch("/api/v1/tasks/" + task.required("id").asText()).with(authentication(principal(farmOwner))).with(csrf())
      .contentType("application/json").content(json.writeValueAsBytes(update)));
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
    throw new AssertionError("Could not find assigned task " + taskId);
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

  private List<MockHttpServletResponse> submitConcurrently(String firstPath, Object firstRequest,
                                                          String secondPath, Object secondRequest) throws Exception {
    var start = new CyclicBarrier(2);
    var workers = Executors.newFixedThreadPool(2);
    try {
      var first = workers.submit(() -> submitWhenReady(firstPath, firstRequest, start));
      var second = workers.submit(() -> submitWhenReady(secondPath, secondRequest, start));
      return List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS));
    } finally {
      workers.shutdownNow();
    }
  }

  private MockHttpServletResponse submitWhenReady(String path, Object request, CyclicBarrier start) throws Exception {
    start.await(10, TimeUnit.SECONDS);
    return write(path, request).andReturn().getResponse();
  }

  private long createCrop(String code) throws Exception {
    return save("catalog/crops", Map.of("farmId", farmId, "code", code, "name", "Plátano"), 201)
      .required("id").asLong();
  }

  private ObjectNode materialRequest() {
    return json.createObjectNode().put("farmId", farmId).put("materialType", "COLINO")
      .put("crop", "Plátano").put("variety", "Hartón").put("supplier", "Vivero QA")
      .put("sourceReference", "Recepción 2").put("quantityReceived", 50).put("healthInspection", "Conforme");
  }

  private String approvePlan(int targetPlants) throws Exception {
    String plan = "planting/plans/" + createDraft(cycleId, targetPlants);
    save(plan + "/approve", APPROVAL, 200);
    return plan;
  }

  private long generateTask(String plan) throws Exception {
    return save(plan + "/task", Map.of(), 200).required("task_id").asLong();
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
    return save("planting/plans", draftRequest(cycleId, targetPlants), 201).required("id").asLong();
  }

  private Map<String, Object> draftRequest(long cycleId, int targetPlants) {
    return Map.ofEntries(entry("cycleId", cycleId), entry("materialLotId", lotId),
      entry("plannedAreaHa", 1), entry("plantingSystem", "Hileras"), entry("rowSpacingM", 4),
      entry("plantSpacingM", 2.5), entry("targetDensityHa", targetPlants), entry("targetPlants", targetPlants),
      entry("windowFrom", FIRST_DAY), entry("windowTo", SECOND_DAY), entry("responsibleId", responsibleId),
      entry("technicalBasis", "Superficie disponible y conteo en vivero"));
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
