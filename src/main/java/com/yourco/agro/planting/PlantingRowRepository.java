package com.yourco.agro.planting;

import com.yourco.agro.farm.entity.RowLine;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

interface PlantingRowRepository extends Repository<RowLine, Long> {
  RowLine getReferenceById(Long rowId);

  @Query("select case when count(r) > 0 then true else false end from RowLine r where r.id = :rowId and r.block.id = :blockId")
  boolean isRowInBlock(@Param("rowId") Long rowId, @Param("blockId") Long blockId);
}
