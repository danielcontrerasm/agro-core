package com.yourco.agro.events;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yourco.agro.auth.AuthDtos;
import com.yourco.agro.auth.UserService;
import com.yourco.agro.persistence.JpaSql;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class EventPostgresTest {
  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;
  @Autowired UserService users;
  @Autowired JpaSql queries;
  @Autowired EntityManager entityManager;
  @Autowired EntityManagerFactory factory;

  @Test
  void deleteRemovesAnUntracedEventAndKeepsTheEventJsonWithoutTheObservationVersion() throws Exception {
    var user = users.register(new AuthDtos.RegisterRequest("Event operator", UUID.randomUUID() + "@example.com", "test-password-123"));
    var login = UsernamePasswordAuthenticationToken.authenticated(user, null, List.of());
    var farm = create("farms", Map.of("name", "Event deletion farm"), login);
    var polygon = Map.of("coordinates", List.of(List.of(List.of(-74.1, 10.5), List.of(-74.11, 10.5), List.of(-74.11, 10.51))));
    var field = create("fields", Map.of("farmId", farm.get("id").asLong(), "name", "North", "polygon", polygon), login);
    var block = create("blocks", Map.of("fieldId", field.get("id").asLong(), "code", "A", "polygon", polygon), login);
    var event = create("events", Map.of("eventType", "IRRIGATION_EVENT", "occurredAt", "2026-10-16T12:00:00Z",
      "blockId", block.get("id").asLong()), login);
    assertThat(event.has("legacyObservationVersion")).isFalse();

    mvc.perform(delete("/api/v1/events/" + event.get("id").asLong()).with(authentication(login)).with(csrf()))
      .andExpect(status().isOk());

    mvc.perform(get("/api/v1/events").param("farmId", farm.get("id").asText()).with(authentication(login)))
      .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
  }

  @Test
  void searchReturnsOnlyTheEventsOfTheUsersFarmsWithTheirLocation() throws Exception {
    var login = register();
    var north = farmWithRow(login);
    var south = farmWithRow(login);
    var foreign = farmWithRow(register());
    long blockEvent = blockEvent(north);
    long rowEvent = observation(north.rowId(), 2);
    long southEvent = observation(south.rowId(), 1);
    observation(foreign.rowId(), 5);
    blockEvent(foreign);

    var all = read("/api/v1/events", login);
    assertThat(all.findValuesAsText("eventType")).hasSize(3);
    assertThat(List.of(all.get(0).get("id").asLong(), all.get(1).get("id").asLong(), all.get(2).get("id").asLong()))
      .containsExactly(blockEvent, rowEvent, southEvent);
    assertThat(all.get(0).at("/block/field/farm/id").asLong()).isEqualTo(north.farmId());
    assertThat(all.get(0).get("row").isNull()).isTrue();
    assertThat(all.get(1).at("/row/block/field/farm/id").asLong()).isEqualTo(north.farmId());

    assertThat(read("/api/v1/events?farmId=" + north.farmId(), login)).hasSize(2);
    assertThat(read("/api/v1/events?rowId=" + south.rowId(), login)).hasSize(1);
    mvc.perform(get("/api/v1/events").param("farmId", Long.toString(foreign.farmId())).with(authentication(login)))
      .andExpect(status().isForbidden());
    assertThat(read("/api/v1/events", register())).isEmpty();
  }

  @Test
  void diseaseLayerSummarizesOnlyTheRowsOfTheUsersFarms() throws Exception {
    var login = register();
    var north = farmWithRow(login);
    var south = farmWithRow(login);
    var foreign = farmWithRow(register());
    observation(north.rowId(), 2);
    observation(north.rowId(), 4);
    observation(south.rowId(), 1);
    observation(foreign.rowId(), 5);

    var features = read("/api/v1/map/rows/disease", login).get("features");
    assertThat(features).hasSize(2);
    var properties = features.get(0).get("properties");
    assertThat(properties.get("rowId").asLong()).isEqualTo(north.rowId());
    assertThat(properties.get("rowCode").asText()).isEqualTo("S-1");
    assertThat(properties.get("maxSeverity").asInt()).isEqualTo(4);
    assertThat(properties.get("countObservations").asInt()).isEqualTo(2);
    assertThat(features.get(0).at("/geometry/coordinates")).hasSize(2);

    assertThat(read("/api/v1/map/rows/disease?farmId=" + south.farmId(), login).get("features")).hasSize(1);
    mvc.perform(get("/api/v1/map/rows/disease").param("farmId", Long.toString(foreign.farmId())).with(authentication(login)))
      .andExpect(status().isForbidden());
    assertThat(read("/api/v1/map/rows/disease", register()).get("features")).isEmpty();
  }

  @Test
  void eventsAndDiseaseLayerRunTheSameNumberOfQueriesWhenTheHistoryGrows() throws Exception {
    var login = register();
    var farm = farmWithRow(login);
    observation(farm.rowId(), 2);
    long fewForEvents = countQueries("/api/v1/events", login);
    long fewForDisease = countQueries("/api/v1/map/rows/disease", login);

    var foreign = farmWithRow(register());
    for (int index = 2; index <= 5; index++) {
      observation(addRow(farm.blockId(), "S-" + index), 3);
      observation(addRow(foreign.blockId(), "S-" + index), 3);
    }

    assertThat(countQueries("/api/v1/events", login)).isEqualTo(fewForEvents);
    assertThat(countQueries("/api/v1/map/rows/disease", login)).isEqualTo(fewForDisease);
  }

  private record Location(long farmId, long blockId, long rowId) {}

  private UsernamePasswordAuthenticationToken register() {
    var user = users.register(new AuthDtos.RegisterRequest("Event reader", UUID.randomUUID() + "@example.com", "test-password-123"));
    return UsernamePasswordAuthenticationToken.authenticated(user, null, List.of());
  }

  private Location farmWithRow(UsernamePasswordAuthenticationToken login) {
    long farmId = queries.insert("INSERT INTO farm(name) VALUES ('Finca de eventos')");
    queries.execute("INSERT INTO farm_membership VALUES (?,?,'WORKER')", farmId, ((AuthDtos.User) login.getPrincipal()).id());
    long fieldId = queries.insert(
      "INSERT INTO field(farm_id,name,geom) VALUES (?,'Norte',ST_MakeEnvelope(-75,4,-74.9,4.1,4326))", farmId);
    long blockId = queries.insert(
      "INSERT INTO block(field_id,code,crop,geom) SELECT id,'A','Banano',geom FROM field WHERE id=?", fieldId);
    return new Location(farmId, blockId, addRow(blockId, "S-1"));
  }

  private long addRow(long blockId, String code) {
    return queries.insert("""
      INSERT INTO row_line(block_id,row_code,geom)
      VALUES (?,?,ST_GeomFromText('LINESTRING(-75 4,-74.9 4.1)',4326))
      """, blockId, code);
  }

  private long blockEvent(Location location) {
    return queries.insert("""
      INSERT INTO field_event(event_type,occurred_at,created_by_user_id,block_id)
      SELECT 'HANDLING_EVENT',now(),user_id,? FROM farm_membership WHERE farm_id=?
      """, location.blockId(), location.farmId());
  }

  private long observation(long rowId, int severity) {
    long eventId = queries.insert("""
      INSERT INTO field_event(event_type,occurred_at,created_by_user_id,row_id)
      SELECT 'SCOUTING_OBSERVATION',now(),m.user_id,r.id FROM row_line r JOIN block b ON b.id=r.block_id
      JOIN field f ON f.id=b.field_id JOIN farm_membership m ON m.farm_id=f.farm_id WHERE r.id=?
      """, rowId);
    queries.execute("INSERT INTO observation_detail(event_id,severity) VALUES (?,?)", eventId, severity);
    return eventId;
  }

  private long countQueries(String path, UsernamePasswordAuthenticationToken login) throws Exception {
    var statistics = factory.unwrap(SessionFactory.class).getStatistics();
    statistics.setStatisticsEnabled(true);
    entityManager.flush();
    entityManager.clear();
    statistics.clear();
    read(path, login);
    return statistics.getPrepareStatementCount();
  }

  private JsonNode read(String path, UsernamePasswordAuthenticationToken login) throws Exception {
    return json.readTree(mvc.perform(get(path).with(authentication(login)))
      .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
  }

  private JsonNode create(String resource, Map<String, ?> payload, UsernamePasswordAuthenticationToken login) throws Exception {
    var result = mvc.perform(post("/api/v1/" + resource).with(authentication(login)).with(csrf())
        .contentType("application/json").content(json.writeValueAsString(payload)))
      .andExpect(status().isOk()).andReturn();
    return json.readTree(result.getResponse().getContentAsString());
  }
}
