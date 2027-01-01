package com.yourco.agro.analytics;

import com.yourco.agro.analytics.BlockSheetDtos.BlockProfile;
import com.yourco.agro.analytics.BlockSheetDtos.Cycle;
import com.yourco.agro.farm.entity.Block;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.List;

interface BlockSheetRepository extends Repository<Block, Long> {
  @Query("""
    select new com.yourco.agro.analytics.BlockSheetDtos$BlockProfile(
      b.id, b.code, f.name, b.crop, b.variety, b.areaHa, count(r), sum(r.plantsEstimated))
    from Block b join b.field f left join RowLine r on r.block.id = b.id
    where b.id = :blockId
    group by b.id, b.code, f.name, b.crop, b.variety, b.areaHa
    """)
  BlockProfile findProfile(@Param("blockId") Long blockId);

  @Query("""
    select new com.yourco.agro.analytics.BlockSheetDtos$Cycle(
      c.id, c.code, c.crop, c.variety, c.status, c.currentStage, r.rowCode, c.plannedPlantingFrom, c.plannedPlantingTo,
      c.plantedOn, c.expectedHarvestOn, c.closedOn)
    from CropCycle c left join RowLine r on r.id = c.rowId
    where c.blockId = :blockId
    order by coalesce(c.plantedOn, c.plannedPlantingFrom) desc nulls last, c.id desc
    """)
  List<Cycle> findCycles(@Param("blockId") Long blockId);
}
