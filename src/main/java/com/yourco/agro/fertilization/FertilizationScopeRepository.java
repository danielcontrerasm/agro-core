package com.yourco.agro.fertilization;

import com.yourco.agro.farm.entity.Block;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

/** Reads the block, inspection and event data that fertilization plans and applications depend on. */
interface FertilizationScopeRepository extends Repository<Block, Long> {
  @Query("select b.areaHa from Block b where b.id = :blockId")
  Optional<Double> findBlockAreaHa(@Param("blockId") long blockId);

  @Query("""
    select new com.yourco.agro.fertilization.FertilizationScopeRepository$BlockCrop(b.crop, b.variety, b.field.farm.id)
    from Block b where b.id = :blockId
    """)
  Optional<BlockCrop> findBlockCrop(@Param("blockId") long blockId);

  Block getReferenceById(Long blockId);

  @Query("""
    select new com.yourco.agro.fertilization.FertilizationScopeRepository$InspectionScope(i.blockId, i.canceledAt)
    from PhytosanitaryInspection i where i.id = :inspectionId
    """)
  Optional<InspectionScope> findInspection(@Param("inspectionId") long inspectionId);

  record BlockCrop(String crop, String variety, Long farmId) {
  }

  record InspectionScope(Long blockId, Instant canceledAt) {
  }
}
