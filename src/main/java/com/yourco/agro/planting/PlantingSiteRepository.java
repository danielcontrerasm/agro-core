package com.yourco.agro.planting;

import com.yourco.agro.farm.entity.Block;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

/** Farm, block and soil facts that planting decisions read without owning them. */
interface PlantingSiteRepository extends Repository<Block, Long> {
  Block getReferenceById(Long blockId);

  @Query("select b.areaHa from Block b where b.id = :blockId")
  Optional<Double> findAreaHa(@Param("blockId") Long blockId);

  @Query("select f.region from Farm f where f.id = :farmId")
  Optional<String> findFarmRegion(@Param("farmId") Long farmId);

  @Query("select s.blockId from SoilAnalysis s where s.id = :analysisId")
  Optional<Long> findSoilAnalysisBlockId(@Param("analysisId") Long analysisId);
}
