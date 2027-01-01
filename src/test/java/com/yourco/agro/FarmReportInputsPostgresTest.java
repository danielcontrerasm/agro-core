package com.yourco.agro;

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

import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class FarmReportInputsPostgresTest {
  @Autowired MockMvc mvc;
  @Autowired JpaSql queries;
  @Autowired UserService users;

  private AuthDtos.User worker;
  private long farmId;
  private long fieldId;
  private long northId;
  private long southId;

  @BeforeEach
  void seed() {
    worker = register();
    farmId = farm(worker);
    fieldId = field(farmId);
    northId = block(fieldId, "N");
    southId = block(fieldId, "S");
  }

  @Test
  void nutritionReportAddsTheAppliedQuantityByProductAndUnit() throws Exception {
    long urea = plan(northId, "{\"product\":\"Urea\",\"doseUnit\":\"KG_HA\"}");
    long sameUrea = plan(southId, "{\"product\":\" UREA \",\"doseUnit\":\"G_PLANT\"}");
    long liquid = plan(southId, "{\"product\":\"Urea\",\"doseUnit\":\"L_HA\"}");
    long withoutUnit = plan(southId, "{\"product\":\"Abono\"}");
    // March runs from midnight to midnight in Colombia, five hours behind UTC.
    application(urea, northId, "2026-03-01T05:00:00Z", "10.5");
    application(sameUrea, southId, "2026-04-01T04:59:59Z", "4");
    application(liquid, southId, "2026-03-10T15:00:00Z", "7");
    application(withoutUnit, southId, "2026-03-11T15:00:00Z", "2");
    application(urea, northId, "2026-03-01T04:59:59Z", "30");
    application(urea, northId, "2026-04-01T05:00:00Z", "100");
    var outsider = register();
    long foreignBlockId = block(field(farm(outsider)), "X");
    application(plan(foreignBlockId, "{\"product\":\"Urea\",\"doseUnit\":\"KG_HA\"}"), foreignBlockId, "2026-03-10T15:00:00Z", "500");

    march("nutrition-report", worker).andExpect(status().isOk())
      .andExpect(jsonPath("$.previousFrom").value("2026-01-29"))
      .andExpect(jsonPath("$.products", hasSize(3)))
      .andExpect(jsonPath("$.products[*].product", contains("Abono", "Urea", "Urea")))
      .andExpect(jsonPath("$.products[0].unit").value(nullValue()))
      .andExpect(jsonPath("$.products[1].unit").value("L"))
      .andExpect(jsonPath("$.products[2].unit").value("kg"))
      .andExpect(jsonPath("$.products[2].current.applications").value(2))
      .andExpect(jsonPath("$.products[2].current.quantity").value(14.5))
      .andExpect(jsonPath("$.products[2].previous.applications").value(1))
      .andExpect(jsonPath("$.products[2].previous.quantity").value(30.0))
      .andExpect(jsonPath("$.blocks[*].blockCode", contains("N", "S", "S", "S")))
      .andExpect(jsonPath("$.blocks[0].fieldName").value("Campo QA"))
      .andExpect(jsonPath("$.blocks[0].use.quantity").value(10.5));

    march("nutrition-report", worker, "blockId", northId).andExpect(status().isOk())
      .andExpect(jsonPath("$.products", hasSize(1)))
      .andExpect(jsonPath("$.products[0].current.quantity").value(10.5));
    march("nutrition-report", worker, "fieldId", field(farmId)).andExpect(status().isOk())
      .andExpect(jsonPath("$.products", empty())).andExpect(jsonPath("$.blocks", empty()));
    march("nutrition-report", worker, "blockId", foreignBlockId).andExpect(status().isNotFound());
    march("nutrition-report", outsider).andExpect(status().isForbidden());
  }

  @Test
  void inventoryReportAddsTheMovementsOfThePeriodToTheCurrentStock() throws Exception {
    long productId = product(farmId, "UREA", 20);
    long lotId = lot(farmId, productId, 12, null);
    lot(farmId, productId, 50, FarmBusinessDate.today().minusDays(1).toString());
    product(farmId, "SIN-MOVIMIENTO", 0);
    movement(farmId, lotId, "IN", "40", "2026-03-01T05:00:00Z", null);
    movement(farmId, lotId, "OUT", "5", "2026-04-01T04:59:59Z", null);
    // An application counts on the day it happened, even if it was recorded later.
    movement(farmId, lotId, "OUT", "3", "2026-04-20T15:00:00Z", "2026-03-31");
    movement(farmId, lotId, "OUT", "9", "2026-03-10T15:00:00Z", "2026-02-28");
    movement(farmId, lotId, "IN", "100", "2026-04-01T05:00:00Z", null);
    var outsider = register();
    long foreignFarmId = farm(outsider);
    movement(foreignFarmId, lot(foreignFarmId, product(foreignFarmId, "AJENO", 0), 1, null), "IN", "700", "2026-03-10T15:00:00Z", null);

    march("inventory-report", worker).andExpect(status().isOk())
      .andExpect(jsonPath("$.products[*].code", contains("SIN-MOVIMIENTO", "UREA")))
      .andExpect(jsonPath("$.products[0].entries").value(0))
      .andExpect(jsonPath("$.products[0].lowStock").value(false))
      .andExpect(jsonPath("$.products[1].unit").value("kg"))
      .andExpect(jsonPath("$.products[1].entries").value(40.0))
      .andExpect(jsonPath("$.products[1].exits").value(8.0))
      .andExpect(jsonPath("$.products[1].previousEntries").value(0))
      .andExpect(jsonPath("$.products[1].previousExits").value(9.0))
      .andExpect(jsonPath("$.products[1].available").value(12.0))
      .andExpect(jsonPath("$.products[1].minimum").value(20.0))
      .andExpect(jsonPath("$.products[1].lowStock").value(true));
    march("inventory-report", outsider).andExpect(status().isForbidden());
  }

  @Test
  void bothReportsRequireASessionAndRejectInvalidPeriods() throws Exception {
    for (String report : List.of("nutrition-report", "inventory-report")) {
      String path = "/api/v1/analytics/" + report;
      mvc.perform(get(path).param("farmId", String.valueOf(farmId))).andExpect(status().isUnauthorized());
      period(path, "2026-03-31", "2026-03-31").andExpect(status().isOk());
      period(path, "2026-04-01", "2026-03-31").andExpect(status().isBadRequest());
      period(path, "2025-03-31", "2026-04-01").andExpect(status().isOk());
      period(path, "2025-03-31", "2026-04-02").andExpect(status().isBadRequest());
      period(path, "2026-02-30", "2026-03-31").andExpect(status().isBadRequest());
    }
  }

  private ResultActions period(String path, String from, String until) throws Exception {
    return mvc.perform(get(path).param("farmId", String.valueOf(farmId)).param("from", from).param("until", until)
      .with(authentication(UsernamePasswordAuthenticationToken.authenticated(worker, null, List.of()))));
  }

  private ResultActions march(String report, AuthDtos.User user, Object... filter) throws Exception {
    var request = get("/api/v1/analytics/" + report).param("farmId", String.valueOf(farmId))
      .param("from", "2026-03-01").param("until", "2026-03-31")
      .with(authentication(UsernamePasswordAuthenticationToken.authenticated(user, null, List.of())));
    if (filter.length == 2) request.param(filter[0].toString(), filter[1].toString());
    return mvc.perform(request);
  }

  private AuthDtos.User register() {
    return users.register(new AuthDtos.RegisterRequest("Insumos QA", "inputs-" + UUID.randomUUID() + "@example.com", "test-password-123"));
  }

  private long farm(AuthDtos.User member) {
    long id = queries.insert("INSERT INTO farm(name) VALUES ('Insumos QA')");
    queries.execute("INSERT INTO farm_membership VALUES (?,?,'WORKER')", id, member.id());
    return id;
  }

  private long field(long farmId) {
    return queries.insert("INSERT INTO field(farm_id,name,geom) VALUES (?,'Campo QA',ST_MakeEnvelope(-75,4,-74.9,4.1,4326))", farmId);
  }

  private long block(long fieldId, String code) {
    return queries.insert("INSERT INTO block(field_id,code,crop,geom,area_ha) SELECT id,?,'Banano',geom,2 FROM field WHERE id=?", code, fieldId);
  }

  private long plan(long blockId, String details) {
    long analysisId = queries.insert("INSERT INTO soil_analysis(created_by,block_id,sampled_on,details) VALUES (?,?,DATE '2026-01-01','{}')", worker.id(), blockId);
    return queries.insert("INSERT INTO fertilization_plan(block_id,analysis_id,created_by,total_quantity,status,details) VALUES (?,?,?,1000,'APPROVED',?)",
      blockId, analysisId, worker.id(), details);
  }

  private void application(long planId, long blockId, String occurredAt, String quantity) {
    long eventId = queries.insert("INSERT INTO field_event(event_type,occurred_at,created_by_user_id,block_id) VALUES ('FERTILIZER_APPLICATION',CAST(? AS TIMESTAMPTZ),?,?)",
      occurredAt, worker.id(), blockId);
    queries.insert("INSERT INTO fertilization_application(plan_id,event_id,quantity,created_by,details) VALUES (?,?,CAST(? AS NUMERIC),?,'{}')",
      planId, eventId, quantity, worker.id());
  }

  private long product(long farmId, String code, int minimum) {
    return queries.insert("INSERT INTO inventory_product(farm_id,code,name,category,unit,minimum) VALUES (?,?,?,'Fertilizantes','kg',?)", farmId, code, code, minimum);
  }

  private long lot(long farmId, long productId, int balance, String expiresOn) {
    return queries.insert("INSERT INTO inventory_lot(farm_id,product_id,code,balance,unit_cost_cop,expires_on) VALUES (?,?,?,?,100,CAST(? AS DATE))",
      farmId, productId, UUID.randomUUID().toString(), balance, expiresOn);
  }

  private void movement(long farmId, long lotId, String direction, String quantity, String createdAt, String appliedOn) {
    queries.insert("""
      INSERT INTO inventory_movement(farm_id,lot_id,request_id,direction,quantity,balance_after,created_at,created_by_user_id,applied_on,unit_cost_cop,cost_cop)
      VALUES (?,?,?,?,CAST(? AS NUMERIC),500,CAST(? AS TIMESTAMPTZ),?,CAST(? AS DATE),CASE WHEN CAST(? AS DATE) IS NULL THEN NULL ELSE 1 END,
        CASE WHEN CAST(? AS DATE) IS NULL THEN NULL ELSE 1 END)
      """, farmId, lotId, UUID.randomUUID(), direction, quantity, createdAt, worker.id(), appliedOn, appliedOn, appliedOn);
  }
}
