package com.yourco.agro;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yourco.agro.auth.AuthDtos;
import com.yourco.agro.auth.UserService;
import com.yourco.agro.farm.FarmBusinessDate;
import com.yourco.agro.persistence.JpaSql;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class TaskApiTest {
  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;
  @Autowired JpaSql queries;
  @Autowired UserService users;
  AuthDtos.User owner;
  AuthDtos.User worker;
  AuthDtos.User otherWorker;
  AuthDtos.User outsider;
  Long farmId;
  Long fieldId;
  Long blockId;
  Long foreignFieldId;

  @BeforeEach
  void seed() {
    owner = user("Owner"); worker = user("Worker"); otherWorker = user("Worker"); outsider = user("Outsider");
    farmId = queries.value("INSERT INTO farm(name) VALUES ('Task test') RETURNING id", Long.class);
    Long foreignFarmId = queries.value("INSERT INTO farm(name) VALUES ('Foreign test') RETURNING id", Long.class);
    for (var member : List.of(owner, worker, otherWorker)) {
      queries.execute("INSERT INTO farm_membership(farm_id,user_id,role) VALUES (?,?,?)", farmId, member.id(), member == owner ? "ADMIN" : "WORKER");
    }
    fieldId = field(farmId); foreignFieldId = field(foreignFarmId);
    blockId = queries.value("INSERT INTO block(field_id,code,geom) SELECT id,'A',geom FROM field WHERE id=? RETURNING id", Long.class, fieldId);
  }

  @Test
  void fieldAndBlockTasksPersistAndWorkersOnlySeeTheirOwnAssignments() throws Exception {
    String id = created(payload(), owner).get("id").asText();
    var blockPayload = payload(); blockPayload.remove("fieldId"); blockPayload.put("blockId", blockId);
    blockPayload.put("assigneeId", otherWorker.id()); created(blockPayload, owner);
    mvc.perform(get("/api/v1/tasks").with(authentication(login(owner))))
      .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
    mvc.perform(get("/api/v1/tasks").with(authentication(login(worker))))
      .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
      .andExpect(jsonPath("$[0].id").value(id)).andExpect(jsonPath("$[0].assigneeId").value(worker.id()))
      .andExpect(jsonPath("$[0].fieldId").value(fieldId));
    mvc.perform(get("/api/v1/tasks").with(authentication(login(outsider))))
      .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    mvc.perform(get("/api/v1/tasks").param("farmId", farmId.toString()).with(authentication(login(outsider))))
      .andExpect(status().isForbidden());
    assertThat(queries.value("SELECT count(*) FROM farm_task WHERE farm_id=?", Integer.class, farmId)).isEqualTo(2);
  }

  @Test
  void workflowRequiresNotesAndManagerApprovalAndRejectsStaleUpdates() throws Exception {
    String id = created(payload(), owner).get("id").asText();
    update(id, worker, "completed", 0, "").andExpect(status().isBadRequest());
    update(id, worker, "blocked", 0, " ").andExpect(status().isBadRequest());
    update(id, worker, "blocked", 0, "Acceso inundado").andExpect(status().isOk())
      .andExpect(jsonPath("notes").value("Acceso inundado"));
    update(id, worker, "progress", 0, "").andExpect(status().isConflict());
    update(id, otherWorker, "progress", 1, "").andExpect(status().isForbidden());
    update(id, outsider, "progress", 1, "").andExpect(status().isForbidden());
    update(id, worker, "progress", 1, "Acceso habilitado").andExpect(status().isOk());
    update(id, worker, "review", 2, "Inspección terminada").andExpect(status().isOk());
    update(id, worker, "completed", 3, "").andExpect(status().isForbidden());
    update(id, worker, "progress", 3, "").andExpect(status().isForbidden());
    update(id, owner, "progress", 3, "Revisar el lindero norte").andExpect(status().isOk());
    update(id, worker, "review", 4, "Lindero revisado").andExpect(status().isOk());
    update(id, owner, "completed", 5, "Aprobado").andExpect(status().isOk()).andExpect(jsonPath("version").value(6));
    update(id, owner, "progress", 6, "").andExpect(status().isBadRequest());
    assertThat(queries.value("SELECT status FROM farm_task WHERE id=?", String.class, Long.valueOf(id))).isEqualTo("completed");
  }

  @Test
  void creationEnforcesMembershipLocationValidationAndCsrf() throws Exception {
    create(payload(), worker).andExpect(status().isForbidden());
    create(payload(), outsider).andExpect(status().isForbidden());
    var invalid = payload(); invalid.put("fieldId", foreignFieldId);
    create(invalid, owner).andExpect(status().isBadRequest());
    invalid = payload(); invalid.put("assigneeId", outsider.id());
    create(invalid, owner).andExpect(status().isBadRequest());
    invalid = payload(); invalid.put("blockId", blockId);
    create(invalid, owner).andExpect(status().isBadRequest());
    invalid = payload(); invalid.remove("fieldId");
    create(invalid, owner).andExpect(status().isBadRequest());
    invalid = payload(); invalid.put("title", " ");
    create(invalid, owner).andExpect(status().isBadRequest());
    invalid = payload(); invalid.put("activity", "unsupported");
    create(invalid, owner).andExpect(status().isBadRequest());
    mvc.perform(post("/api/v1/tasks").with(authentication(login(owner))).contentType("application/json").content(json.writeValueAsString(payload())))
      .andExpect(status().isForbidden());
    String id = created(payload(), owner).get("id").asText();
    mvc.perform(patch("/api/v1/tasks/" + id).with(authentication(login(worker))).contentType("application/json")
        .content("{\"status\":\"progress\",\"version\":0}"))
      .andExpect(status().isForbidden());
  }

  @Test
  void updateRejectsEveryTransitionOutsideTheWorkflow() throws Exception {
    Long taskId = Long.valueOf(created(payload(), owner).get("id").asText());
    var allowed = Map.of("pending", Set.of("progress", "blocked"), "progress", Set.of("review", "blocked"),
      "blocked", Set.of("progress"), "review", Set.of("completed", "progress"), "completed", Set.<String>of());
    for (String from : allowed.keySet()) {
      for (String to : allowed.keySet()) {
        queries.execute("UPDATE farm_task SET status=?, version=0 WHERE id=?", from, taskId);
        boolean isAllowed = allowed.get(from).contains(to);
        update(taskId.toString(), owner, to, 0, "Motivo").andExpect(status().is(isAllowed ? 200 : 400));
        assertThat(queries.value("SELECT status FROM farm_task WHERE id=?", String.class, taskId))
          .as("%s -> %s", from, to).isEqualTo(isAllowed ? to : from);
      }
    }
  }

  @Test
  void listAppliesTheRoleOfEachFarm() throws Exception {
    Long otherFarmId = queries.value("INSERT INTO farm(name) VALUES ('Second farm') RETURNING id", Long.class);
    queries.execute("INSERT INTO farm_membership(farm_id,user_id,role) VALUES (?,?,'WORKER'), (?,?,'ADMIN')",
      otherFarmId, owner.id(), otherFarmId, otherWorker.id());
    var otherPayload = payload();
    otherPayload.putAll(Map.of("farmId", otherFarmId, "fieldId", field(otherFarmId), "assigneeId", otherWorker.id()));
    String otherTask = created(otherPayload, otherWorker).get("id").asText();
    String ownTask = created(payload(), owner).get("id").asText();

    mvc.perform(get("/api/v1/tasks").with(authentication(login(owner))))
      .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].id").value(ownTask));
    mvc.perform(get("/api/v1/tasks").param("farmId", otherFarmId.toString()).with(authentication(login(owner))))
      .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    update(otherTask, owner, "progress", 0, "").andExpect(status().isForbidden());
    mvc.perform(get("/api/v1/tasks/assignees").param("farmId", farmId.toString()).with(authentication(login(worker))))
      .andExpect(status().isForbidden());
  }

  @Test
  void membershipWithTasksCannotBeRemovedEvenAfterCompletion() throws Exception {
    Long taskId = Long.valueOf(created(payload(), owner).get("id").asText());
    queries.execute("UPDATE farm_task SET status='completed' WHERE id=?", taskId);
    assertThatThrownBy(() -> queries.execute("DELETE FROM farm_membership WHERE farm_id=? AND user_id=?", farmId, worker.id()))
      .isInstanceOf(RuntimeException.class).hasStackTraceContaining("farm_task_farm_id_assignee_id_fkey");
  }

  @Test
  void replanMovesTheTaskAndRecordsTheReason() throws Exception {
    String id = created(payload(), owner).get("id").asText();
    String nextDate = FarmBusinessDate.today().plusDays(3).toString();
    var change = replanPayload(0);
    change.putAll(Map.of("date", nextDate, "time", "09:30", "assigneeId", otherWorker.id(), "blockId", blockId, "reason", " Suelo inundado "));
    change.remove("fieldId");

    replan(id, worker, change).andExpect(status().isForbidden());
    replan(id, outsider, change).andExpect(status().isForbidden());
    replan(id, owner, change).andExpect(status().isOk())
      .andExpect(jsonPath("date").value(nextDate)).andExpect(jsonPath("time").value("09:30:00"))
      .andExpect(jsonPath("assigneeId").value(otherWorker.id())).andExpect(jsonPath("blockId").value(blockId))
      .andExpect(jsonPath("fieldId").isEmpty()).andExpect(jsonPath("status").value("pending"))
      .andExpect(jsonPath("canceled").doesNotExist()).andExpect(jsonPath("version").value(1));
    replan(id, owner, change).andExpect(status().isConflict());
    update(id, worker, "progress", 1, "").andExpect(status().isForbidden());

    changes(id, worker).andExpect(status().isForbidden());
    changes(id, outsider).andExpect(status().isForbidden());
    changes(id, otherWorker).andExpect(status().isOk()).andExpect(jsonPath("belongsToPlan").value(false))
      .andExpect(jsonPath("changes.length()").value(1)).andExpect(jsonPath("changes[0].action").value("REPLAN"))
      .andExpect(jsonPath("changes[0].previousDate").value("2026-10-16")).andExpect(jsonPath("changes[0].date").value(nextDate))
      .andExpect(jsonPath("changes[0].previousLocation").value("Division")).andExpect(jsonPath("changes[0].location").value("Division · A"))
      .andExpect(jsonPath("changes[0].reason").value("Suelo inundado")).andExpect(jsonPath("changes[0].changedBy").value("Owner"));
  }

  @Test
  void replanValidatesReasonDateMembershipAndLocation() throws Exception {
    String id = created(payload(), owner).get("id").asText();
    replan(id, owner, replanPayload(0)).andExpect(status().isBadRequest());
    for (Map<String, Object> invalid : List.<Map<String, Object>>of(
      Map.of("assigneeId", otherWorker.id(), "reason", " "), Map.of("assigneeId", outsider.id()),
      Map.of("fieldId", foreignFieldId), Map.of("blockId", blockId),
      Map.of("date", FarmBusinessDate.today().minusDays(1).toString()))) {
      var change = replanPayload(0);
      change.putAll(invalid);
      replan(id, owner, change).andExpect(status().isBadRequest());
    }
    // The task is overdue: handing it over keeps its original date.
    queries.execute("UPDATE farm_task SET scheduled_date='2020-01-02' WHERE id=?", Long.valueOf(id));
    var handover = replanPayload(0);
    handover.putAll(Map.of("date", "2020-01-02", "assigneeId", otherWorker.id()));
    replan(id, owner, handover).andExpect(status().isOk());
  }

  @Test
  void canceledTaskKeepsItsReasonAndRejectsFurtherChanges() throws Exception {
    String id = created(payload(), owner).get("id").asText();
    cancel(id, worker, 0, "No aplica").andExpect(status().isForbidden());
    cancel(id, owner, 0, " ").andExpect(status().isBadRequest());
    cancel(id, owner, 0, "\u2003").andExpect(status().isBadRequest());
    cancel(id, owner, 0, "Labor duplicada").andExpect(status().isOk())
      .andExpect(jsonPath("canceled").value(true)).andExpect(jsonPath("status").value("blocked")).andExpect(jsonPath("version").value(1));
    cancel(id, owner, 1, "Otra vez").andExpect(status().isConflict());
    update(id, worker, "progress", 1, "").andExpect(status().isConflict());
    var change = replanPayload(1);
    change.put("assigneeId", otherWorker.id());
    replan(id, owner, change).andExpect(status().isConflict());
    changes(id, worker).andExpect(status().isOk()).andExpect(jsonPath("changes[0].action").value("CANCEL"))
      .andExpect(jsonPath("changes[0].reason").value("Labor duplicada"));
    mvc.perform(get("/api/v1/tasks").with(authentication(login(worker)))).andExpect(jsonPath("$[0].canceled").value(true));
  }

  @Test
  void executedOrPlannedTasksAreNotChangedFromTheTask() throws Exception {
    String id = created(payload(), owner).get("id").asText();
    var change = replanPayload(0);
    change.put("assigneeId", otherWorker.id());
    for (String executed : List.of("review", "completed")) {
      queries.execute("UPDATE farm_task SET status=? WHERE id=?", executed, Long.valueOf(id));
      replan(id, owner, change).andExpect(status().isConflict());
      cancel(id, owner, 0, "No aplica").andExpect(status().isConflict());
    }
    queries.execute("UPDATE farm_task SET status='pending' WHERE id=?", Long.valueOf(id));
    Long sectorId = queries.value("INSERT INTO irrigation_sector(block_id,details,created_by) VALUES (?,'{}',?) RETURNING id",
      Long.class, blockId, owner.id());
    queries.execute("INSERT INTO irrigation_plan(sector_id,details,task_id,created_by,scheduled_on) VALUES (?,'{}',?,?,'2026-10-16')",
      sectorId, Long.valueOf(id), owner.id());
    changes(id, owner).andExpect(jsonPath("belongsToPlan").value(true));
    replan(id, owner, change).andExpect(status().isConflict());
    cancel(id, owner, 0, "No aplica").andExpect(status().isConflict());
    assertThat(queries.value("SELECT count(*) FROM farm_task_change WHERE task_id=?", Integer.class, Long.valueOf(id))).isZero();
  }

  private Map<String, Object> replanPayload(long version) {
    return new HashMap<>(Map.of("date", "2026-10-16", "time", "07:00", "assigneeId", worker.id(), "fieldId", fieldId,
      "reason", "Cambio de prioridad", "version", version));
  }
  private ResultActions replan(String id, AuthDtos.User user, Map<String, Object> payload) throws Exception {
    return mvc.perform(post("/api/v1/tasks/" + id + "/changes").with(authentication(login(user))).with(csrf())
      .contentType("application/json").content(json.writeValueAsString(payload)));
  }
  private ResultActions cancel(String id, AuthDtos.User user, long version, String reason) throws Exception {
    return mvc.perform(post("/api/v1/tasks/" + id + "/cancel").with(authentication(login(user))).with(csrf())
      .contentType("application/json").content(json.writeValueAsString(Map.of("reason", reason, "version", version))));
  }
  private ResultActions changes(String id, AuthDtos.User user) throws Exception {
    return mvc.perform(get("/api/v1/tasks/" + id + "/changes").with(authentication(login(user))));
  }

  private AuthDtos.User user(String name) { return users.register(new AuthDtos.RegisterRequest(name, UUID.randomUUID() + "@example.com", "test-password-123")); }
  private Long field(Long farm) {
    return queries.value("INSERT INTO field(farm_id,name,geom) VALUES (?,'Division',ST_GeomFromText('POLYGON((-74.82 10.02,-74.81 10.02,-74.81 10.03,-74.82 10.02))',4326)) RETURNING id", Long.class, farm);
  }
  private UsernamePasswordAuthenticationToken login(AuthDtos.User user) { return UsernamePasswordAuthenticationToken.authenticated(user, null, List.of()); }
  private Map<String, Object> payload() {
    return new HashMap<>(Map.of("farmId", farmId, "fieldId", fieldId, "assigneeId", worker.id(), "title", "Inspeccionar división",
      "activity", "scouting", "date", "2026-10-16", "time", "07:00", "priority", "Media", "instructions", "Recorrer los linderos"));
  }
  private ResultActions create(Map<String, Object> payload, AuthDtos.User user) throws Exception {
    return mvc.perform(post("/api/v1/tasks").with(authentication(login(user))).with(csrf()).contentType("application/json").content(json.writeValueAsString(payload)));
  }
  private JsonNode created(Map<String, Object> payload, AuthDtos.User user) throws Exception {
    return json.readTree(create(payload, user).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
  }
  private ResultActions update(String id, AuthDtos.User user, String status, long version, String notes) throws Exception {
    return mvc.perform(patch("/api/v1/tasks/" + id).with(authentication(login(user))).with(csrf()).contentType("application/json")
      .content(json.writeValueAsString(Map.of("status", status, "version", version, "notes", notes))));
  }
}
