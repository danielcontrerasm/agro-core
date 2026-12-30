package com.yourco.agro.monitoring;

import com.yourco.agro.planting.CropCycle;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

/** Reads the crop cycles that a monitoring record may be linked to. */
interface MonitoringCycleRepository extends Repository<CropCycle, Long> {
  String CYCLE_MATCH = """
    select new com.yourco.agro.monitoring.MonitoringCycleRepository$CycleMatch(
      c.id, b.field.id, c.blockId, c.rowId, c.crop, c.variety, c.expectedHarvestOn)
    from CropCycle c join Block b on b.id = c.blockId
    """;

  @Query(CYCLE_MATCH + " where c.blockId = :blockId and c.status not in ('CANCELED', 'CLOSED') order by c.id desc")
  List<CycleMatch> findOpenBlockCycles(@Param("blockId") Long blockId);

  @Query(CYCLE_MATCH + " where c.id = :cycleId")
  List<CycleMatch> findCycle(@Param("cycleId") Long cycleId);

  record CycleMatch(Long id, Long fieldId, Long blockId, Long rowId, String crop, String variety,
                    LocalDate expectedHarvestOn) {}
}
