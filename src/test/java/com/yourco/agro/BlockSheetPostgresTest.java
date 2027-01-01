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
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class BlockSheetPostgresTest {
  @Autowired MockMvc mvc;
  @Autowired JpaSql queries;
  @Autowired UserService users;

  private AuthDtos.User worker;
  private long farmId;
  private long fieldId;
  private long blockId;

  @BeforeEach
  void seed() {
    worker = register();
    farmId = farm(worker);
    fieldId = field(farmId);
    blockId = block(fieldId, "N");
  }

  @Test
  void blockSheetShowsOnlyTheRecordsOfTheBlock() throws Exception {
    long otherBlockId = block(fieldId, "S");
    row(blockId, "R-1", 100);
    row(blockId, "R-2", 50);
    row(otherBlockId, "R-9", 999);
    cycle(blockId, "ANTERIOR", "CLOSED", "2024-02-01", "2025-01-10");
    cycle(blockId, "ACTUAL", "ACTIVE", "2025-03-01", null);
    cycle(otherBlockId, "AJENO", "ACTIVE", "2026-01-01", null);
    soilAnalysis(blockId, "2025-01-10", "SOIL", "LAB-VIEJO");
    soilAnalysis(blockId, "2026-01-10", "SOIL", "LAB-1");
    soilAnalysis(blockId, "2026-02-10", "FOLIAR", "LAB-FOLIAR");
    soilAnalysis(otherBlockId, "2026-03-10", "SOIL", "LAB-AJENO");
    inspection(blockId);
    sector(blockId, "Sector norte");
    sector(otherBlockId, "Sector ajeno");

    request(farmId, blockId, worker).andExpect(status().isOk())
      .andExpect(jsonPath("$.farmId").value(farmId))
      .andExpect(jsonPath("$.block.blockCode").value("N"))
      .andExpect(jsonPath("$.block.fieldName").value("Campo QA"))
      .andExpect(jsonPath("$.block.areaHa").value(2.0))
      .andExpect(jsonPath("$.block.rows").value(2))
      .andExpect(jsonPath("$.block.plantsEstimated").value(150))
      .andExpect(jsonPath("$.healthStatus").value("ACTIVE_FINDINGS"))
      .andExpect(jsonPath("$.cycles[*].code", contains("ACTUAL", "ANTERIOR")))
      .andExpect(jsonPath("$.cycles[1].closedOn").value("2025-01-10"))
      .andExpect(jsonPath("$.soilAnalysis.reference").value("LAB-1"))
      .andExpect(jsonPath("$.soilAnalysis.sampledOn").value("2026-01-10"))
      .andExpect(jsonPath("$.soilAnalysis.results[0].nutrient").value("PH"))
      .andExpect(jsonPath("$.soilAnalysis.results[0].value").value(5.8))
      .andExpect(jsonPath("$.soilAnalysis.interpretations[0].status").value("UNKNOWN"))
      .andExpect(jsonPath("$.irrigationSectors[*].name", contains("Sector norte")))
      .andExpect(jsonPath("$.irrigationSectors[0].condition").value("UNCONFIGURED"))
      .andExpect(jsonPath("$.irrigationSectors[0].latest.value").value(28));
  }

  @Test
  void aBlockWithoutRecordsHasAnEmptySheet() throws Exception {
    request(farmId, blockId, worker).andExpect(status().isOk())
      .andExpect(jsonPath("$.block.rows").value(0))
      .andExpect(jsonPath("$.block.plantsEstimated").value(nullValue()))
      .andExpect(jsonPath("$.healthStatus").value("NO_RECENT_INSPECTION"))
      .andExpect(jsonPath("$.cycles", empty()))
      .andExpect(jsonPath("$.irrigationSectors", empty()))
      .andExpect(jsonPath("$.soilAnalysis").value(nullValue()));
  }

  @Test
  void blockSheetRejectsOutsidersAndHidesTheBlocksOfAnotherFarm() throws Exception {
    var outsider = register();
    long foreignBlockId = block(field(farm(outsider)), "X");

    mvc.perform(get("/api/v1/analytics/block-sheet").param("farmId", String.valueOf(farmId)).param("blockId", String.valueOf(blockId)))
      .andExpect(status().isUnauthorized());
    request(farmId, blockId, outsider).andExpect(status().isForbidden());
    request(farmId, foreignBlockId, worker).andExpect(status().isNotFound());
    request(farmId, Long.MAX_VALUE, worker).andExpect(status().isNotFound());
  }

  private ResultActions request(long farmId, long blockId, AuthDtos.User user) throws Exception {
    return mvc.perform(get("/api/v1/analytics/block-sheet").param("farmId", String.valueOf(farmId))
      .param("blockId", String.valueOf(blockId))
      .with(authentication(UsernamePasswordAuthenticationToken.authenticated(user, null, List.of()))));
  }

  private AuthDtos.User register() {
    return users.register(new AuthDtos.RegisterRequest("Ficha QA", "sheet-" + UUID.randomUUID() + "@example.com", "test-password-123"));
  }

  private long farm(AuthDtos.User member) {
    long id = queries.insert("INSERT INTO farm(name) VALUES ('Ficha QA')");
    queries.execute("INSERT INTO farm_membership VALUES (?,?,'WORKER')", id, member.id());
    return id;
  }

  private long field(long farmId) {
    return queries.insert("INSERT INTO field(farm_id,name,geom) VALUES (?,'Campo QA',ST_MakeEnvelope(-75,4,-74.9,4.1,4326))", farmId);
  }

  private long block(long fieldId, String code) {
    return queries.insert("INSERT INTO block(field_id,code,crop,geom,area_ha) SELECT id,?,'Banano',geom,2 FROM field WHERE id=?", code, fieldId);
  }

  private void row(long blockId, String code, int plants) {
    queries.insert("""
      INSERT INTO row_line(block_id,row_code,geom,plants_estimated)
      VALUES (?,?,ST_GeomFromText('LINESTRING(-75 4,-74.99 4)',4326),?)
      """, blockId, code, plants);
  }

  private void cycle(long blockId, String code, String status, String plantedOn, String closedOn) {
    queries.insert("""
      INSERT INTO crop_cycle(created_by,block_id,code,crop,variety,status,current_stage,planted_on,closed_on)
      VALUES (?,?,?,'Banano','Cavendish',?,'VEGETATIVE',CAST(? AS DATE),CAST(? AS DATE))
      """, worker.id(), blockId, code, status, plantedOn, closedOn);
  }

  private void soilAnalysis(long blockId, String sampledOn, String sampleType, String reference) {
    queries.insert("INSERT INTO soil_analysis(created_by,block_id,sampled_on,details) VALUES (?,?,CAST(? AS DATE),?)", worker.id(), blockId, sampledOn, """
      {"sampleType":"%s","sampledOn":"%s","laboratory":"Laboratorio QA","reference":"%s","depthCm":20,
       "results":[{"nutrient":"PH","value":5.8,"unit":"PH","method":"Agua"}]}
      """.formatted(sampleType, sampledOn, reference));
  }

  private void inspection(long blockId) {
    queries.insert("""
      INSERT INTO phytosanitary_inspection(block_id,problem_code,inspected_at,inspected_plants,affected_plants,symptoms,
        severity_percent,severity_method,next_visit,created_by_user_id)
      VALUES (?,'SIGATOKA',now()-interval '1 day',10,1,'Manchas',10,'Visual',?,?)
      """, blockId, FarmBusinessDate.today().plusDays(5), worker.id());
  }

  private void sector(long blockId, String name) {
    long sectorId = queries.insert("INSERT INTO irrigation_sector(block_id,created_by,details) VALUES (?,?,?)", blockId, worker.id(),
      "{\"name\":\"" + name + "\",\"unit\":\"VWC_PERCENT\",\"areaHa\":2,\"depthCm\":30,\"maxAgeHours\":24}");
    queries.insert("""
      INSERT INTO irrigation_measurement(sector_id,created_by,recorded_at,details)
      SELECT ?,?,now(),'{"value":28,"unit":"VWC_PERCENT","depthCm":30,"instrument":"TDR","recordedAt":"'
        ||to_char(now() AT TIME ZONE 'UTC','YYYY-MM-DD"T"HH24:MI:SS"Z"')||'"}'
      """, sectorId, worker.id());
  }
}
