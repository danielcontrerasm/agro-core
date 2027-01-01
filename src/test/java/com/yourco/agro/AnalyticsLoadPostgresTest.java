package com.yourco.agro;

import com.yourco.agro.auth.AuthDtos;
import com.yourco.agro.auth.UserService;
import com.yourco.agro.persistence.JpaSql;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.GZIPOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Measures the farm listings with one and with five years of synthetic history. The number of queries is the
 * limit that the test enforces. Times and sizes depend on the machine and are only logged.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AnalyticsLoadPostgresTest {
  private static final Logger log = LoggerFactory.getLogger(AnalyticsLoadPostgresTest.class);
  private static final int BLOCKS = 40;
  private static final int WARM_UP_RUNS = 3;
  private static final int MEASURED_RUNS = 5;
  // Measured on December 31, 2026: 11, 12, 2, 47 and 11 queries. The limits leave room for a few more, not for one per record.
  private static final List<Listing> LISTINGS = List.of(new Listing("/planting", 16), new Listing("/fertilization", 16),
    new Listing("/inspections", 6), new Listing("/monitoring-records", BLOCKS + 12), new Listing("/analytics/map", 16));

  @Autowired MockMvc mvc;
  @Autowired JpaSql queries;
  @Autowired UserService users;
  @Autowired EntityManager entityManager;
  @Autowired EntityManagerFactory factory;

  private long userId;
  private long farmId;
  private UsernamePasswordAuthenticationToken session;

  @Test
  void farmListingsKeepTheirQueryLimitWithYearsOfHistory() throws Exception {
    seedFarm();
    seedYear(1);
    var oneYear = measureAll("1 año");
    for (int year = 2; year <= 5; year++) seedYear(year);
    var fiveYears = measureAll("5 años");

    assertThat(fiveYears).isEqualTo(oneYear);
    for (var listing : LISTINGS) {
      assertThat(fiveYears.get(listing.path())).as(listing.path()).isLessThanOrEqualTo(listing.queryLimit());
    }
  }

  private Map<String, Integer> measureAll(String history) throws Exception {
    queries.execute("ANALYZE");
    var queryCounts = new LinkedHashMap<String, Integer>();
    for (var listing : LISTINGS) queryCounts.put(listing.path(), measure(listing.path(), history));
    return queryCounts;
  }

  private int measure(String path, String history) throws Exception {
    for (int run = 0; run < WARM_UP_RUNS; run++) request(path);
    var times = new long[MEASURED_RUNS];
    byte[] body = {};
    for (int run = 0; run < MEASURED_RUNS; run++) {
      long start = System.nanoTime();
      body = request(path);
      times[run] = System.nanoTime() - start;
    }
    int queryCount = (int) factory.unwrap(SessionFactory.class).getStatistics().getPrepareStatementCount();
    Arrays.sort(times);
    log.info("TRA-02 | {} | {} | {} queries | median {} ms, max {} ms | {} kB, {} kB gzip", history, path, queryCount,
      times[MEASURED_RUNS / 2] / 1_000_000, times[MEASURED_RUNS - 1] / 1_000_000, body.length / 1000, gzip(body) / 1000);
    return queryCount;
  }

  /** The persistence context is emptied first, because the test transaction would otherwise answer from memory. */
  private byte[] request(String path) throws Exception {
    var statistics = factory.unwrap(SessionFactory.class).getStatistics();
    statistics.setStatisticsEnabled(true);
    entityManager.clear();
    statistics.clear();
    return mvc.perform(get("/api/v1" + path).param("farmId", String.valueOf(farmId)).with(authentication(session)))
      .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
  }

  private static int gzip(byte[] body) throws Exception {
    var compressed = new ByteArrayOutputStream();
    try (var output = new GZIPOutputStream(compressed)) {
      output.write(body);
    }
    return compressed.size();
  }

  private void seedFarm() {
    var user = users.register(new AuthDtos.RegisterRequest("Carga QA", "load-" + UUID.randomUUID() + "@example.com", "test-password-123"));
    userId = user.id();
    session = UsernamePasswordAuthenticationToken.authenticated(user, null, List.of());
    farmId = queries.insert("INSERT INTO farm(name) VALUES ('Finca QA de carga')");
    queries.execute("INSERT INTO farm_membership VALUES (?,?,'ADMIN')", farmId, userId);
    queries.execute("""
      INSERT INTO field(farm_id,name,geom)
      SELECT ?,'Campo '||n,ST_MakeEnvelope(-75+n*0.01,4,-74.99+n*0.01,4.01,4326) FROM generate_series(1,4) n
      """, farmId);
    queries.execute("""
      INSERT INTO block(field_id,code,crop,geom,area_ha)
      SELECT id,name||'-'||n,'Banano',geom,2 FROM field, generate_series(1,?) n WHERE farm_id=?
      """, BLOCKS / 4, farmId);
    queries.execute("""
      INSERT INTO irrigation_sector(block_id,created_by,created_at,details)
      SELECT b.id,?,now()-interval '6 years','{"name":"Sector","unit":"VWC_PERCENT","areaHa":2,"depthCm":30,"maxAgeHours":24}'
      FROM block b JOIN field f ON f.id=b.field_id WHERE f.farm_id=?
      """, userId, farmId);
    queries.execute("""
      INSERT INTO planting_material_lot(farm_id,material_type,crop,variety,supplier,source_reference,quantity_received,
        quantity_accepted,quantity_rejected,health_inspection,status,created_by)
      SELECT ?,'IN_VITRO','Banano','Cavendish','Vivero QA','Lote '||n,100000,100000,0,'Revisado','ACCEPTED',? FROM generate_series(1,5) n
      """, farmId, userId);
    long productId = queries.insert("""
      INSERT INTO inventory_product(farm_id,code,name,category,unit,minimum) VALUES (?,'FERT-QA','Fertilizante QA','Fertilizantes','kg',0)
      """, farmId);
    queries.insert("INSERT INTO inventory_lot(farm_id,product_id,code,balance,unit_cost_cop) VALUES (?,?,'LOTE-QA',100000,2500)", farmId, productId);
  }

  /** For each block and year: 24 harvests, 24 inspections, 52 moisture readings, one cycle and six fertilization plans. */
  private void seedYear(int yearsAgo) {
    seed("""
      INSERT INTO crop_monitoring_record(record_type,recorded_at,actual_harvest_date,created_by_user_id,field_id,block_id,crop,variety,
        harvested_quantity,estimated_yield,rejected_quantity,yield_unit,quality_grade,growth_stage,notes)
      SELECT 'HARVEST',day,CAST(day AS DATE),author,field_id,id,'Banano','Cavendish',800+mod(id*EXTRACT(DOY FROM day),200),950,20,'kg','A','Cosecha','Corte '||md5(id||':'||day)
      FROM blocks, generate_series(year_start,year_start+interval '350 days',interval '15 days') day
      """, yearsAgo);
    seed("""
      INSERT INTO phytosanitary_inspection(block_id,problem_code,inspected_at,inspected_plants,affected_plants,symptoms,
        severity_percent,severity_method,next_visit,created_by_user_id)
      SELECT id,'SIGATOKA',day,20,2,'Manchas en la hoja cuatro. Muestra '||md5(id||':'||day),10,'Escala visual',CAST(day AS DATE)+15,author
      FROM blocks, generate_series(year_start,year_start+interval '350 days',interval '15 days') day
      """, yearsAgo);
    seed("""
      INSERT INTO irrigation_measurement(sector_id,recorded_at,created_by,details)
      SELECT s.id,day,author,'{"value":28,"unit":"VWC_PERCENT","depthCm":30,"instrument":"TDR","recordedAt":"'
        ||to_char(day AT TIME ZONE 'UTC','YYYY-MM-DD"T"HH24:MI:SS"Z"')||'"}'
      FROM blocks JOIN irrigation_sector s ON s.block_id=blocks.id,
        generate_series(year_start,year_start+interval '360 days',interval '7 days') day
      """, yearsAgo);
    seed("""
      INSERT INTO crop_cycle(block_id,created_by,code,crop,variety,status,current_stage,planned_planting_from,planned_planting_to,planted_on)
      SELECT id,author,'CICLO-'||CAST(year_start AS DATE),'Banano','Cavendish','ACTIVE','VEGETATIVE',CAST(year_start AS DATE),
        CAST(year_start AS DATE)+15,CAST(year_start AS DATE) FROM blocks
      """, yearsAgo);
    seed("""
      INSERT INTO planting_plan(cycle_id,material_lot_id,planned_area_ha,planting_system,row_spacing_m,plant_spacing_m,
        target_density_ha,target_plants,window_from,window_to,responsible_id,technical_basis,status,created_by)
      SELECT c.id,(SELECT MIN(l.id) FROM planting_material_lot l WHERE l.farm_id=blocks.farm_id),2,'Rectangular',3,2,1666,3332,
        c.planned_planting_from,c.planned_planting_to,author,'Criterio del asistente técnico','APPROVED',author
      FROM blocks JOIN crop_cycle c ON c.block_id=blocks.id AND c.planted_on=CAST(year_start AS DATE)
      """, yearsAgo);
    seed("""
      WITH executed AS (
        INSERT INTO field_event(event_type,occurred_at,created_by_user_id,block_id)
        SELECT 'HANDLING_EVENT',year_start+n*interval '1 day',author,id FROM blocks, generate_series(1,3) n RETURNING id,block_id,occurred_at)
      INSERT INTO planting_execution(plan_id,event_id,executed_on,area_ha,material_lot_id,plants_planted,created_by)
      SELECT p.id,e.id,CAST(e.occurred_at AS DATE),0.5,p.material_lot_id,800,author
      FROM executed e JOIN blocks ON blocks.id=e.block_id
      JOIN crop_cycle c ON c.block_id=e.block_id AND c.planted_on=CAST(year_start AS DATE) JOIN planting_plan p ON p.cycle_id=c.id
      """, yearsAgo);
    seed("""
      INSERT INTO soil_analysis(block_id,sampled_on,created_by,details)
      SELECT id,CAST(year_start AS DATE)+n*180,author,'{"sampleType":"SOIL","laboratory":"Laboratorio QA","reference":"LAB-1","results":['
        ||'{"nutrient":"PH","value":5.8,"unit":"PH","method":"Agua"},{"nutrient":"N","value":20,"unit":"MG_KG","method":"Kjeldahl"},'
        ||'{"nutrient":"P","value":14,"unit":"MG_KG","method":"Bray II"},{"nutrient":"K","value":0.4,"unit":"CMOL_KG","method":"Acetato"}]}'
      FROM blocks, generate_series(0,1) n
      """, yearsAgo);
    // Plans and applications store every field that their forms require, with texts of an ordinary length.
    seed("""
      INSERT INTO fertilization_plan(block_id,analysis_id,created_by,total_quantity,status,approved_by,approved_at,decision_reason,
        inventory_product_id,details)
      SELECT id,(SELECT MAX(a.id) FROM soil_analysis a WHERE a.block_id=blocks.id),author,100,'APPROVED',author,year_start,
        'Plan revisado con el análisis vigente',(SELECT MIN(p.id) FROM inventory_product p WHERE p.farm_id=blocks.farm_id),
        '{"blockId":'||id||',"growthStage":"Vegetativo","diagnosis":"Nitrógeno por debajo del rango de referencia del análisis. '||md5(id||':'||n)
        ||'","objective":"Mantener el crecimiento de la plantación","product":"Fertilizante QA","composition":"N 46 %","dose":50,"doseUnit":"KG_HA",'
        ||'"coverage":2,"method":"Aplicación en banda alrededor de la planta","scheduledOn":"'||CAST(year_start+n*interval '60 days' AS DATE)
        ||'","scheduledTime":"08:00:00","assigneeId":'||author||',"followUpOn":"'||CAST(year_start+n*interval '60 days' AS DATE)+20
        ||'","recurrence":"NONE"}'
      FROM blocks, generate_series(0,5) n
      """, yearsAgo);
    seed("""
      INSERT INTO farm_task(farm_id,block_id,assignee_id,created_by_user_id,title,activity,scheduled_date,scheduled_time,priority,status,instructions)
      SELECT blocks.farm_id,p.block_id,author,author,'Fertilización #'||p.id,'fertilization',CAST(year_start AS DATE),TIME '08:00','Media','completed','Plan aprobado'
      FROM fertilization_plan p JOIN blocks ON blocks.id=p.block_id WHERE p.task_id IS NULL
      """, yearsAgo);
    queries.execute("""
      UPDATE fertilization_plan p SET task_id=t.id FROM farm_task t WHERE p.task_id IS NULL AND t.farm_id=? AND t.title='Fertilización #'||p.id
      """, farmId);
    seed("""
      INSERT INTO fertilization_plan_task(plan_id,task_id,occurrence_on)
      SELECT p.id,p.task_id,CAST(year_start AS DATE) FROM fertilization_plan p JOIN blocks ON blocks.id=p.block_id
      WHERE NOT EXISTS (SELECT 1 FROM fertilization_plan_task link WHERE link.plan_id=p.id)
      """, yearsAgo);
    seed("""
      INSERT INTO fertilization_followup(plan_id,observations,reviewed_by)
      SELECT p.id,'Hojas nuevas con color uniforme. Repetir el análisis en la próxima ventana.',author
      FROM fertilization_plan p JOIN blocks ON blocks.id=p.block_id
      WHERE NOT EXISTS (SELECT 1 FROM fertilization_followup f WHERE f.plan_id=p.id)
      """, yearsAgo);
    seed("""
      WITH applied AS (
        INSERT INTO field_event(event_type,occurred_at,created_by_user_id,block_id)
        SELECT 'FERTILIZER_APPLICATION',year_start+n*interval '30 days',author,id FROM blocks, generate_series(0,11) n
        RETURNING id,block_id,occurred_at),
      numbered AS (SELECT a.*,ROW_NUMBER() OVER (PARTITION BY block_id ORDER BY id) position FROM applied a),
      plans AS (SELECT p.id,p.block_id,p.task_id,ROW_NUMBER() OVER (PARTITION BY p.block_id ORDER BY p.id DESC) position
        FROM fertilization_plan p JOIN blocks ON blocks.id=p.block_id)
      INSERT INTO fertilization_application(plan_id,event_id,task_id,quantity,created_by,operation_id,inventory_lot_id,details)
      SELECT p.id,n.id,p.task_id,50,author,gen_random_uuid(),(SELECT MIN(l.id) FROM inventory_lot l WHERE l.farm_id=blocks.farm_id),
        '{"occurredAt":"'||to_char(n.occurred_at AT TIME ZONE 'UTC','YYYY-MM-DD"T"HH24:MI:SS"Z"')
        ||'","quantity":50,"coverage":1,"method":"Aplicación en banda alrededor de la planta","lot":"LOTE-QA","notes":"Suelo húmedo y sin lluvia prevista"}'
      FROM numbered n JOIN plans p ON p.block_id=n.block_id AND p.position=(n.position+1)/2 JOIN blocks ON blocks.id=n.block_id
      """, yearsAgo);
    linkStockAndExpenses();
  }

  /** Each application of the API leaves one stock movement and one expense. */
  private void linkStockAndExpenses() {
    String pending = """
      FROM fertilization_application a JOIN field_event e ON e.id=a.event_id JOIN inventory_lot l ON l.id=a.inventory_lot_id
      WHERE l.farm_id=? AND a.inventory_movement_id IS NULL
      """;
    queries.execute("""
      INSERT INTO inventory_movement(farm_id,lot_id,request_id,direction,quantity,balance_after,created_by_user_id,applied_on,unit_cost_cop,cost_cop)
      SELECT l.farm_id,l.id,a.operation_id,'OUT',a.quantity,100000,a.created_by,CAST(e.occurred_at AS DATE),2500,125000
      """ + pending, farmId);
    queries.execute("""
      INSERT INTO farm_financial_entry(farm_id,block_id,operation_id,entry_date,entry_type,category,amount,description,created_by,updated_by,source_type,source_id)
      SELECT l.farm_id,e.block_id,a.operation_id,CAST(e.occurred_at AS DATE),'EXPENSE','FERTILIZERS',125000,'Fertilización',a.created_by,a.created_by,
        'FERTILIZATION_APPLICATION',a.id
      """ + pending, farmId);
    queries.execute("""
      UPDATE fertilization_application a SET inventory_movement_id=m.id,financial_entry_id=expense.id
      FROM inventory_movement m JOIN farm_financial_entry expense ON expense.operation_id=m.request_id
      WHERE m.farm_id=? AND m.request_id=a.operation_id AND a.inventory_movement_id IS NULL
      """, farmId);
  }

  /** The statement reads the blocks of the farm, their author and the first day of the year from "blocks". */
  private void seed(String statement, int yearsAgo) {
    String blocks = """
      blocks AS (SELECT b.id,b.field_id,f.farm_id,CAST(? AS BIGINT) author,
        date_trunc('day',now())-CAST(? AS INTEGER)*interval '365 days' year_start
        FROM block b JOIN field f ON f.id=b.field_id WHERE f.farm_id=?)""";
    String body = statement.strip();
    String sql = body.startsWith("WITH ") ? "WITH " + blocks + "," + body.substring(5) : "WITH " + blocks + " " + body;
    queries.execute(sql, userId, yearsAgo, farmId);
  }

  private record Listing(String path, int queryLimit) {}
}
