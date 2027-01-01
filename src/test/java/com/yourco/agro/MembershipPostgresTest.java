package com.yourco.agro;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yourco.agro.auth.AuthDtos;
import com.yourco.agro.auth.FarmAccess;
import com.yourco.agro.auth.FarmMembershipRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import com.yourco.agro.auth.UserService;
import com.yourco.agro.farm.repo.FarmRepository;
import com.yourco.agro.persistence.JpaSql;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class MembershipPostgresTest {
  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;
  @Autowired JpaSql queries;
  @Autowired UserService users;
  @Autowired FarmRepository farms;
  @Autowired PlatformTransactionManager transactions;
  @PersistenceContext EntityManager entityManager;
  @SpyBean FarmAccess access;
  @SpyBean FarmMembershipRepository memberships;

  private long farmId;
  private AuthDtos.User owner;
  private AuthDtos.User partner;

  @BeforeEach
  void createFarmWithTwoAdmins() {
    owner = registerUser();
    partner = registerUser();
    farmId = queries.insert("INSERT INTO farm(name) VALUES ('Membership QA')");
    queries.execute("""
      INSERT INTO farm_membership(farm_id, user_id, role) VALUES (?, ?, 'ADMIN'), (?, ?, 'ADMIN')
      """, farmId, owner.id(), farmId, partner.id());
  }

  @Test
  void assignRejectsOneOfTwoSimultaneousDemotionsAndKeepsOneAdmin() throws Exception {
    long otherFarm = queries.insert("INSERT INTO farm(name) VALUES ('Other farm QA')");
    queries.execute("INSERT INTO farm_membership VALUES (?, ?, 'ADMIN'), (?, ?, 'ADMIN')",
      otherFarm, owner.id(), otherFarm, partner.id());

    var responses = assignTogether(
      () -> assign(owner, partner.email(), "WORKER"),
      () -> assign(partner, owner.email(), "WORKER"));

    assertThat(responses).containsExactlyInAnyOrder(200, 403);
    assertThat(queries.values("SELECT role FROM farm_membership WHERE farm_id=?", String.class, otherFarm))
      .containsExactly("ADMIN", "ADMIN");
    assertThat(queries.values("SELECT role FROM farm_membership WHERE farm_id=?", String.class, farmId))
      .containsExactlyInAnyOrder("ADMIN", "WORKER");
  }

  @Test
  void assignRepeatsTheSameRoleAndReplacesItOnOneMembership() throws Exception {
    var member = registerUser();
    var responses = assignTogether(
      () -> assign(owner, member.email().toUpperCase(Locale.ROOT), "WORKER"),
      () -> assign(partner, member.email(), "WORKER"));
    assertThat(responses).containsExactly(200, 200);
    assertThat(assign(owner, member.email(), "WORKER")).isEqualTo(200);
    assertThat(roleOf(member)).isEqualTo("WORKER");
    assertThat(assign(partner, member.email(), "SUPERVISOR")).isEqualTo(200);
    assertThat(roleOf(member)).isEqualTo("SUPERVISOR");
  }

  @Test
  void assignRecordsWhoChangedWhichRoleAndSkipsRepeatedRequests() throws Exception {
    var member = registerUser();
    assertThat(assign(owner, member.email(), "WORKER")).isEqualTo(200);
    assertThat(assign(owner, member.email(), "WORKER")).isEqualTo(200);
    assertThat(assign(partner, member.email(), "SUPERVISOR")).isEqualTo(200);
    assertThat(assign(owner, owner.email(), "WORKER")).isEqualTo(400);

    mvc.perform(get("/api/v1/farms/{farmId}/members/changes", farmId).with(authentication(principal(owner))))
      .andExpect(status().isOk())
      .andExpect(jsonPath("entries.length()").value(2))
      .andExpect(jsonPath("entries[0].userId").value(member.id()))
      .andExpect(jsonPath("entries[0].userName").value("Member"))
      .andExpect(jsonPath("entries[0].action").value("ASSIGN"))
      .andExpect(jsonPath("entries[0].previousRole").value("WORKER"))
      .andExpect(jsonPath("entries[0].role").value("SUPERVISOR"))
      .andExpect(jsonPath("entries[0].changedByName").value("Member"))
      .andExpect(jsonPath("entries[0].changedAt").isNotEmpty())
      .andExpect(jsonPath("entries[1].previousRole").isEmpty())
      .andExpect(jsonPath("entries[1].role").value("WORKER"))
      .andExpect(jsonPath("nextBeforeId").isEmpty());
    assertThat(queries.values("SELECT changed_by_user_id FROM farm_membership_change WHERE farm_id=? ORDER BY id",
      Long.class, farmId)).containsExactly(owner.id(), partner.id());
  }

  @Test
  void assignTogetherRecordsOneChangeForTheSameRole() throws Exception {
    var member = registerUser();
    assertThat(assignTogether(
      () -> assign(owner, member.email(), "WORKER"),
      () -> assign(partner, member.email(), "WORKER"))).containsExactly(200, 200);
    assertThat(queries.values("SELECT role FROM farm_membership_change WHERE farm_id=?", String.class, farmId))
      .containsExactly("WORKER");
  }

  @Test
  void administratorsCannotRemoveEachOtherAtTheSameTime() throws Exception {
    for (var actions : List.of(List.of("suspend", "suspend"), List.of("revoke", "revoke"), List.of("suspend", "revoke"))) {
      queries.execute("UPDATE farm_membership SET status='ACTIVE' WHERE farm_id=?", farmId);
      var responses = assignTogether(
        () -> changeAccess(owner, partner, actions.get(0)),
        () -> changeAccess(partner, owner, actions.get(1)));
      assertThat(responses).containsExactlyInAnyOrder(200, 403);
      assertThat(activeAdmins()).hasSize(1);
    }
  }

  @Test
  void demotionAndSuspensionAtTheSameTimeKeepOneActiveAdministrator() throws Exception {
    var responses = assignTogether(
      () -> assign(owner, partner.email(), "WORKER"),
      () -> changeAccess(partner, owner, "suspend"));
    assertThat(responses).containsExactlyInAnyOrder(200, 403);
    assertThat(activeAdmins()).hasSize(1);
  }

  @Test
  void administratorCannotRemoveTheirOwnAccess() throws Exception {
    for (String action : List.of("suspend", "restore", "revoke")) {
      assertThat(changeAccess(owner, owner, action)).isEqualTo(400);
    }
    assertThat(activeAdmins()).containsExactlyInAnyOrder(owner.id(), partner.id());
  }

  @Test
  void suspendAndRestoreApplyToTheNextRequestAndAreRecordedOnce() throws Exception {
    assertThat(readFarm(partner)).isEqualTo(200);
    assertThat(changeAccess(owner, partner, "suspend")).isEqualTo(200);
    assertThat(changeAccess(owner, partner, "suspend")).isEqualTo(200);
    assertThat(readFarm(partner)).isEqualTo(403);
    assertThat(changeAccess(partner, owner, "suspend")).isEqualTo(403);
    assertThat(memberIds(false)).containsExactly(owner.id());
    assertThat(memberIds(true)).containsExactlyInAnyOrder(owner.id(), partner.id());

    // Changing the role of a suspended person does not let them in.
    assertThat(assign(owner, partner.email(), "SUPERVISOR")).isEqualTo(200);
    assertThat(readFarm(partner)).isEqualTo(403);

    assertThat(changeAccess(owner, partner, "restore")).isEqualTo(200);
    assertThat(changeAccess(owner, partner, "restore")).isEqualTo(200);
    assertThat(readFarm(partner)).isEqualTo(200);
    assertThat(recordedChanges()).containsExactly("SUSPEND ADMIN ADMIN", "ASSIGN ADMIN SUPERVISOR", "RESTORE SUPERVISOR SUPERVISOR");
  }

  @Test
  void revokedMemberReturnsOnlyWithANewAssignment() throws Exception {
    assertThat(changeAccess(owner, partner, "revoke")).isEqualTo(200);
    assertThat(changeAccess(owner, partner, "revoke")).isEqualTo(200);
    assertThat(readFarm(partner)).isEqualTo(403);
    assertThat(memberIds(true)).containsExactly(owner.id());
    mvc.perform(post("/api/v1/farms/{farmId}/members/{userId}/restore", farmId, partner.id())
        .with(authentication(principal(owner))).with(csrf()))
      .andExpect(status().isConflict()).andExpect(jsonPath("detail").value(
        "El acceso de esta persona fue revocado. Asígnale un rol para que vuelva a entrar"));
    assertThat(changeAccess(owner, partner, "suspend")).isEqualTo(409);

    assertThat(assign(owner, partner.email(), "ADMIN")).isEqualTo(200);
    assertThat(readFarm(partner)).isEqualTo(200);
    assertThat(recordedChanges()).containsExactly("REVOKE ADMIN ADMIN", "ASSIGN null ADMIN");
  }

  @Test
  void editingACrewKeepsTheMembersWithoutActiveAccess() throws Exception {
    for (String action : List.of("suspend", "revoke")) {
      long crew = queries.insert("INSERT INTO workforce_crew(farm_id, name, name_key) VALUES (?, ?, ?)", farmId, action, action);
      var member = registerUser();
      var removed = registerUser();
      assertThat(assign(owner, member.email(), "WORKER")).isEqualTo(200);
      assertThat(assign(owner, removed.email(), "WORKER")).isEqualTo(200);
      assertThat(saveCrew(crew, 0, List.of(member.id(), removed.id()))).isEqualTo(200);

      assertThat(changeAccess(owner, member, action)).isEqualTo(200);
      assertThat(crewMemberIds(crew)).containsExactly(removed.id());
      assertThat(saveCrew(crew, 1, List.of())).isEqualTo(200);
      assertThat(crewMemberIds(crew)).isEmpty();

      if (action.equals("suspend")) assertThat(changeAccess(owner, member, "restore")).isEqualTo(200);
      else assertThat(assign(owner, member.email(), "WORKER")).isEqualTo(200);
      assertThat(crewMemberIds(crew)).as(action).containsExactly(member.id());

      // With active access again, the form shows the person and can take them out.
      assertThat(saveCrew(crew, 2, List.of())).isEqualTo(200);
      assertThat(crewMemberIds(crew)).isEmpty();
    }
  }

  @Test
  void simultaneousChangesToOneMemberLeaveTheStatusOfTheLastRecordedChange() throws Exception {
    var member = registerUser();
    assertThat(assign(owner, member.email(), "WORKER")).isEqualTo(200);
    assertThat(changeAccess(owner, member, "suspend")).isEqualTo(200);

    var responses = assignTogether(
      () -> changeAccess(owner, member, "restore"),
      () -> changeAccess(partner, member, "revoke"));

    // Revoking always applies. Restoring comes before it or finds the access already revoked.
    assertThat(responses.get(1)).isEqualTo(200);
    assertThat(readFarm(member)).isEqualTo(403);
    assertThat(queries.value("SELECT status FROM farm_membership WHERE farm_id=? AND user_id=?", String.class, farmId, member.id()))
      .isEqualTo("REVOKED");
    var expected = responses.get(0) == 200
      ? List.of("ASSIGN null WORKER", "SUSPEND WORKER WORKER", "RESTORE WORKER WORKER", "REVOKE WORKER WORKER")
      : List.of("ASSIGN null WORKER", "SUSPEND WORKER WORKER", "REVOKE WORKER WORKER");
    assertThat(responses.get(0)).isIn(200, 409);
    assertThat(recordedChanges()).isEqualTo(expected);
  }

  @Test
  void accessChangesRejectSomeoneOutsideTheFarm() throws Exception {
    var stranger = registerUser();
    for (String action : List.of("suspend", "restore", "revoke")) {
      assertThat(changeAccess(owner, stranger, action)).isEqualTo(404);
    }
    assertThat(recordedChanges()).isEmpty();
  }

  @Test
  void listChangesPagesFromTheNewestWithoutRepeatingOrSkipping() throws Exception {
    queries.execute("""
      INSERT INTO farm_membership_change(farm_id, user_id, role, changed_by_user_id)
      SELECT ?, ?, 'WORKER', ? FROM generate_series(1, 31)
      """, farmId, partner.id(), owner.id());
    var ids = queries.values("SELECT id FROM farm_membership_change WHERE farm_id=? ORDER BY id", Long.class, farmId);

    mvc.perform(get("/api/v1/farms/{farmId}/members/changes", farmId).with(authentication(principal(owner))))
      .andExpect(status().isOk()).andExpect(jsonPath("entries.length()").value(30))
      .andExpect(jsonPath("nextBeforeId").value(ids.get(1)));
    mvc.perform(get("/api/v1/farms/{farmId}/members/changes", farmId).param("beforeId", ids.get(1).toString())
        .with(authentication(principal(owner))))
      .andExpect(status().isOk()).andExpect(jsonPath("entries.length()").value(1))
      .andExpect(jsonPath("entries[0].id").value(ids.get(0))).andExpect(jsonPath("nextBeforeId").isEmpty());
  }

  @Test
  void assignRejectsInvalidRequestsWithoutChangingMemberships() throws Exception {
    assertThat(assign(owner, partner.email(), "UNKNOWN")).isEqualTo(400);
    assertThat(assign(owner, owner.email(), "WORKER")).isEqualTo(400);
    assertThat(assign(owner, UUID.randomUUID() + "@example.com", "WORKER")).isEqualTo(404);
    int withoutCsrf = mvc.perform(put("/api/v1/farms/{farmId}/members", farmId).with(authentication(principal(owner)))
        .contentType("application/json").content(json.writeValueAsBytes(Map.of("email", partner.email(), "role", "WORKER"))))
      .andReturn().getResponse().getStatus();
    assertThat(withoutCsrf).isEqualTo(403);
    assertThat(queries.values("SELECT role FROM farm_membership WHERE farm_id=?", String.class, farmId))
      .containsExactly("ADMIN", "ADMIN");
  }

  @Test
  void assignRollsBackAndReleasesTheFarmWhenTheWriteFails() throws Exception {
    // A spied Spring Data proxy has no real method to call, so a plain repository performs the write.
    var writer = new JpaRepositoryFactory(entityManager).getRepository(FarmMembershipRepository.class);
    doAnswer(invocation -> {
      writer.upsertRole(invocation.getArgument(0), invocation.getArgument(1), invocation.getArgument(2));
      throw new IllegalStateException("Failure after membership write");
    }).when(memberships).upsertRole(farmId, partner.id(), AuthDtos.Role.WORKER.name());

    assertThatThrownBy(() -> assign(owner, partner.email(), "WORKER"))
      .hasRootCauseMessage("Failure after membership write");
    assertThat(roleOf(partner)).isEqualTo("ADMIN");
    assertThat(queries.values("SELECT id FROM farm_membership_change WHERE farm_id=?", Long.class, farmId)).isEmpty();
    assertThat(assign(owner, partner.email(), "SUPERVISOR")).isEqualTo(200);
    assertThat(roleOf(partner)).isEqualTo("SUPERVISOR");
  }

  @Test
  void lockFarmExcludesCompetingWritersButAllowsTaskForeignKeyChecks() {
    new TransactionTemplate(transactions).executeWithoutResult(outer -> {
      assertThat(farms.lockIdForUpdate(farmId)).contains(farmId);
      independentTransaction().executeWithoutResult(inner -> {
        // PostgreSQL checks the task's farm foreign key with KEY SHARE.
        assertThat(queries.values("SELECT id FROM farm WHERE id=? FOR KEY SHARE NOWAIT", Long.class, farmId))
          .containsExactly(farmId);
        assertThat(queries.values("SELECT id FROM farm WHERE id=? FOR NO KEY UPDATE SKIP LOCKED", Long.class, farmId))
          .isEmpty();
      });
    });
  }

  @Test
  void saveBudgetRejectsAdminDemotedBeforeTheFarmLock() throws Exception {
    doAnswer(invocation -> {
      invocation.callRealMethod();
      demotePartner();
      return null;
    }).when(access).requireAdmin(farmId);

    var request = Map.of("farmId", farmId, "month", "2026-11", "amount", 50);
    int status = mvc.perform(put("/api/v1/finances/budget").with(authentication(principal(partner))).with(csrf())
        .contentType("application/json").content(json.writeValueAsBytes(request)))
      .andReturn().getResponse().getStatus();
    assertThat(status).isEqualTo(403);
    assertThat(queries.values("SELECT farm_id FROM farm_monthly_budget WHERE farm_id=?", Long.class, farmId)).isEmpty();
  }

  @Test
  void createCrewRejectsManagerDemotedBeforeTheFarmLock() throws Exception {
    doAnswer(invocation -> {
      invocation.callRealMethod();
      demotePartner();
      return null;
    }).when(access).require(farmId, true);

    var request = Map.of("farmId", farmId, "name", "Crew QA", "memberIds", List.of(owner.id()));
    int status = mvc.perform(post("/api/v1/workforce/crews").with(authentication(principal(partner))).with(csrf())
        .contentType("application/json").content(json.writeValueAsBytes(request)))
      .andReturn().getResponse().getStatus();
    assertThat(status).isEqualTo(403);
    assertThat(queries.values("SELECT id FROM workforce_crew WHERE farm_id=?", Long.class, farmId)).isEmpty();
  }

  private void demotePartner() {
    independentTransaction().executeWithoutResult(status ->
      memberships.upsertRole(farmId, partner.id(), AuthDtos.Role.WORKER.name()));
  }

  private TransactionTemplate independentTransaction() {
    var independent = new TransactionTemplate(transactions);
    independent.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    return independent;
  }

  private List<Integer> assignTogether(Callable<Integer> first, Callable<Integer> second) throws Exception {
    // Let both requests observe ADMIN before either can change a membership.
    var authorized = new CyclicBarrier(2);
    var checks = new AtomicInteger();
    doAnswer(invocation -> {
      invocation.callRealMethod();
      if (checks.incrementAndGet() <= 2) {
        authorized.await(10, TimeUnit.SECONDS);
      }
      return null;
    }).when(access).requireAdmin(farmId);

    var workers = Executors.newFixedThreadPool(2);
    try {
      var firstResponse = workers.submit(first);
      var secondResponse = workers.submit(second);
      return List.of(firstResponse.get(15, TimeUnit.SECONDS), secondResponse.get(15, TimeUnit.SECONDS));
    } finally {
      workers.shutdownNow();
    }
  }

  private int changeAccess(AuthDtos.User actor, AuthDtos.User member, String action) throws Exception {
    return mvc.perform(post("/api/v1/farms/{farmId}/members/{userId}/{action}", farmId, member.id(), action)
        .with(authentication(principal(actor))).with(csrf())).andReturn().getResponse().getStatus();
  }

  private int readFarm(AuthDtos.User user) throws Exception {
    return mvc.perform(get("/api/v1/farms/{farmId}", farmId).with(authentication(principal(user))))
      .andReturn().getResponse().getStatus();
  }

  private List<Long> memberIds(boolean includeSuspended) throws Exception {
    var body = mvc.perform(get("/api/v1/farms/{farmId}/members", farmId).param("includeSuspended", String.valueOf(includeSuspended))
      .with(authentication(principal(owner)))).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
    return json.readTree(body).findValues("userId").stream().map(JsonNode::asLong).toList();
  }

  private int saveCrew(long crew, long version, List<Long> members) throws Exception {
    return mvc.perform(patch("/api/v1/workforce/crews/{crew}", crew).with(authentication(principal(owner))).with(csrf())
        .contentType("application/json")
        .content(json.writeValueAsBytes(Map.of("version", version, "name", "Crew " + crew, "memberIds", members))))
      .andReturn().getResponse().getStatus();
  }

  private List<Long> crewMemberIds(long crew) throws Exception {
    var body = mvc.perform(get("/api/v1/workforce").param("farmId", String.valueOf(farmId)).param("date", "2026-01-05")
      .with(authentication(principal(owner)))).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
    for (var saved : json.readTree(body).get("crews")) {
      if (saved.get("id").asLong() == crew) return StreamSupport.stream(saved.get("memberIds").spliterator(), false).map(JsonNode::asLong).toList();
    }
    throw new AssertionError("The crew is missing");
  }

  private List<Long> activeAdmins() {
    return queries.values("SELECT user_id FROM farm_membership WHERE farm_id=? AND role='ADMIN' AND status='ACTIVE'",
      Long.class, farmId);
  }

  private List<String> recordedChanges() {
    return queries.values("""
      SELECT concat(action, ' ', coalesce(previous_role, 'null'), ' ', role) FROM farm_membership_change WHERE farm_id=? ORDER BY id
      """, String.class, farmId);
  }

  private UsernamePasswordAuthenticationToken principal(AuthDtos.User user) {
    return UsernamePasswordAuthenticationToken.authenticated(user, null, List.of());
  }

  private String roleOf(AuthDtos.User user) {
    return queries.value("SELECT role FROM farm_membership WHERE farm_id=? AND user_id=?",
      String.class, farmId, user.id());
  }

  private AuthDtos.User registerUser() {
    return users.register(new AuthDtos.RegisterRequest("Member", UUID.randomUUID() + "@example.com", "test-password-123"));
  }

  private int assign(AuthDtos.User actor, String email, String role) throws Exception {
    return mvc.perform(put("/api/v1/farms/{farmId}/members", farmId).with(authentication(principal(actor))).with(csrf())
        .contentType("application/json").content(json.writeValueAsBytes(Map.of("email", email, "role", role))))
      .andReturn().getResponse().getStatus();
  }
}
