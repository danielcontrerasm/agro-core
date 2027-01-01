package com.yourco.agro;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yourco.agro.auth.AuthDtos;
import com.yourco.agro.auth.FarmAccess;
import com.yourco.agro.auth.UserService;
import com.yourco.agro.persistence.JpaSql;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.stubbing.Answer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Simultaneous writes on farm tasks and preventive assignments, committed by independent transactions. */
@SpringBootTest
@AutoConfigureMockMvc
class TaskPostgresTest {
  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;
  @Autowired JpaSql queries;
  @Autowired UserService users;
  @SpyBean FarmAccess access;

  private AuthDtos.User owner;
  private long farmId;
  private long blockId;

  @BeforeEach
  void createFarm() {
    owner = users.register(new AuthDtos.RegisterRequest("Owner", UUID.randomUUID() + "@example.com", "test-password-123"));
    farmId = queries.insert("INSERT INTO farm(name) VALUES ('Simultaneous work QA')");
    queries.execute("INSERT INTO farm_membership(farm_id,user_id,role) VALUES (?,?,'ADMIN')", farmId, owner.id());
    long fieldId = queries.insert("""
      INSERT INTO field(farm_id,name,geom)
      VALUES (?,'Division',ST_GeomFromText('POLYGON((-74.82 10.02,-74.81 10.02,-74.81 10.03,-74.82 10.02))',4326))
      """, farmId);
    blockId = queries.insert("INSERT INTO block(field_id,code,geom) SELECT id,'A',geom FROM field WHERE id=?", fieldId);
  }

  @AfterEach
  void deleteFarm() {
    queries.execute("DELETE FROM preventive_measure_assignment WHERE block_id=?", blockId);
    queries.execute("DELETE FROM farm WHERE id=?", farmId);
  }

  @Test
  void onlyOneOfTwoSimultaneousStatusChangesIsSaved() throws Exception {
    long taskId = insertTask();

    var responses = together(
      () -> send(patch("/api/v1/tasks/" + taskId), Map.of("status", "progress", "version", 0)),
      () -> send(patch("/api/v1/tasks/" + taskId), Map.of("status", "blocked", "version", 0, "notes", "Acceso inundado")));

    assertThat(responses).containsExactlyInAnyOrder(200, 409);
    assertThat(queries.value("SELECT version FROM farm_task WHERE id=?", Long.class, taskId)).isEqualTo(1);
    assertThat(queries.value("SELECT status FROM farm_task WHERE id=?", String.class, taskId))
      .isEqualTo(responses.get(0) == 200 ? "progress" : "blocked");
  }

  @Test
  void cancellationAndStartOfTheSameTaskDoNotBothSucceed() throws Exception {
    long taskId = insertTask();
    var responses = together(
      () -> send(post("/api/v1/tasks/" + taskId + "/cancel"), Map.of("reason", "Labor duplicada", "version", 0)),
      () -> send(patch("/api/v1/tasks/" + taskId), Map.of("status", "progress", "version", 0)));

    assertThat(responses).containsExactlyInAnyOrder(200, 409);
    boolean isCanceled = responses.get(0) == 200;
    assertThat(queries.value("SELECT canceled FROM farm_task WHERE id=?", Boolean.class, taskId)).isEqualTo(isCanceled);
    assertThat(queries.value("SELECT count(*) FROM farm_task_change WHERE task_id=?", Integer.class, taskId))
      .isEqualTo(isCanceled ? 1 : 0);
  }

  @Test
  void preventiveCompletionIsNotOverwrittenByASimultaneousChange() throws Exception {
    long assignmentId = insertAssignment(insertTemplate());

    var responses = together(
      () -> send(patch("/api/v1/preventive-assignments/" + assignmentId),
        Map.of("status", "COMPLETED", "completionNotes", "Sin hallazgos", "version", 0)),
      () -> send(patch("/api/v1/preventive-assignments/" + assignmentId), Map.of("status", "IN_PROGRESS", "version", 0)));

    assertThat(responses).containsExactlyInAnyOrder(200, 409);
    assertThat(queries.value("SELECT status FROM preventive_measure_assignment WHERE id=?", String.class, assignmentId))
      .isEqualTo(responses.get(0) == 200 ? "COMPLETED" : "IN_PROGRESS");
  }

  private long insertTask() {
    return queries.insert("""
      INSERT INTO farm_task(farm_id,block_id,assignee_id,title,activity,scheduled_date,scheduled_time,priority,instructions,created_by_user_id)
      VALUES (?,?,?,'Recorrer bloque','scouting','2026-10-16','07:00','Media','Recorrer los linderos',?)
      """, farmId, blockId, owner.id(), owner.id());
  }

  private long insertTemplate() {
    return queries.insert("""
      INSERT INTO preventive_measure_template(farm_id,code,name,category,instructions,created_by_user_id)
      VALUES (?,'monitoreo','Monitoreo','MONITORING','Instrucciones originales',?)
      """, farmId, owner.id());
  }

  private long insertAssignment(long templateId) {
    return queries.insert("""
      INSERT INTO preventive_measure_assignment(template_id,block_id,scheduled_for,assigned_to_user_id,created_by_user_id)
      VALUES (?,?,'2026-10-25',?,?)
      """, templateId, blockId, owner.id(), owner.id());
  }

  /** Both requests read the same version before either of them writes. */
  private List<Integer> together(Callable<Integer> first, Callable<Integer> second) throws Exception {
    var bothRead = new CyclicBarrier(2);
    var checks = new AtomicInteger();
    Answer<Void> waitForBothReads = invocation -> {
      invocation.callRealMethod();
      if (checks.incrementAndGet() <= 2) {
        bothRead.await(10, TimeUnit.SECONDS);
      }
      return null;
    };
    doAnswer(waitForBothReads).when(access).require(farmId, false);
    doAnswer(waitForBothReads).when(access).requireAgronomic(farmId);

    var workers = Executors.newFixedThreadPool(2);
    try {
      var firstResponse = workers.submit(first);
      var secondResponse = workers.submit(second);
      return List.of(firstResponse.get(15, TimeUnit.SECONDS), secondResponse.get(15, TimeUnit.SECONDS));
    } finally {
      workers.shutdownNow();
    }
  }

  private int send(MockHttpServletRequestBuilder request, Map<String, Object> body) throws Exception {
    var principal = UsernamePasswordAuthenticationToken.authenticated(owner, null, List.of());
    return mvc.perform(request.with(authentication(principal)).with(csrf())
      .contentType("application/json").content(json.writeValueAsString(body))).andReturn().getResponse().getStatus();
  }
}
