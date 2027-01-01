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
    seed("""
      INSERT INTO fertilization_plan(block_id,analysis_id,created_by,total_quantity,status,details)
      SELECT id,(SELECT MAX(a.id) FROM soil_analysis a WHERE a.block_id=blocks.id),author,100,'APPROVED',
        '{"scheduledOn":"'||CAST(year_start+n*interval '60 days' AS DATE)||'","product":"Fertilizante QA","unit":"KG","areaHa":2,"method":"SOIL",'
        ||'"technicalBasis":"Recomendación del análisis de suelo","followUpOn":"'||CAST(year_start+n*interval '60 days' AS DATE)+20||'"}'
      FROM blocks, generate_series(0,5) n
      """, yearsAgo);
    seed("""
      WITH applied AS (
        INSERT INTO field_event(event_type,occurred_at,created_by_user_id,block_id)
        SELECT 'FERTILIZER_APPLICATION',year_start+n*interval '30 days',author,id FROM blocks, generate_series(0,11) n
        RETURNING id,block_id,occurred_at),
      numbered AS (SELECT a.*,ROW_NUMBER() OVER (PARTITION BY block_id ORDER BY id) position FROM applied a),
      plans AS (SELECT p.id,p.block_id,ROW_NUMBER() OVER (PARTITION BY p.block_id ORDER BY p.id DESC) position
        FROM fertilization_plan p JOIN blocks ON blocks.id=p.block_id)
      INSERT INTO fertilization_application(plan_id,event_id,quantity,created_by,details)
      SELECT p.id,n.id,50,author,'{"appliedAt":"'||to_char(n.occurred_at AT TIME ZONE 'UTC','YYYY-MM-DD"T"HH24:MI:SS"Z"')
        ||'","quantity":50,"unit":"KG","areaHa":2,"notes":"Aplicación en banda"}'
      FROM numbered n JOIN plans p ON p.block_id=n.block_id AND p.position=(n.position+1)/2 JOIN blocks ON blocks.id=n.block_id
      """, yearsAgo);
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
