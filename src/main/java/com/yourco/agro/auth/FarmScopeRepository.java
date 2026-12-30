package com.yourco.agro.auth;

import com.yourco.agro.farm.entity.Farm;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

/** Resolves the farm that owns a field, block, row, event or monitoring record. */
public interface FarmScopeRepository extends Repository<Farm, Long> {
  @Query("select f.farm.id from Field f where f.id = :fieldId")
  Optional<Long> findFieldFarmId(@Param("fieldId") Long fieldId);

  @Query("select b.field.farm.id from Block b where b.id = :blockId")
  Optional<Long> findBlockFarmId(@Param("blockId") Long blockId);

  @Query("select r.block.field.farm.id from RowLine r where r.id = :rowId")
  Optional<Long> findRowFarmId(@Param("rowId") Long rowId);

  @Query("""
    select f.farm.id from FieldEvent e
    left join e.row r
    join Block b on b.id = coalesce(e.block.id, r.block.id)
    join b.field f
    where e.id = :eventId
    """)
  Optional<Long> findEventFarmId(@Param("eventId") Long eventId);

  @Query("""
    select f.farm.id from CropMonitoringRecord r
    left join r.block b
    join Field f on f.id = coalesce(r.field.id, b.field.id)
    where r.id = :recordId
    """)
  Optional<Long> findMonitoringRecordFarmId(@Param("recordId") Long recordId);
}
