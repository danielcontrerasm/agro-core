package com.yourco.agro;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yourco.agro.auth.AuthDtos;
import com.yourco.agro.farm.FarmBusinessDate;
import com.yourco.agro.inspections.InspectionDtos;
import com.yourco.agro.persistence.JpaSql;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class InspectionVisitReminderPostgresTest {
  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;
  @Autowired JpaSql queries;

  private long farmId;
  private long otherFarmId;
  private long blockId;
  private long inspectionId;
  private LocalDate today;
  private AuthDtos.User agronomist;
  private AuthDtos.User worker;
  private AuthDtos.User replacement;
  private AuthDtos.User outsider;

  @BeforeEach
  void createOverdueVisitAndFarmMembers() throws Exception {
    today = FarmBusinessDate.today();
    farmId = queries.insert("INSERT INTO farm(name) VALUES ('Finca QA visitas pendientes')");
    otherFarmId = queries.insert("INSERT INTO farm(name) VALUES ('Otra finca QA visitas pendientes')");
    agronomist = member(farmId, "Agrónoma QA", "AGRONOMIST");
    worker = member(farmId, "Responsable QA", "WORKER");
    replacement = member(farmId, "Relevo QA", "WORKER");
    outsider = member(otherFarmId, "Supervisora de otra finca", "SUPERVISOR");
    queries.execute("INSERT INTO farm_membership(farm_id, user_id, role) VALUES (?, ?, 'WORKER')", otherFarmId, worker.id());
    long fieldId = queries.insert("""
      INSERT INTO field(farm_id, name, geom)
      VALUES (?, 'Campo QA', ST_MakeEnvelope(-75, 4, -74.99, 4.01, 4326))
      """, farmId);
    blockId = queries.insert("""
      INSERT INTO block(field_id, code, geom, area_ha) SELECT id, 'B-VISITAS', geom, 12 FROM field WHERE id = ?
      """, fieldId);
    inspectionId = createInspection(null, today.minusDays(1));
  }

  @Test
  void assignsAndReschedulesOneScoutingTaskWithAVisitHistory() throws Exception {
    var request = assignment("ASSIGN", 0, worker, today);
    String tasks = "/api/v1/tasks?farmId=" + farmId;
    getAs(work(inspectionId), worker).andExpect(status().isOk())
      .andExpect(jsonPath("$.version").value(0)).andExpect(jsonPath("$.overdue").value(true));
    String firstEvent = work(inspectionId) + "/events/1";
    var created = body(record(inspectionId, agronomist, request).andExpect(status().isCreated())
      .andExpect(header().string("Location", firstEvent)));
    getAs(firstEvent, worker).andExpect(status().isOk()).andExpect(jsonPath("$.action").value("ASSIGN"));
    long taskId = created.get("taskId").asLong();
    assertThat(taskId).isPositive();
    assertThat(created.get("assigneeId").asLong()).isEqualTo(worker.id());
    assertThat(created.get("dueDate").asText()).isEqualTo(today.minusDays(1).toString());
    assertThat(created.get("effectiveDueDate").asText()).isEqualTo(today.toString());
    assertThat(created.get("overdue").asBoolean()).isFalse();
    record(inspectionId, agronomist, reminder(1, worker)).andExpect(status().isConflict());
    getAs(tasks, worker).andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(String.valueOf(taskId)))
      .andExpect(jsonPath("$[0].activity").value("scouting")).andExpect(jsonPath("$[0].blockId").value(blockId));
    getAs(tasks, replacement).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    record(inspectionId, agronomist, request).andExpect(status().isCreated()).andExpect(jsonPath("$.version").value(1));
    record(inspectionId, agronomist, assignment("ASSIGN", 1, replacement, today)).andExpect(status().isConflict());
    var reusedId = new LinkedHashMap<>(request);
    reusedId.put("assigneeId", replacement.id());
    record(inspectionId, agronomist, reusedId).andExpect(status().isConflict());

    var reschedule = assignment("RESCHEDULE", 1, replacement, today.plusDays(2));
    reschedule.put("reason", "Cambio de turno de la cuadrilla");
    var stale = new LinkedHashMap<>(reschedule);
    stale.put("version", 0);
    record(inspectionId, agronomist, stale).andExpect(status().isConflict());
    record(inspectionId, agronomist, reschedule).andExpect(status().isCreated())
      .andExpect(jsonPath("$.version").value(2)).andExpect(jsonPath("$.taskId").value(taskId));
    record(inspectionId, agronomist, reschedule).andExpect(status().isCreated());
    getAs(tasks, worker).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    getAs(tasks, replacement).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
      .andExpect(jsonPath("$[0].id").value(String.valueOf(taskId))).andExpect(jsonPath("$[0].date").value(today.plusDays(2).toString()));
    getAs(work(inspectionId), worker).andExpect(status().isOk())
      .andExpect(jsonPath("$.effectiveDueDate").value(today.plusDays(2).toString()))
      .andExpect(jsonPath("$.assigneeId").value(replacement.id())).andExpect(jsonPath("$.events.length()").value(2))
      .andExpect(jsonPath("$.events[0].action").value("ASSIGN")).andExpect(jsonPath("$.events[0].assigneeId").value(worker.id()))
      .andExpect(jsonPath("$.events[1].action").value("RESCHEDULE")).andExpect(jsonPath("$.events[1].assigneeId").value(replacement.id()))
      .andExpect(jsonPath("$.events[1].recordedByUserId").value(agronomist.id()))
      .andExpect(jsonPath("$.events[1].reason").value(reschedule.get("reason")));
  }

  @Test
  void deliversOneReminderToTheNamedRecipientAndRecordsItsFirstReading() throws Exception {
    var message = reminder(0, worker);
    record(inspectionId, agronomist, message).andExpect(status().isCreated());
    record(inspectionId, agronomist, message).andExpect(status().isCreated());
    record(inspectionId, agronomist, reminder(1, worker)).andExpect(status().isConflict());
    String inbox = inbox(farmId);
    var delivered = body(getAs(inbox, worker).andExpect(status().isOk()));
    assertThat(delivered).hasSize(1);
    var reminder = delivered.get(0);
    assertThat(reminder.get("message").asText()).isEqualTo(message.get("reason"));
    assertThat(reminder.get("inspectionId").asLong()).isEqualTo(inspectionId);
    assertThat(reminder.get("focusId").asLong()).isEqualTo(inspectionId);
    assertThat(reminder.get("blockId").asLong()).isEqualTo(blockId);
    assertThat(reminder.get("problemCode").asText()).isEqualTo("SIGATOKA");
    assertThat(reminder.get("dueDate").asText()).isEqualTo(today.minusDays(1).toString());
    assertThat(reminder.get("recordedByUserId").asLong()).isEqualTo(agronomist.id());
    assertThat(reminder.get("active").asBoolean()).isTrue();
    assertThat(reminder.path("readAt").isTextual()).isFalse();
    long id = reminder.get("id").asLong();
    String read = inbox + "/" + id + "/read";

    getAs(inbox, replacement).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    getAs(inbox, agronomist).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    getAs(inbox(otherFarmId), worker).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    getAs(inbox, outsider).andExpect(status().isForbidden());
    send(post(read), replacement, null).andExpect(status().isNotFound());
    send(post(inbox(otherFarmId) + "/" + id + "/read"), worker, null).andExpect(status().isNotFound());
    mvc.perform(post(read).with(authentication(login(worker)))).andExpect(status().isForbidden());
    var firstRead = body(send(post(read), worker, null).andExpect(status().isOk())).get("readAt").asText();
    assertThat(Instant.parse(firstRead)).isAfter(Instant.EPOCH);
    send(post(read), worker, null).andExpect(status().isOk()).andExpect(jsonPath("$.readAt").value(firstRead));
    getAs(inbox, worker).andExpect(status().isOk()).andExpect(jsonPath("$[0].readAt").value(firstRead));
    getAs(work(inspectionId), worker).andExpect(status().isOk())
      .andExpect(jsonPath("$.taskId").doesNotExist()).andExpect(jsonPath("$.events.length()").value(1));
    record(inspectionId, agronomist, reminder(1, worker)).andExpect(status().isCreated());
    var followingDelivery = body(getAs(inbox, worker).andExpect(status().isOk()));
    assertThat(followingDelivery).hasSize(2);
    assertThat(followingDelivery).filteredOn(item -> item.get("active").asBoolean()).hasSize(1);
  }

  @Test
  void assigningAVisitArchivesUnreadRemindersAndKeepsItsOriginalDueDate() throws Exception {
    record(inspectionId, agronomist, reminder(0, worker)).andExpect(status().isCreated());
    record(inspectionId, agronomist, assignment("ASSIGN", 1, replacement, today.plusDays(1))).andExpect(status().isCreated());
    getAs(inbox(farmId), worker).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
      .andExpect(jsonPath("$[0].active").value(false)).andExpect(jsonPath("$[0].readAt").doesNotExist());
    getAs(work(inspectionId), replacement).andExpect(status().isOk())
      .andExpect(jsonPath("$.events[0].active").value(false)).andExpect(jsonPath("$.events[1].action").value("ASSIGN"))
      .andExpect(jsonPath("$.dueDate").value(today.minusDays(1).toString()))
      .andExpect(jsonPath("$.effectiveDueDate").value(today.plusDays(1).toString()));
    getAs("/api/v1/inspections/" + inspectionId, worker).andExpect(status().isOk())
      .andExpect(jsonPath("$.nextVisit").value(today.minusDays(1).toString()))
      .andExpect(jsonPath("$.effectiveNextVisit").value(today.plusDays(1).toString()));
  }

  @Test
  void aValidFollowUpMovesTheTaskToReviewAndItsAnnulmentReopensWork() throws Exception {
    var assignment = body(record(inspectionId, agronomist, assignment("ASSIGN", 0, worker, today))
      .andExpect(status().isCreated()));
    long taskId = assignment.get("taskId").asLong();
    String tasks = "/api/v1/tasks?farmId=" + farmId;
    var pending = body(getAs(tasks, worker).andExpect(status().isOk())).get(0);
    assertThat(pending.get("inspectionId").asLong()).isEqualTo(inspectionId);
    String taskPath = "/api/v1/tasks/" + taskId;
    var inProgress = body(send(patch(taskPath), worker, Map.of("version", pending.get("version").asLong(), "status", "progress"))
      .andExpect(status().isOk()));
    send(patch(taskPath), agronomist, Map.of("version", inProgress.get("version").asLong(), "status", "review"))
      .andExpect(status().isConflict());

    long followUp = createInspection(inspectionId, today.plusDays(3));
    getAs(tasks, worker).andExpect(status().isOk()).andExpect(jsonPath("$[0].status").value("review"))
      .andExpect(jsonPath("$[0].followupInspectionId").value(followUp));
    cancel(followUp);
    getAs(tasks, worker).andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(String.valueOf(taskId)))
      .andExpect(jsonPath("$[0].status").value("pending")).andExpect(jsonPath("$[0].followupInspectionId").doesNotExist());
    long anotherFollowUp = createInspection(inspectionId, today.plusDays(1));
    var review = body(getAs(tasks, agronomist).andExpect(status().isOk())).get(0);
    assertThat(review.get("followupInspectionId").asLong()).isEqualTo(anotherFollowUp);
    var approval = Map.of("version", review.get("version").asLong(), "status", "completed");
    send(patch(taskPath), worker, approval).andExpect(status().isForbidden());
    send(patch(taskPath), agronomist, approval).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("completed"));
    getAs(work(inspectionId), worker).andExpect(status().isOk())
      .andExpect(jsonPath("$.taskStatus").value("completed")).andExpect(jsonPath("$.followupInspectionId").value(anotherFollowUp));
  }

  @Test
  void checksRolesFarmMembershipAndActionInputsBeforeCreatingEvents() throws Exception {
    String work = work(inspectionId);
    var message = reminder(0, worker);
    mvc.perform(get(work)).andExpect(status().isUnauthorized());
    mvc.perform(post(work + "/events").with(authentication(login(agronomist))).contentType(MediaType.APPLICATION_JSON)
      .content(json.writeValueAsBytes(message))).andExpect(status().isForbidden());
    record(inspectionId, worker, message).andExpect(status().isForbidden());
    record(inspectionId, outsider, message).andExpect(status().isForbidden());
    getAs(work, outsider).andExpect(status().isForbidden());
    getAs(work + "/assignees", worker).andExpect(status().isForbidden());
    var members = body(getAs(work + "/assignees", agronomist).andExpect(status().isOk()));
    assertThat(members).extracting(person -> person.get("id").asLong())
      .containsExactlyInAnyOrder(worker.id(), replacement.id(), agronomist.id());
    record(inspectionId, agronomist, reminder(0, outsider)).andExpect(status().isBadRequest());
    record(inspectionId, agronomist, assignment("ASSIGN", 0, outsider, today)).andExpect(status().isBadRequest());
    record(inspectionId, agronomist, assignment("ASSIGN", 0, worker, today.minusDays(1))).andExpect(status().isBadRequest());
    var missingTime = assignment("ASSIGN", 0, worker, today);
    missingTime.remove("scheduledTime");
    record(inspectionId, agronomist, missingTime).andExpect(status().isBadRequest());
    var invalid = new LinkedHashMap<>(message);
    invalid.put("reason", "  ");
    record(inspectionId, agronomist, invalid).andExpect(status().isBadRequest());
    invalid.put("reason", "x".repeat(2001));
    record(inspectionId, agronomist, invalid).andExpect(status().isBadRequest());
    invalid = new LinkedHashMap<>(message);
    invalid.remove("requestId");
    record(inspectionId, agronomist, invalid).andExpect(status().isBadRequest());
    getAs(work, worker).andExpect(status().isOk())
      .andExpect(jsonPath("$.version").value(0)).andExpect(jsonPath("$.events.length()").value(0));
    getAs(inbox(farmId), worker).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
  }

  @Test
  void rejectsWorkForVisitsDueTodayAndForClosedOrDiscardedCases() throws Exception {
    long dueToday = createInspection(null, today);
    long futureVisit = createInspection(null, today.plusDays(2));
    long discarded = createInspection(null, today.minusDays(1));
    review(inspectionId, "CONFIRMED", true);
    review(discarded, "DISCARDED", false);
    for (long ineligible : List.of(dueToday, futureVisit, inspectionId, discarded)) {
      getAs(work(ineligible), worker).andExpect(status().isOk()).andExpect(jsonPath("$.overdue").value(false));
      record(ineligible, agronomist, reminder(0, worker)).andExpect(status().isConflict());
      record(ineligible, agronomist, assignment("ASSIGN", 0, worker, today)).andExpect(status().isConflict());
    }
    getAs(inbox(farmId), worker).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
  }

  @Test
  void followsActiveDescendantsAcrossAnnulledVisitsAndKeepsExistingHistory() throws Exception {
    var original = reminder(0, worker);
    record(inspectionId, agronomist, original).andExpect(status().isCreated());
    long middle = createInspection(inspectionId, today.minusDays(1));
    long last = createInspection(middle, today.minusDays(1));
    cancel(middle);
    getAs(work(inspectionId), worker).andExpect(status().isOk())
      .andExpect(jsonPath("$.followupInspectionId").value(last)).andExpect(jsonPath("$.overdue").value(false))
      .andExpect(jsonPath("$.events.length()").value(1));
    record(inspectionId, agronomist, reminder(1, worker)).andExpect(status().isConflict());
    record(middle, agronomist, reminder(0, worker)).andExpect(status().isConflict());
    record(inspectionId, agronomist, original).andExpect(status().isCreated()).andExpect(jsonPath("$.version").value(1));
    record(last, agronomist, assignment("ASSIGN", 0, replacement, today)).andExpect(status().isCreated())
      .andExpect(jsonPath("$.focusId").value(inspectionId)).andExpect(jsonPath("$.inspectionId").value(last));

    cancel(last);
    getAs(work(inspectionId), worker).andExpect(status().isOk())
      .andExpect(jsonPath("$.followupInspectionId").doesNotExist()).andExpect(jsonPath("$.overdue").value(true));
    record(inspectionId, agronomist, assignment("ASSIGN", 1, worker, today)).andExpect(status().isCreated());
    cancel(inspectionId);
    record(inspectionId, agronomist, reminder(2, worker)).andExpect(status().isConflict());
    getAs(work(inspectionId), worker).andExpect(status().isOk()).andExpect(jsonPath("$.events.length()").value(2));
    getAs(inbox(farmId), worker).andExpect(status().isOk()).andExpect(jsonPath("$[0].inspectionId").value(inspectionId));
  }

  private AuthDtos.User member(long targetFarm, String name, String role) {
    String email = UUID.randomUUID() + "@example.com";
    long userId = queries.insert("INSERT INTO app_user(name, email, password_hash) VALUES (?, ?, 'fixture')", name, email);
    queries.execute("INSERT INTO farm_membership(farm_id, user_id, role) VALUES (?, ?, ?)", targetFarm, userId, role);
    return new AuthDtos.User(userId, name, email);
  }

  private long createInspection(Long parentId, LocalDate dueDate) throws Exception {
    var inspectedAt = today.minusDays(7).atTime(12, 0).toInstant(ZoneOffset.UTC);
    var request = new InspectionDtos.CreateRequest(blockId, null, "SIGATOKA", inspectedAt, 20, 3, 0.5,
      "Manchas en hojas", 15.0, "Evaluación visual", dueDate, parentId);
    return body(send(post("/api/v1/inspections"), agronomist, request).andExpect(status().isOk())).get("id").asLong();
  }

  private void review(long visitId, String assessment, boolean resolved) throws Exception {
    var request = Map.of("assessmentStatus", assessment, "resolved", resolved, "reviewNotes", "Revisión QA", "version", 0);
    send(patch("/api/v1/inspections/" + visitId), agronomist, request).andExpect(status().isOk());
  }

  private void cancel(long visitId) throws Exception {
    send(post("/api/v1/inspections/" + visitId + "/cancel"), agronomist, Map.of("version", 0, "reason", "Registro anulado en QA"))
      .andExpect(status().isOk());
  }

  private Map<String, Object> assignment(String action, int version, AuthDtos.User assignee, LocalDate date) {
    return new LinkedHashMap<>(Map.of("action", action, "version", version, "requestId", UUID.randomUUID(),
      "assigneeId", assignee.id(), "scheduledDate", date, "scheduledTime", "08:30"));
  }

  private Map<String, Object> reminder(int version, AuthDtos.User recipient) {
    return Map.of("action", "REMIND", "version", version, "requestId", UUID.randomUUID(),
      "assigneeId", recipient.id(), "reason", "Por favor realiza la visita pendiente al bloque");
  }

  private String work(long visitId) {
    return "/api/v1/inspections/" + visitId + "/visit-work";
  }

  private String inbox(long targetFarm) {
    return "/api/v1/farms/" + targetFarm + "/inspection-visit-reminders";
  }

  private ResultActions record(long visitId, AuthDtos.User actor, Map<String, Object> request) throws Exception {
    return send(post(work(visitId) + "/events"), actor, request);
  }

  private ResultActions send(MockHttpServletRequestBuilder change, AuthDtos.User actor, Object body) throws Exception {
    change.with(authentication(login(actor))).with(csrf());
    if (body != null) {
      change.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(body));
    }
    return mvc.perform(change);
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
