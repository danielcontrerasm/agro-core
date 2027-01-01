package com.yourco.agro;

import com.yourco.agro.auth.AuthController;
import com.yourco.agro.auth.AuthDtos;
import com.yourco.agro.auth.UserService;
import com.yourco.agro.farm.FarmBusinessDate;
import com.yourco.agro.persistence.JpaSql;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/** Calls every endpoint of every module against stored records to check which farm and role can reach them. */
@SpringBootTest
@AutoConfigureMockMvc
class FarmAccessPostgresTest {
  /** The least privileged role that may call an endpoint on a record that is not assigned to the caller. */
  private enum Role { WORKER, AGRONOMIST, SUPERVISOR, ADMIN }

  /** In target, #record is an id of the farm under test and @record is the same resource of the caller's other farm. */
  private record Call(Role role, String method, String target, String body) {}

  private static final Pattern RECORD = Pattern.compile("(?<!\\w)([#@])(\\w+)");
  private static final String POLYGON = "{\"coordinates\":[[[-74.1,10.5],[-74.11,10.5],[-74.11,10.51]]]}";
  private static final String CATALOG_RANGES = "\"ranges\":[{\"nutrient\":\"N\",\"unit\":\"PERCENT\",\"method\":\"Kjeldahl\",\"lowerBound\":1,\"upperBound\":2}]";
  private static final List<Call> CALLS = Stream.of(
    farmCalls(), eventCalls(), telemetryCalls(), taskCalls(), administrationCalls(), inspectionCalls(), laboratoryCalls(),
    fertilizationCalls(), plantingCalls(), irrigationCalls(), preventionCalls()).flatMap(List::stream).toList();

  /** Each one addresses the caller's farm and refers to a record of the farm under test. */
  private static final List<Call> MIXED_CALLS = mixedCalls();

  /** Reads without a farm. They answer with the records of every farm that the caller may see. */
  private static final List<String> UNSCOPED_READS = List.of("/farms", "/fields", "/blocks", "/rows", "/events", "/monitoring-records",
      "/inspections", "/map/rows/disease", "/analytics/map", "/tasks", "/sensors", "/alerts");

  /** Reads that reject a call without a farm. */
  private static final List<String> FARM_REQUIRED_READS = List.of("/events/history", "/inspection-focuses", "/analytics/dashboard",
      "/analytics/water-usage", "/irrigation", "/fertilization", "/planting", "/preventive-measures", "/preventive-assignments");

  /** Reads of the caller's farm filtered by a record of the farm under test, with the status that each one answers. */
  private static final Map<String, Integer> MIXED_READS = Map.of(
      "/events?farmId=@farm&blockId=#block", 403,
      "/events?farmId=@farm&rowId=#row", 403,
      "/monitoring-records?farmId=@farm&fieldId=#field", 403,
      "/monitoring-records?farmId=@farm&blockId=#block", 403,
      "/inspections?farmId=@farm&blockId=#block", 403,
      "/inspection-focuses?farmId=@farm&blockId=#block", 200,
      "/planting-calendars/suggestions?farmId=@farm&cropId=#crop", 400);

  @Autowired MockMvc mvc;
  @Autowired JpaSql queries;
  @Autowired UserService users;
  @Autowired PlatformTransactionManager transactions;
  @Autowired @Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping handlers;

  private FarmRecords farm;
  private FarmRecords otherFarm;

  @BeforeEach
  void createTwoFarms() {
    farm = new FarmRecords(queries, "Ajena-" + UUID.randomUUID(), register().id());
    otherFarm = new FarmRecords(queries, "Propia-" + UUID.randomUUID(), register().id());
  }

  @Test
  void everyFarmEndpointIsCovered() throws Exception {
    var covered = new ArrayList<String>();
    for (var call : CALLS) {
      var request = toRequest(call).buildRequest(mvc.getDispatcherServlet().getServletContext());
      covered.add(describe((HandlerMethod) handlers.getHandler(request).getHandler()));
    }
    var farmEndpoints = handlers.getHandlerMethods().values().stream()
      .filter(handler -> handler.getBeanType().getPackageName().startsWith("com.yourco.agro"))
      .filter(handler -> handler.getBeanType() != AuthController.class)
      .map(FarmAccessPostgresTest::describe)
      // They take no farm: one creates it and the other lists the caller's own farms.
      .filter(name -> !List.of("FarmController.create", "FarmController.list").contains(name))
      .toList();
    assertThat(covered).containsAll(farmEndpoints);
  }

  @Test
  void anotherFarmAdministratorCannotReachAnyRecordByItsId() {
    var outsider = user(otherFarm.owner);
    assertThat(CALLS.stream().map(call -> describe(call, attempt(call, outsider)))
      .filter(result -> !result.endsWith(" 403"))).isEmpty();
  }

  @Test
  void ownerReadsEveryRecordUsedToCheckTheIsolation() {
    var owner = user(farm.owner);
    assertThat(CALLS.stream().filter(call -> call.method().equals("GET"))
      .map(call -> describe(call, attempt(call, owner)))
      .filter(result -> !result.endsWith(" 200"))).isEmpty();
  }

  @Test
  void eachRoleReachesOnlyItsEndpoints() {
    var failures = new ArrayList<String>();
    for (var role : Role.values()) {
      var member = register();
      farm.addMember(member.id(), role.name());
      for (var call : CALLS) {
        boolean denied = attempt(call, member).getStatus() == 403;
        boolean shouldBeDenied = role.compareTo(call.role()) < 0;
        if (denied != shouldBeDenied) failures.add(role + (denied ? " cannot " : " can ") + call.method() + " " + call.target());
      }
    }
    assertThat(failures).isEmpty();
  }

  @Test
  void recordsOfTwoFarmsCannotBeCombinedEvenByTheAdministratorOfBoth() {
    farm.addMember(otherFarm.owner, "ADMIN");
    var administrator = user(otherFarm.owner);
    var failures = new ArrayList<String>();
    for (var call : MIXED_CALLS) {
      var mixed = attempt(call, administrator);
      if (!List.of(400, 403, 404, 409).contains(mixed.getStatus())) failures.add("Mixed " + describe(call, mixed));
      // The same call within one farm has to work. Otherwise the rejection would not prove anything.
      var sameFarm = new Call(call.role(), call.method(), call.target().replace('#', '@'),
        call.body() == null ? null : call.body().replace('#', '@'));
      var accepted = attempt(sameFarm, administrator);
      if (accepted.getStatus() >= 300) failures.add("Same farm " + describe(sameFarm, accepted));
    }
    assertThat(failures).isEmpty();
  }

  @Test
  void listsWithoutAFarmShowOnlyTheFarmsOfTheCaller() throws Exception {
    for (String target : UNSCOPED_READS) {
      var response = attempt(get(target), user(otherFarm.owner));
      assertThat(response.getStatus()).as(target).isEqualTo(200);
      // Showing the caller's own records proves that the list would have shown the others.
      assertThat(response.getContentAsString()).as(target).contains(otherFarm.name).doesNotContain(farm.name);
    }
    for (String target : FARM_REQUIRED_READS) {
      assertThat(attempt(get(target), user(otherFarm.owner)).getStatus()).as(target).isEqualTo(400);
    }
  }

  @Test
  void filtersWithARecordOfAnotherFarmShowNothingFromIt() throws Exception {
    for (var read : MIXED_READS.entrySet()) {
      String target = read.getKey();
      var mixed = attempt(get(target), user(otherFarm.owner));
      assertThat(mixed.getStatus()).as(target).isEqualTo(read.getValue());
      assertThat(mixed.getContentAsString()).as(target).doesNotContain(farm.name);
      assertThat(attempt(get(target.replace('#', '@')), user(otherFarm.owner)).getStatus()).as(target).isEqualTo(200);
    }
  }

  @Test
  void memberWithoutActiveAccessCannotReachAnyRecord() throws Exception {
    for (String status : List.of("SUSPENDED", "REVOKED")) {
      var member = register();
      farm.addMember(member.id(), "ADMIN");
      queries.execute("UPDATE farm_membership SET status=? WHERE farm_id=? AND user_id=?", status, farm.id("farm"), member.id());
      assertThat(CALLS.stream().map(call -> describe(call, attempt(call, member)))
        .filter(result -> !result.endsWith(" 403"))).as(status).isEmpty();
      for (String target : UNSCOPED_READS) {
        var response = attempt(get(target), member);
        assertThat(response.getStatus()).as(status + " " + target).isEqualTo(200);
        assertThat(response.getContentAsString()).as(status + " " + target).doesNotContain(farm.name);
      }
    }
  }

  @Test
  void suspendedMemberReceivesNoNewWorkAndKeepsTheAssignedOne() throws Exception {
    var member = register();
    farm.addMember(member.id(), "WORKER");
    queries.execute("INSERT INTO workforce_crew_member(farm_id, crew_id, user_id) VALUES (?, ?, ?)",
      farm.id("farm"), farm.id("crew"), member.id());
    queries.execute("UPDATE farm_task SET assignee_id=? WHERE id=?", member.id(), farm.id("task"));
    queries.execute("UPDATE farm_membership SET status='SUSPENDED' WHERE farm_id=? AND user_id=?", farm.id("farm"), member.id());

    // An existing resowing would reject a second one before looking at its assignee.
    queries.execute("DELETE FROM planting_resowing WHERE id=?", farm.id("resowing"));

    var owner = user(farm.owner);
    assertThat(attempt(get("/tasks/assignees?farmId=#farm"), owner).getContentAsString())
      .contains("\"userId\":" + farm.owner).doesNotContain("\"userId\":" + member.id());
    assertThat(attempt(get("/workforce?farmId=#farm&date=#today"), owner).getContentAsString()).contains("\"memberIds\":[]");
    assertThat(attempt(get("/tasks?farmId=#farm"), owner).getContentAsString()).contains("\"id\":\"" + farm.id("task") + "\"");
    for (var call : CALLS) {
      boolean assignsWork = call.body() != null && call.body().contains("#member") && !call.target().contains("/tasks/#task");
      if (!assignsWork) continue;
      var toMember = new Call(call.role(), call.method(), call.target(), call.body().replace("#member", member.id().toString()));
      assertThat(attempt(toMember, owner).getStatus()).as(call.target()).isEqualTo(400);
    }
  }

  @Test
  void workerSchedulesPreventiveMeasuresOnlyInTheirOwnName() {
    // Ids up to 127 share cached Long instances, which would hide a comparison by reference.
    queries.value("SELECT setval(pg_get_serial_sequence('app_user', 'id'), greatest(nextval(pg_get_serial_sequence('app_user', 'id')), 1000))", Long.class);
    var worker = register();
    assertThat(worker.id()).isGreaterThan(127);
    farm.addMember(worker.id(), "WORKER");
    String assignment = "{\"templateId\":#template,\"blockId\":#block,\"scheduledFor\":\"#today\",\"assignedToUserId\":%s}";

    assertThat(attempt(call(Role.WORKER, "POST", "/preventive-assignments", assignment.formatted(worker.id())), worker).getStatus())
      .isEqualTo(201);
    assertThat(attempt(call(Role.WORKER, "POST", "/preventive-assignments", assignment.formatted("#member")), worker).getStatus())
      .isEqualTo(403);
  }

  /** Runs the call in a transaction that is always rolled back, so calls do not affect each other. */
  private MockHttpServletResponse attempt(Call call, AuthDtos.User caller) {
    return new TransactionTemplate(transactions).execute(transaction -> {
      transaction.setRollbackOnly();
      try {
        var response = mvc.perform(toRequest(call).with(authentication(
          UsernamePasswordAuthenticationToken.authenticated(caller, null, List.of()))).with(csrf())).andReturn().getResponse();
        response.setCharacterEncoding("UTF-8");
        return response;
      } catch (Exception failure) {
        throw new AssertionError(call.method() + " " + call.target(), failure);
      }
    });
  }

  private MockHttpServletRequestBuilder toRequest(Call call) {
    String target = "/api/v1" + resolve(call.target());
    if (call.method().equals("FILE")) {
      return multipart(target).file(new MockMultipartFile("file", "qa.pdf", "application/pdf", "%PDF-1.4".getBytes(UTF_8)));
    }
    var request = request(HttpMethod.valueOf(call.method()), target);
    return call.body() == null ? request : request.contentType("application/json").content(resolve(call.body()));
  }

  private String resolve(String template) {
    return RECORD.matcher(template).replaceAll(match -> Matcher.quoteReplacement(switch (match.group(2)) {
      case "today" -> FarmBusinessDate.today().toString();
      case "later" -> FarmBusinessDate.today().plusDays(7).toString();
      case "month" -> FarmBusinessDate.today().toString().substring(0, 7);
      case "now" -> Instant.now().minusSeconds(60).toString();
      case "uuid" -> UUID.randomUUID().toString();
      case "polygon" -> POLYGON;
      case "member" -> String.valueOf((match.group(1).equals("#") ? farm : otherFarm).owner);
      default -> (match.group(1).equals("#") ? farm : otherFarm).id(match.group(2)).toString();
    }));
  }

  private AuthDtos.User register() {
    return users.register(new AuthDtos.RegisterRequest("Integrante QA", UUID.randomUUID() + "@example.com", "test-password-123"));
  }

  private static AuthDtos.User user(long id) {
    return new AuthDtos.User(id, "Integrante QA", "qa@example.com");
  }

  private static String describe(HandlerMethod handler) {
    String parameters = Stream.of(handler.getMethodParameters()).map(parameter -> parameter.getParameterType().getSimpleName())
      .collect(Collectors.joining(","));
    String name = handler.getBeanType().getSimpleName() + "." + handler.getMethod().getName();
    return handler.getBeanType().getSimpleName().equals("FarmController") ? name : name + "(" + parameters + ")";
  }

  private static String describe(Call call, MockHttpServletResponse response) {
    return call.method() + " " + call.target() + " " + response.getStatus();
  }

  private static Call get(String target) {
    return new Call(Role.WORKER, "GET", target, null);
  }

  private static Call get(Role role, String target) {
    return new Call(role, "GET", target, null);
  }

  private static Call call(Role role, String method, String target) {
    return new Call(role, method, target, null);
  }

  private static Call call(Role role, String method, String target, String body) {
    return new Call(role, method, target, body);
  }

  private static List<Call> farmCalls() {
    return List.of(
      get("/farms/#farm"),
      call(Role.ADMIN, "DELETE", "/farms/#farm"),
      get(Role.SUPERVISOR, "/farms/#farm/members"),
      call(Role.ADMIN, "PUT", "/farms/#farm/members", "{\"email\":\"nobody@example.com\",\"role\":\"ADMIN\"}"),
      get(Role.SUPERVISOR, "/farms/#farm/members?includeSuspended=true"),
      get(Role.ADMIN, "/farms/#farm/members/changes"),
      call(Role.ADMIN, "POST", "/farms/#farm/members/#member/suspend"),
      call(Role.ADMIN, "POST", "/farms/#farm/members/#member/restore"),
      call(Role.ADMIN, "POST", "/farms/#farm/members/#member/revoke"),
      get("/fields?farmId=#farm"),
      get("/fields/#field"),
      call(Role.SUPERVISOR, "POST", "/fields", "{\"farmId\":#farm,\"name\":\"QA\",\"polygon\":#polygon}"),
      call(Role.SUPERVISOR, "DELETE", "/fields/#field"),
      call(Role.SUPERVISOR, "PUT", "/fields/#field/geometry", "{\"polygon\":#polygon,\"reason\":\"QA\",\"revision\":0}"),
      get("/fields/#field/geometry-changes"),
      get("/blocks?fieldId=#field"),
      get("/blocks/#block"),
      call(Role.SUPERVISOR, "POST", "/blocks", "{\"fieldId\":#field,\"code\":\"QA\",\"polygon\":#polygon}"),
      call(Role.SUPERVISOR, "DELETE", "/blocks/#block"),
      call(Role.SUPERVISOR, "PUT", "/blocks/#block/geometry", "{\"polygon\":#polygon,\"reason\":\"QA\",\"revision\":0}"),
      get("/blocks/#block/geometry-changes"),
      get("/rows?blockId=#block"),
      get("/rows/#row"),
      call(Role.SUPERVISOR, "POST", "/rows",
        "{\"blockId\":#block,\"rowCode\":\"QA\",\"line\":{\"coordinates\":[[-74.101,10.501],[-74.105,10.501]]}}"),
      call(Role.SUPERVISOR, "DELETE", "/rows/#row"),
      call(Role.SUPERVISOR, "PUT", "/rows/#row/geometry",
        "{\"line\":{\"coordinates\":[[-74.101,10.501],[-74.104,10.501]]},\"reason\":\"QA\",\"revision\":0}"),
      get("/rows/#row/geometry-changes"),
      get("/catalog/crops?farmId=#farm"),
      call(Role.AGRONOMIST, "POST", "/catalog/crops", "{\"farmId\":#farm,\"code\":\"nuevo\",\"name\":\"Nuevo\"}"),
      call(Role.AGRONOMIST, "POST", "/catalog/crops/#crop/varieties", "{\"code\":\"nueva\",\"name\":\"Nueva\"}"),
      call(Role.AGRONOMIST, "PUT", "/catalog/crops/#crop", "{\"name\":\"Nuevo\",\"active\":true,\"revision\":0}"),
      call(Role.AGRONOMIST, "PUT", "/catalog/crops/#crop/varieties/#variety", "{\"name\":\"Nueva\",\"active\":true,\"revision\":0}"),
      get("/catalog/crops/#crop/changes"));
  }

  private static List<Call> eventCalls() {
    return List.of(
      get("/events?farmId=#farm"),
      get("/events?blockId=#block"),
      get("/events?rowId=#row"),
      get("/events/history?farmId=#farm"),
      get("/events/#event"),
      call(Role.WORKER, "POST", "/events", "{\"eventType\":\"SCOUTING_OBSERVATION\",\"occurredAt\":\"#now\",\"rowId\":#row}"),
      call(Role.SUPERVISOR, "DELETE", "/events/#event"),
      get("/events/#event/legacy-observation"),
      call(Role.AGRONOMIST, "PATCH", "/events/#event/legacy-observation", "{\"version\":0,\"reason\":\"QA\",\"severity\":2}"),
      get("/map/rows/disease?farmId=#farm"),
      get("/media?eventId=#event"),
      call(Role.WORKER, "POST", "/media", "{\"eventId\":#event,\"kind\":\"IMAGE\",\"s3Key\":\"qa.jpg\"}"),
      get("/photos?eventId=#event"),
      get("/photos?inspectionId=#inspection"),
      get("/photos?inspectionId=#inspection&treatmentId=#treatment"),
      get("/photos?analysisId=#analysis"),
      get("/photos/#photo/content"),
      call(Role.WORKER, "FILE", "/photos?eventId=#event"),
      call(Role.WORKER, "FILE", "/photos?inspectionId=#inspection"),
      call(Role.AGRONOMIST, "FILE", "/photos?analysisId=#analysis"),
      get("/analytics/map?farmId=#farm"),
      get("/analytics/dashboard?farmId=#farm"),
      get("/analytics/water-usage?farmId=#farm"),
      get("/analytics/farm-report?farmId=#farm"),
      get("/analytics/block-sheet?farmId=#farm&blockId=#block"),
      get("/analytics/nutrition-report?farmId=#farm"),
      get("/analytics/inventory-report?farmId=#farm"),
      get("/analytics/harvest-forecasts?farmId=#farm&crop=banano&yieldUnit=kg"),
      get("/monitoring-records?farmId=#farm"),
      get("/monitoring-records?fieldId=#field"),
      get("/monitoring-records?blockId=#block"),
      get("/monitoring-records/#harvest"),
      get("/monitoring-records/#harvest/corrections"),
      call(Role.WORKER, "POST", "/monitoring-records",
        "{\"recordType\":\"HEALTH_OBSERVATION\",\"blockId\":#block,\"recordedAt\":\"#now\"}"),
      call(Role.WORKER, "PATCH", "/monitoring-records/#harvest",
        "{\"recordType\":\"HARVEST\",\"blockId\":#block,\"recordedAt\":\"#now\",\"harvestedQuantity\":11,\"yieldUnit\":\"kg\",\"qualityGrade\":\"A\"}"),
      call(Role.AGRONOMIST, "DELETE", "/monitoring-records/#harvest"));
  }

  private static List<Call> telemetryCalls() {
    return List.of(
      get("/sensors?farmId=#farm"),
      call(Role.SUPERVISOR, "POST", "/sensors", "{\"farmId\":#farm,\"name\":\"QA\",\"deviceKey\":\"#uuid\"}"),
      get("/sensors/#sensor/readings"),
      call(Role.WORKER, "POST", "/sensors/#sensor/readings", "{\"recordedAt\":\"#now\",\"soilMoisture\":25}"),
      call(Role.SUPERVISOR, "POST", "/alert-rules",
        "{\"farmId\":#farm,\"metric\":\"SOIL_MOISTURE\",\"operator\":\"LT\",\"threshold\":20,\"severity\":\"INFO\",\"message\":\"QA\"}"),
      get("/alerts?farmId=#farm"),
      call(Role.WORKER, "POST", "/alerts/#alert/acknowledge"));
  }

  private static List<Call> taskCalls() {
    return List.of(
      get("/tasks?farmId=#farm"),
      get(Role.AGRONOMIST, "/tasks/assignees?farmId=#farm"),
      call(Role.AGRONOMIST, "POST", "/tasks", """
        {"farmId":#farm,"blockId":#block,"assigneeId":#member,"title":"QA","activity":"harvest","date":"#today","time":"08:00",
         "priority":"Alta","instructions":"QA"}"""),
      call(Role.AGRONOMIST, "PATCH", "/tasks/#task", "{\"status\":\"progress\",\"version\":0}"),
      get(Role.AGRONOMIST, "/tasks/#task/changes"),
      call(Role.AGRONOMIST, "POST", "/tasks/#task/changes",
        "{\"date\":\"#later\",\"time\":\"08:00\",\"assigneeId\":#member,\"blockId\":#block,\"reason\":\"QA\",\"version\":0}"),
      call(Role.AGRONOMIST, "POST", "/tasks/#task/cancel", "{\"reason\":\"QA\",\"version\":0}"));
  }

  private static List<Call> administrationCalls() {
    return List.of(
      get("/workforce?farmId=#farm&date=#today"),
      call(Role.SUPERVISOR, "POST", "/workforce/crews", "{\"farmId\":#farm,\"name\":\"QA\",\"memberIds\":[#member]}"),
      call(Role.SUPERVISOR, "PATCH", "/workforce/crews/#crew", "{\"version\":0,\"name\":\"QA\",\"memberIds\":[]}"),
      call(Role.SUPERVISOR, "POST", "/workforce/attendance",
        "{\"farmId\":#farm,\"userId\":#member,\"date\":\"#later\",\"status\":\"PRESENT\",\"hours\":8}"),
      call(Role.SUPERVISOR, "PATCH", "/workforce/attendance/#attendance", "{\"version\":0,\"status\":\"ABSENT\",\"hours\":0}"),
      get("/inventory?farmId=#farm"),
      get("/inventory/movements?farmId=#farm"),
      call(Role.SUPERVISOR, "POST", "/inventory/products",
        "{\"farmId\":#farm,\"code\":\"NUEVO\",\"name\":\"Nuevo\",\"category\":\"QA\",\"unit\":\"kg\",\"minimum\":0}"),
      call(Role.SUPERVISOR, "POST", "/inventory/lots", "{\"farmId\":#farm,\"productId\":#product,\"code\":\"NUEVO\"}"),
      call(Role.SUPERVISOR, "PATCH", "/inventory/lots/#lot/cost", "{\"farmId\":#farm,\"unitCostCop\":5}"),
      call(Role.SUPERVISOR, "POST", "/inventory/movements",
        "{\"farmId\":#farm,\"lotId\":#lot,\"requestId\":\"#uuid\",\"direction\":\"IN\",\"quantity\":1}"),
      call(Role.SUPERVISOR, "POST", "/inventory/adjustments", """
        {"farmId":#farm,"lotId":#lot,"requestId":"#uuid","direction":"IN","quantity":1,"expectedBalance":50,"reason":"QA"}"""),
      get(Role.ADMIN, "/finances?farmId=#farm&month=#month"),
      get(Role.ADMIN, "/finances/report?farmId=#farm"),
      call(Role.ADMIN, "POST", "/finances/entries", """
        {"farmId":#farm,"operationId":"#uuid","entry":{"entryDate":"#today","type":"EXPENSE","category":"LABOR","amount":1,"description":"QA"}}"""),
      call(Role.ADMIN, "PATCH", "/finances/entries/#entry", """
        {"farmId":#farm,"version":0,"entry":{"entryDate":"#today","type":"EXPENSE","category":"LABOR","amount":1,"description":"QA"}}"""),
      get(Role.ADMIN, "/finances/entries/#entry/corrections?farmId=#farm"),
      call(Role.ADMIN, "PUT", "/finances/budget", "{\"farmId\":#farm,\"month\":\"#month\",\"amount\":1}"));
  }

  private static List<Call> inspectionCalls() {
    return List.of(
      get("/phytosanitary-problems?farmId=#farm"),
      call(Role.AGRONOMIST, "POST", "/phytosanitary-problems",
        "{\"farmId\":#farm,\"code\":\"QA-NUEVO\",\"name\":\"QA\",\"category\":\"PEST\"}"),
      call(Role.AGRONOMIST, "PATCH", "/phytosanitary-problems/SIGATOKA",
        "{\"farmId\":#farm,\"name\":\"QA\",\"category\":\"PEST\",\"active\":true}"),
      call(Role.AGRONOMIST, "DELETE", "/phytosanitary-problems/SIGATOKA?farmId=#farm"),
      get("/inspections?farmId=#farm"),
      get("/inspections?blockId=#block"),
      get("/inspections/#inspection"),
      get("/inspections/#inspection/reviews"),
      get("/inspections/#inspection/treatments"),
      get("/inspections/#inspection/evidence"),
      call(Role.WORKER, "POST", "/inspections", """
        {"blockId":#block,"problemCode":"SIGATOKA","inspectedAt":"#now","inspectedPlants":10,"affectedPlants":1,"affectedAreaHa":1,
         "symptoms":"QA","severityPercent":1,"severityMethod":"Visual","nextVisit":"#later"}"""),
      call(Role.AGRONOMIST, "PATCH", "/inspections/#inspection",
        "{\"assessmentStatus\":\"CONFIRMED\",\"resolved\":false,\"reviewNotes\":\"QA\",\"version\":0}"),
      call(Role.AGRONOMIST, "POST", "/inspections/#inspection/cancel", "{\"reason\":\"QA\",\"version\":0}"),
      call(Role.WORKER, "POST", "/inspections/#inspection/treatments", "{\"occurredAt\":\"#now\",\"description\":\"QA\"}"),
      call(Role.WORKER, "POST", "/inspections/#inspection/evidence", "{\"kind\":\"IMAGE\",\"s3Key\":\"qa.jpg\"}"),
      get(Role.AGRONOMIST, "/labeled-inspection-photos?farmId=#farm"),
      get("/inspection-monitoring/plans?farmId=#farm"),
      call(Role.AGRONOMIST, "POST", "/inspection-monitoring/plans",
        "{\"farmId\":#farm,\"blockId\":#block,\"problemCode\":\"MOKO\",\"startDate\":\"#today\",\"intervalDays\":7}"),
      call(Role.AGRONOMIST, "PUT", "/inspection-monitoring/plans/#monitoringPlan",
        "{\"version\":0,\"startDate\":\"#today\",\"intervalDays\":8}"),
      call(Role.AGRONOMIST, "PATCH", "/inspection-monitoring/plans/#monitoringPlan", "{\"version\":0,\"active\":false}"),
      get("/inspection-monitoring/alerts?farmId=#farm"),
      call(Role.AGRONOMIST, "POST", "/inspection-monitoring/alerts/#monitoringAlert/review", "{\"version\":0,\"reviewNotes\":\"QA\"}"),
      get("/inspections/#inspection/treatment-followups"),
      call(Role.AGRONOMIST, "POST", "/inspections/#inspection/treatment-followups", "{\"description\":\"QA\"}"),
      call(Role.WORKER, "POST", "/inspections/#inspection/treatment-followups/#treatmentFollowup/execute",
        "{\"version\":0,\"occurredAt\":\"#now\"}"),
      call(Role.AGRONOMIST, "POST", "/inspections/#inspection/treatment-followups/#treatmentFollowup/verify",
        "{\"version\":0,\"verifiedAt\":\"#now\",\"outcome\":\"EFFECTIVE\",\"notes\":\"QA\"}"),
      get("/inspections/#inspection/visit-work"),
      get(Role.AGRONOMIST, "/inspections/#inspection/visit-work/assignees"),
      get("/inspections/#inspection/visit-work/events/1"),
      call(Role.AGRONOMIST, "POST", "/inspections/#inspection/visit-work/events", """
        {"requestId":"#uuid","version":1,"action":"ASSIGN","assigneeId":#member,"scheduledDate":"#today","scheduledTime":"08:00"}"""),
      get("/farms/#farm/inspection-visit-reminders"),
      call(Role.WORKER, "POST", "/farms/#farm/inspection-visit-reminders/#reminder/read"));
  }

  private static List<Call> laboratoryCalls() {
    String inspection = "/inspections/#inspection";
    return List.of(
      get(inspection + "/focus"),
      get(inspection + "/focus/evolution"),
      get("/inspection-focuses?farmId=#farm"),
      get(inspection + "/focus/revisions/#focusRevision"),
      call(Role.WORKER, "POST", inspection + "/focus/revisions", """
        {"geometry":{"type":"Point","coordinates":[-74.108,10.502]},"captureMethod":"GPS","version":1,"requestId":"#uuid"}"""),
      get(inspection + "/focus/samples"),
      get(inspection + "/focus/samples/#sample"),
      call(Role.WORKER, "POST", inspection + "/focus/samples", """
        {"requestId":"#uuid","reference":"NUEVA","matrix":"Hoja","origin":"Surco","collectedAt":"#now","collectedBy":"QA"}"""),
      call(Role.WORKER, "POST", inspection + "/focus/samples/#sample/custody-events",
        "{\"requestId\":\"#uuid\",\"version\":1,\"type\":\"RECEIVED\",\"occurredAt\":\"#now\",\"recipient\":\"QA\"}"),
      get(inspection + "/focus/samples/#sample/custody-events/1"),
      get(inspection + "/focus/samples/#sample/laboratory-results"),
      call(Role.AGRONOMIST, "POST", inspection + "/focus/samples/#sample/laboratory-results",
        "{\"laboratory\":\"QA\",\"resultOn\":\"#today\",\"outcome\":\"CONFIRMED\",\"requestId\":\"#uuid\"}"),
      get(inspection + "/laboratory-results"),
      get(inspection + "/laboratory-results/#laboratoryResult"),
      call(Role.AGRONOMIST, "POST", inspection + "/laboratory-results", """
        {"sampleReference":"QA","laboratory":"QA","sampledOn":"#today","resultOn":"#today","outcome":"CONFIRMED"}"""),
      call(Role.AGRONOMIST, "PUT", inspection + "/laboratory-results/#laboratoryResult/sample", "{\"sampleId\":#sample}"),
      call(Role.AGRONOMIST, "FILE", inspection + "/laboratory-results/#laboratoryResult/report"),
      get(inspection + "/laboratory-results/#laboratoryResult/report"),
      get(inspection + "/measurements"),
      get(inspection + "/measurements/#measurement"),
      call(Role.WORKER, "POST", inspection + "/measurements",
        "{\"unit\":\"LEAVES\",\"observedAmount\":1,\"evaluatedAmount\":10,\"method\":\"Otro\"}"),
      get(inspection + "/focus/notices"),
      get(inspection + "/focus/notices/evidence-options"),
      get(inspection + "/focus/notices/#notice"),
      get(inspection + "/focus/notices/#notice/events/1"),
      call(Role.WORKER, "POST", inspection + "/focus/notices", """
        {"requestId":"#uuid","cause":"QA","authority":"ICA","protocol":"QA","protocolVersion":"1","evidence":[]}"""),
      call(Role.AGRONOMIST, "POST", inspection + "/focus/notices/#notice/events",
        "{\"requestId\":\"#uuid\",\"version\":1,\"action\":\"DISMISS\",\"reason\":\"QA\"}"),
      call(Role.SUPERVISOR, "POST", inspection + "/focus/notices/#notice/events",
        "{\"requestId\":\"#uuid\",\"version\":1,\"action\":\"AUTHORIZE\"}"));
  }

  private static List<Call> fertilizationCalls() {
    String plan = "/fertilization/plans/#fertilizationPlan";
    return List.of(
      get("/fertilization?farmId=#farm"),
      get("/fertilization/profiles?farmId=#farm&includeInactive=true"),
      call(Role.AGRONOMIST, "POST", "/fertilization/profiles",
        "{\"farmId\":#farm,\"name\":\"QA\",\"crop\":\"banana\",\"sampleType\":\"SOIL\",\"version\":\"1\",\"source\":\"QA\"," + CATALOG_RANGES + "}"),
      call(Role.AGRONOMIST, "PUT", "/fertilization/profiles/#nutrientProfile",
        "{\"revision\":0,\"name\":\"QA\",\"crop\":\"banana\",\"sampleType\":\"FOLIAR\",\"version\":\"2\",\"source\":\"QA\"," + CATALOG_RANGES + "}"),
      call(Role.AGRONOMIST, "POST", "/fertilization/profiles/#nutrientProfile/deactivate", "{\"revision\":0}"),
      call(Role.AGRONOMIST, "POST", "/fertilization/profiles/#nutrientProfile/activate", "{\"revision\":0}"),
      get("/fertilization/products?farmId=#farm&includeInactive=true"),
      call(Role.AGRONOMIST, "POST", "/fertilization/products",
        "{\"farmId\":#farm,\"code\":\"NUEVO\",\"name\":\"QA\",\"composition\":\"QA\",\"defaultDoseUnit\":\"KG_HA\"}"),
      call(Role.AGRONOMIST, "PUT", "/fertilization/products/#fertilizer",
        "{\"revision\":0,\"code\":\"QA\",\"name\":\"QA\",\"composition\":\"QA\",\"defaultDoseUnit\":\"KG_HA\"}"),
      call(Role.AGRONOMIST, "POST", "/fertilization/products/#fertilizer/deactivate", "{\"revision\":0}"),
      call(Role.AGRONOMIST, "POST", "/fertilization/products/#fertilizer/activate", "{\"revision\":0}"),
      call(Role.WORKER, "POST", "/fertilization/analyses", """
        {"blockId":#block,"sampleType":"SOIL","sampledOn":"#today","laboratory":"QA","reference":"QA","depthCm":20,
         "results":[{"nutrient":"N","value":1,"unit":"PERCENT","method":"Kjeldahl"}]}"""),
      call(Role.AGRONOMIST, "POST", "/fertilization/analyses/#analysis/review", "{\"decision\":\"CONFIRMED\",\"notes\":\"QA\"}"),
      call(Role.SUPERVISOR, "FILE", "/fertilization/analyses/#analysis/report"),
      get("/fertilization/analyses/#analysis/report"),
      call(Role.SUPERVISOR, "POST", "/fertilization/plans", """
        {"blockId":#block,"analysisId":#analysis,"growthStage":"QA","diagnosis":"QA","objective":"QA","product":"QA","composition":"QA",
         "dose":1,"doseUnit":"KG_HA","coverage":1,"method":"QA","scheduledOn":"#today","scheduledTime":"08:00","assigneeId":#member,
         "followUpOn":"#later"}"""),
      call(Role.SUPERVISOR, "POST", plan + "/approve", "{\"version\":0,\"reason\":\"QA\"}"),
      call(Role.SUPERVISOR, "POST", plan + "/cancel", "{\"version\":0,\"reason\":\"QA\"}"),
      call(Role.SUPERVISOR, "POST", plan + "/task"),
      call(Role.SUPERVISOR, "PATCH", plan + "/tasks/#task/assignment", "{\"version\":0,\"assigneeId\":#member}"),
      call(Role.SUPERVISOR, "POST", plan + "/occurrences/#task/reschedule",
        "{\"operationId\":\"#uuid\",\"version\":0,\"scheduledOn\":\"#later\",\"reason\":\"QA\"}"),
      call(Role.SUPERVISOR, "POST", plan + "/occurrences/#task/cancel-balance",
        "{\"operationId\":\"#uuid\",\"version\":0,\"reason\":\"QA\"}"),
      call(Role.SUPERVISOR, "POST", plan + "/applications", """
        {"occurredAt":"#now","quantity":1,"coverage":0.1,"method":"QA","inventoryLotId":#lot,"taskId":#task,"operationId":"#uuid"}"""),
      call(Role.SUPERVISOR, "POST", "/fertilization/applications/#fertilizationApplication/corrections",
        "{\"operationId\":\"#uuid\",\"version\":0,\"quantity\":2,\"reason\":\"QA\"}"),
      get(plan + "/coverage"),
      call(Role.SUPERVISOR, "POST", plan + "/followups", "{\"observations\":\"QA\"}"));
  }

  private static List<Call> plantingCalls() {
    String cycle = "/planting/cycles/#cycle";
    String plan = "/planting/plans/#plantingPlan";
    String calendar = """
      {"farmId":#farm,"region":"Zona QA","cropId":#crop,"seasonName":"Nueva","perennial":true,"preparationLeadDays":0}""";
    return List.of(
      get("/planting?farmId=#farm"),
      get(cycle + "/timeline"),
      call(Role.WORKER, "POST", "/planting/cycles", """
        {"blockId":#block,"code":"NUEVO","crop":"Banano","plannedPlantingFrom":"#today","plannedPlantingTo":"#later"}"""),
      call(Role.WORKER, "POST", cycle + "/site-assessment",
        "{\"previousUse\":\"QA\",\"drainage\":\"QA\",\"floodingRisk\":\"QA\"}"),
      call(Role.AGRONOMIST, "POST", cycle + "/site-assessment/approve", "{\"version\":0,\"reason\":\"QA\"}"),
      call(Role.AGRONOMIST, "POST", cycle + "/site-assessment/reject", "{\"version\":0,\"reason\":\"QA\"}"),
      call(Role.WORKER, "POST", "/planting/material-lots", """
        {"farmId":#farm,"materialType":"COLINO","crop":"Banano","variety":"Cavendish","supplier":"QA","sourceReference":"QA",
         "quantityReceived":1,"healthInspection":"QA"}"""),
      call(Role.AGRONOMIST, "POST", "/planting/material-lots/#material/decision",
        "{\"version\":0,\"status\":\"ACCEPTED\",\"quantityAccepted\":1,\"quantityRejected\":0,\"reason\":\"QA\"}"),
      call(Role.AGRONOMIST, "POST", "/planting/plans", """
        {"cycleId":#cycle,"materialLotId":#material,"plannedAreaHa":1,"plantingSystem":"QA","rowSpacingM":2,"plantSpacingM":2,
         "targetDensityHa":2500,"targetPlants":10,"windowFrom":"#today","windowTo":"#later","responsibleId":#member,"technicalBasis":"QA"}"""),
      call(Role.AGRONOMIST, "POST", plan + "/approve", "{\"version\":0,\"reason\":\"QA\"}"),
      call(Role.AGRONOMIST, "POST", plan + "/cancel", "{\"version\":0,\"reason\":\"QA\"}"),
      call(Role.AGRONOMIST, "POST", plan + "/task"),
      call(Role.AGRONOMIST, "POST", plan + "/executions",
        "{\"executedOn\":\"#today\",\"areaHa\":0.1,\"plantsPlanted\":1,\"plantsRejected\":0}"),
      call(Role.WORKER, "POST", cycle + "/establishment-checks",
        "{\"checkedOn\":\"#today\",\"plantsChecked\":1,\"survivingPlants\":1,\"deadPlants\":0,\"replacedPlants\":0}"),
      call(Role.WORKER, "POST", cycle + "/stages", "{\"stage\":\"VEGETATIVE\",\"observedOn\":\"#today\"}"),
      call(Role.AGRONOMIST, "POST", cycle + "/stages", "{\"stage\":\"CLOSED\",\"observedOn\":\"#today\",\"notes\":\"QA\"}"),
      get(cycle + "/preparation-task"),
      call(Role.AGRONOMIST, "POST", cycle + "/preparation-task", "{\"calendarId\":#calendar,\"responsibleId\":#member}"),
      call(Role.AGRONOMIST, "POST", "/planting/establishment-checks/#establishmentCheck/resowings",
        "{\"responsibleId\":#member,\"scheduledOn\":\"#today\",\"materialLotId\":#material,\"plannedPlants\":1}"),
      get("/planting/resowings/#resowing"),
      call(Role.AGRONOMIST, "POST", "/planting/resowings/#resowing/execution", "{\"executedOn\":\"#today\",\"replantedPlants\":1}"),
      call(Role.AGRONOMIST, "POST", "/planting/resowings/#resowing/verification", "{\"verifiedOn\":\"#today\",\"establishedPlants\":1}"),
      get("/planting-calendars?farmId=#farm"),
      get("/planting-calendars/suggestions?farmId=#farm&cropId=#crop"),
      call(Role.AGRONOMIST, "POST", "/planting-calendars", calendar),
      call(Role.AGRONOMIST, "PUT", "/planting-calendars/#calendar", calendar),
      call(Role.AGRONOMIST, "DELETE", "/planting-calendars/#calendar"));
  }

  private static List<Call> irrigationCalls() {
    String schedule = """
      {"sectorId":#sector,"startDate":"#today","endDate":"#later","scheduledTime":"08:00","recurrenceUnit":"WEEKLY","recurrenceInterval":1,
       "durationMinutes":60,"volumeM3":10,"assigneeId":#member,"justification":"QA","instructions":"QA","version":0}""";
    String recurring = "/irrigation/recurring-schedules/#recurringSchedule";
    String quality = "{\"sourceId\":#waterSource,\"sampledOn\":\"#today\",\"version\":0}";
    String balance = "{\"sectorId\":#sector,\"balanceDate\":\"#today\",\"rainfallMm\":1,\"version\":0}";
    String maintenance = "{\"maintenanceType\":\"PUMP_CHECK\",\"scheduledOn\":\"#today\",\"sectorId\":#sector,\"status\":\"PLANNED\",\"version\":0}";
    String check = "{\"sectorId\":#sector,\"sensorDeviceId\":#sensor,\"checkedOn\":\"#today\",\"calibrationStatus\":\"VALID\",\"version\":0}";
    return List.of(
      get("/irrigation?farmId=#farm"),
      get("/irrigation/plans?farmId=#farm"),
      get("/irrigation/plans/#irrigationPlan"),
      get("/irrigation/executions?farmId=#farm"),
      call(Role.SUPERVISOR, "POST", "/irrigation/sectors", """
        {"blockId":#block,"name":"QA","areaHa":1,"system":"Goteo","waterSource":"Pozo","unit":"VWC_PERCENT","depthCm":30,"maxAgeHours":24,
         "technicalBasis":"QA"}"""),
      call(Role.SUPERVISOR, "POST", "/irrigation/sectors/#sector/thresholds",
        "{\"version\":0,\"lowerBound\":10,\"upperBound\":20,\"maxAgeHours\":24,\"technicalBasis\":\"QA\"}"),
      call(Role.WORKER, "POST", "/irrigation/measurements", """
        {"sectorId":#sector,"recordedAt":"#now","value":20,"unit":"VWC_PERCENT","depthCm":30,"instrument":"QA"}"""),
      call(Role.SUPERVISOR, "POST", "/irrigation/plans", """
        {"sectorId":#sector,"scheduledOn":"#today","scheduledTime":"08:00","durationMinutes":60,"volumeM3":10,"assigneeId":#member,
         "justification":"QA","instructions":"QA"}"""),
      call(Role.SUPERVISOR, "POST", "/irrigation/plans/#irrigationPlan/task"),
      call(Role.SUPERVISOR, "POST", "/irrigation/plans/#irrigationPlan/cancel", "{\"version\":0,\"reason\":\"QA\"}"),
      call(Role.SUPERVISOR, "POST", "/irrigation/plans/#irrigationPlan/reschedule",
        "{\"scheduledOn\":\"#later\",\"scheduledTime\":\"08:00\",\"reason\":\"QA\",\"version\":0}"),
      get("/irrigation/plans/#irrigationPlan/reschedules"),
      call(Role.SUPERVISOR, "POST", "/irrigation/plans/#irrigationPlan/executions", """
        {"startedAt":"2026-01-01T12:00:00Z","endedAt":"2026-01-01T13:00:00Z","interruptionMinutes":0,"volumeMode":"FLOW","flowM3h":1}"""),
      call(Role.SUPERVISOR, "POST", "/irrigation/recurring-schedules", schedule),
      call(Role.SUPERVISOR, "PATCH", recurring, schedule),
      call(Role.SUPERVISOR, "POST", recurring + "/generate"),
      call(Role.SUPERVISOR, "POST", recurring + "/pause", "{\"version\":0,\"reason\":\"QA\"}"),
      call(Role.SUPERVISOR, "POST", recurring + "/resume", "{\"version\":0,\"reason\":\"QA\"}"),
      call(Role.SUPERVISOR, "POST", recurring + "/cancel", "{\"version\":0,\"reason\":\"QA\"}"),
      get(recurring + "/preview"),
      get(recurring + "/history"),
      call(Role.SUPERVISOR, "POST", "/irrigation/water-sources", "{\"farmId\":#farm,\"name\":\"QA\",\"sourceType\":\"WELL\"}"),
      call(Role.SUPERVISOR, "PATCH", "/irrigation/water-sources/#waterSource",
        "{\"name\":\"QA\",\"sourceType\":\"WELL\",\"active\":true,\"version\":0}"),
      call(Role.SUPERVISOR, "POST", "/irrigation/water-sources/#waterSource/quality", quality),
      call(Role.SUPERVISOR, "PATCH", "/irrigation/water-quality/#waterQuality", quality),
      call(Role.SUPERVISOR, "POST", "/irrigation/infrastructure",
        "{\"farmId\":#farm,\"assetType\":\"PUMP\",\"code\":\"NUEVA\",\"status\":\"ACTIVE\"}"),
      call(Role.SUPERVISOR, "PATCH", "/irrigation/infrastructure/#infrastructure",
        "{\"assetType\":\"PUMP\",\"code\":\"NUEVA\",\"status\":\"ACTIVE\",\"version\":0}"),
      call(Role.SUPERVISOR, "POST", "/irrigation/water-balances", balance),
      call(Role.SUPERVISOR, "PATCH", "/irrigation/water-balances/#waterBalance", balance),
      call(Role.SUPERVISOR, "POST", "/irrigation/maintenance", maintenance),
      call(Role.SUPERVISOR, "PATCH", "/irrigation/maintenance/#maintenance", maintenance),
      call(Role.SUPERVISOR, "POST", "/irrigation/sensor-checks", check),
      call(Role.SUPERVISOR, "PATCH", "/irrigation/sensor-checks/#sensorCheck", check));
  }

  private static List<Call> preventionCalls() {
    return List.of(
      get("/preventive-measures?farmId=#farm"),
      call(Role.AGRONOMIST, "POST", "/preventive-measures",
        "{\"farmId\":#farm,\"code\":\"nueva\",\"name\":\"QA\",\"category\":\"OTHER\",\"instructions\":\"QA\"}"),
      call(Role.AGRONOMIST, "PUT", "/preventive-measures/#template",
        "{\"name\":\"QA\",\"category\":\"OTHER\",\"instructions\":\"QA\",\"version\":0}"),
      call(Role.AGRONOMIST, "DELETE", "/preventive-measures/#template"),
      get("/preventive-assignments?farmId=#farm"),
      call(Role.WORKER, "POST", "/preventive-assignments", "{\"templateId\":#template,\"blockId\":#block,\"scheduledFor\":\"#today\"}"),
      // A worker schedules measures only in their own name.
      call(Role.AGRONOMIST, "POST", "/preventive-assignments",
        "{\"templateId\":#template,\"blockId\":#block,\"scheduledFor\":\"#today\",\"assignedToUserId\":#member}"),
      call(Role.WORKER, "PATCH", "/preventive-assignments/#assignment", "{\"status\":\"IN_PROGRESS\",\"version\":0}"),
      call(Role.AGRONOMIST, "PUT", "/preventive-assignments/#assignment/assignee", "{\"assignedToUserId\":#member,\"version\":0}"),
      get("/preventive-assignments/#assignment/assignee-changes"),
      get("/preventive-assignments/#assignment/evidence"),
      call(Role.WORKER, "POST", "/preventive-assignments/#assignment/evidence", "{\"kind\":\"IMAGE\",\"s3Key\":\"qa.jpg\"}"));
  }

  private static List<Call> mixedCalls() {
    String inspection = "/inspections/@inspection";
    String plan = "/fertilization/plans/@fertilizationPlan";
    String check = "{\"sectorId\":@sector,\"sensorDeviceId\":#sensor,\"checkedOn\":\"#today\",\"calibrationStatus\":\"VALID\",\"version\":0}";
    String maintenance = "{\"maintenanceType\":\"PUMP_CHECK\",\"scheduledOn\":\"#today\",\"sectorId\":#sector,\"status\":\"PLANNED\",\"version\":0}";
    return List.of(
      admin("POST", "/sensors", "{\"farmId\":@farm,\"blockId\":#block,\"name\":\"QA\",\"deviceKey\":\"#uuid\"}"),
      admin("POST", "/alert-rules", """
        {"farmId":@farm,"blockId":#block,"metric":"SOIL_MOISTURE","operator":"LT","threshold":20,"severity":"INFO","message":"QA"}"""),
      admin("POST", "/monitoring-records",
        "{\"recordType\":\"HEALTH_OBSERVATION\",\"fieldId\":@field,\"blockId\":#block,\"recordedAt\":\"#now\"}"),
      admin("POST", "/tasks", """
        {"farmId":@farm,"blockId":#block,"assigneeId":@member,"title":"QA","activity":"harvest","date":"#today","time":"08:00",
         "priority":"Alta","instructions":"QA"}"""),
      admin("POST", "/tasks", """
        {"farmId":@farm,"blockId":@block,"assigneeId":#member,"title":"QA","activity":"harvest","date":"#today","time":"08:00",
         "priority":"Alta","instructions":"QA"}"""),
      admin("POST", "/workforce/crews", "{\"farmId\":@farm,\"name\":\"QA\",\"memberIds\":[#member]}"),
      admin("PATCH", "/workforce/crews/@crew", "{\"version\":0,\"name\":\"QA\",\"memberIds\":[#member]}"),
      admin("POST", "/workforce/attendance",
        "{\"farmId\":@farm,\"userId\":#member,\"date\":\"2026-01-05\",\"status\":\"PRESENT\",\"hours\":8}"),
      admin("POST", "/inventory/lots", "{\"farmId\":@farm,\"productId\":#product,\"code\":\"NUEVO\"}"),
      admin("PATCH", "/inventory/lots/#lot/cost", "{\"farmId\":@farm,\"unitCostCop\":5}"),
      admin("POST", "/inventory/movements",
        "{\"farmId\":@farm,\"lotId\":#lot,\"requestId\":\"#uuid\",\"direction\":\"IN\",\"quantity\":1}"),
      admin("POST", "/inventory/adjustments", """
        {"farmId":@farm,"lotId":#lot,"requestId":"#uuid","direction":"IN","quantity":1,"expectedBalance":50,"reason":"QA"}"""),
      admin("GET", "/analytics/block-sheet?farmId=@farm&blockId=#block", null),
      admin("GET", "/analytics/nutrition-report?farmId=@farm&blockId=#block", null),
      admin("GET", "/finances/entries/#entry/corrections?farmId=@farm", null),
      admin("PUT", "/catalog/crops/@crop/varieties/#variety", "{\"name\":\"Nueva\",\"active\":true,\"revision\":0}"),
      admin("PATCH", "/finances/entries/#entry", """
        {"farmId":@farm,"version":0,"entry":{"entryDate":"#today","type":"EXPENSE","category":"LABOR","amount":1,"description":"QA"}}"""),
      admin("POST", "/inspection-monitoring/plans",
        "{\"farmId\":@farm,\"blockId\":#block,\"problemCode\":\"MOKO\",\"startDate\":\"#today\",\"intervalDays\":7}"),
      admin("GET", "/photos?inspectionId=@inspection&treatmentId=#treatment", null),
      admin("POST", inspection + "/treatment-followups/#treatmentFollowup/execute", "{\"version\":0,\"occurredAt\":\"#now\"}"),
      admin("GET", inspection + "/focus/revisions/#focusRevision", null),
      admin("GET", inspection + "/focus/samples/#sample", null),
      admin("GET", inspection + "/focus/samples/#sample/custody-events/1", null),
      admin("GET", inspection + "/focus/samples/#sample/laboratory-results", null),
      admin("GET", inspection + "/laboratory-results/#laboratoryResult", null),
      admin("GET", inspection + "/laboratory-results/#laboratoryResult/report", null),
      admin("PUT", inspection + "/laboratory-results/@laboratoryResult/sample", "{\"sampleId\":#sample}"),
      admin("GET", inspection + "/measurements/#measurement", null),
      admin("GET", inspection + "/focus/notices/#notice", null),
      admin("GET", inspection + "/focus/notices/#notice/events/1", null),
      admin("POST", "/farms/@farm/inspection-visit-reminders/#reminder/read", null),
      admin("POST", "/fertilization/plans", """
        {"blockId":@block,"analysisId":#analysis,"growthStage":"QA","diagnosis":"QA","objective":"QA","product":"QA","composition":"QA",
         "dose":1,"doseUnit":"KG_HA","coverage":1,"method":"QA","scheduledOn":"#today","scheduledTime":"08:00","assigneeId":@member,
         "followUpOn":"#later"}"""),
      admin("PATCH", plan + "/tasks/#task/assignment", "{\"version\":0,\"assigneeId\":@member}"),
      admin("PATCH", plan + "/tasks/@task/assignment", "{\"version\":0,\"assigneeId\":#member}"),
      admin("POST", plan + "/applications", """
        {"occurredAt":"#now","quantity":1,"coverage":0.1,"method":"QA","inventoryLotId":#lot,"taskId":@task,"operationId":"#uuid"}"""),
      admin("POST", "/planting/plans", """
        {"cycleId":@cycle,"materialLotId":#material,"plannedAreaHa":1,"plantingSystem":"QA","rowSpacingM":2,"plantSpacingM":2,
         "targetDensityHa":2500,"targetPlants":10,"windowFrom":"#today","windowTo":"#later","responsibleId":@member,"technicalBasis":"QA"}"""),
      admin("POST", "/planting/cycles/@cycle/establishment-checks", """
        {"checkedOn":"#today","plantsChecked":1,"survivingPlants":1,"deadPlants":0,"replacedPlants":0,"rowId":#row}"""),
      admin("POST", "/planting/cycles/@cycle/preparation-task", "{\"calendarId\":#calendar,\"responsibleId\":@member}"),
      admin("POST", "/planting-calendars", """
        {"farmId":@farm,"region":"Zona QA","cropId":#crop,"seasonName":"Nueva","perennial":true,"preparationLeadDays":0}"""),
      admin("POST", "/irrigation/sectors", """
        {"blockId":@block,"name":"QA","areaHa":1,"system":"Goteo","waterSource":"Pozo","unit":"VWC_PERCENT","depthCm":30,"maxAgeHours":24,
         "technicalBasis":"QA","sensorDeviceId":#freeSensor}"""),
      admin("PATCH", "/irrigation/water-quality/@waterQuality", "{\"sourceId\":#waterSource,\"sampledOn\":\"#today\",\"version\":0}"),
      admin("PATCH", "/irrigation/water-balances/@waterBalance",
        "{\"sectorId\":#sector,\"balanceDate\":\"#today\",\"rainfallMm\":1,\"version\":0}"),
      admin("PATCH", "/irrigation/maintenance/@maintenance", maintenance),
      admin("POST", "/irrigation/sensor-checks", check),
      admin("PATCH", "/irrigation/sensor-checks/@sensorCheck", check),
      admin("POST", "/preventive-assignments", "{\"templateId\":@template,\"blockId\":#block,\"scheduledFor\":\"#today\"}"),
      admin("PUT", "/preventive-assignments/@assignment/assignee", "{\"assignedToUserId\":#member,\"version\":0}"));
  }

  private static Call admin(String method, String target, String body) {
    return new Call(Role.ADMIN, method, target, body);
  }
}
