package com.yourco.agro.monitoring;

import com.yourco.agro.monitoring.CropMonitoringRecordRepository.DailyHarvest;
import com.yourco.agro.persistence.JpaSql;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

@SpringBootTest
@Transactional
class HarvestForecastPostgresTest {
  @Autowired JpaSql queries;
  @Autowired CropMonitoringRecordRepository records;

  @Test
  void findDailyHarvestScopesActualCutDatesByFarmCropAndUnitAndPreservesZero() {
    long farmId = queries.insert("INSERT INTO farm(name) VALUES ('Finca de proyección')");
    long otherFarmId = queries.insert("INSERT INTO farm(name) VALUES ('Otra finca')");
    long fieldId = createField(farmId);
    long otherFieldId = createField(otherFarmId);
    long blockId = queries.insert("""
      INSERT INTO block(field_id, code, geom) SELECT id, 'B1', geom FROM field WHERE id = ?
      """, fieldId);
    queries.execute("""
      INSERT INTO crop_monitoring_record
        (field_id, block_id, record_type, recorded_at, created_by_user_id, actual_harvest_date,
         crop, yield_unit, harvested_quantity, estimated_yield, rejected_quantity)
      VALUES
        (?, NULL, 'HARVEST', now(), 1, '2026-01-04', 'Banano', 'kg', 50, NULL, NULL),
        (?, NULL, 'HARVEST', now(), 1, '2026-01-05', 'Banano', 'kg', 10, 80, 2),
        (NULL, ?, 'HARVEST', now(), 1, '2026-01-05', ' banana ', 'KG', 15, 90, 4),
        (?, NULL, 'HARVEST', now(), 1, '2026-01-05', 'Plátano', 'kg', 50, NULL, NULL),
        (?, NULL, 'HARVEST', now(), 1, '2026-01-05', 'Banano', 't', 50, NULL, NULL),
        (?, NULL, 'HARVEST', now(), 1, '2026-01-05', 'Banano', 'kg', 50, NULL, NULL),
        (?, NULL, 'CROP_CYCLE', now(), 1, '2026-01-05', 'Banano', 'kg', 50, NULL, NULL),
        (?, NULL, 'HARVEST', now(), 1, '2026-01-06', 'Banano', 'kg', NULL, 50, NULL),
        (?, NULL, 'HARVEST', now(), 1, '2026-01-07', 'Banano', 'kg', 'NaN', NULL, NULL),
        (?, NULL, 'HARVEST', now(), 1, '2026-01-08', 'Banano', 'kg', 'Infinity', NULL, NULL),
        (?, NULL, 'HARVEST', now(), 1, '2026-01-11', 'Banano', 'kg', 0, NULL, NULL),
        (?, NULL, 'HARVEST', now(), 1, '2026-01-12', 'Banano', 'kg', 50, NULL, NULL)
      """, fieldId, fieldId, blockId, fieldId, fieldId, otherFieldId, fieldId, fieldId, fieldId, fieldId, fieldId, fieldId);

    var monday = LocalDate.of(2026, 1, 5);
    var dailyHarvest = records.findDailyHarvest(farmId, List.of("banano", "banana"), "kg",
      monday, monday.plusDays(6));

    assertThat(dailyHarvest).extracting(DailyHarvest::getHarvestDate, DailyHarvest::getQuantity)
      .containsExactly(tuple(monday, 25.0), tuple(monday.plusDays(6), 0.0));
  }

  private long createField(long farmId) {
    return queries.insert("""
      INSERT INTO field(farm_id, name, geom)
      VALUES (?, 'Campo QA', ST_MakeEnvelope(-74.11, 10.5, -74.1, 10.51, 4326))
      """, farmId);
  }
}
