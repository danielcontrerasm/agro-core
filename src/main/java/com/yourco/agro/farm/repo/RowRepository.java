package com.yourco.agro.farm.repo;

import com.yourco.agro.farm.entity.RowLine;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface RowRepository extends JpaRepository<RowLine, Long> {
  List<RowLine> findByBlock_Id(Long blockId);
  List<RowLine> findByBlock_Field_Farm_IdInOrderByIdAsc(Collection<Long> farmIds);

  @Query("select count(r) > 0 from RowLine r where r.block.id = :blockId and lower(trim(r.rowCode)) = lower(cast(:rowCode as String))")
  boolean existsInBlock(@Param("blockId") Long blockId, @Param("rowCode") String rowCode);

  // Deleting a row clears it from these records. The establishment checks reject it with their own constraint.
  @Query("""
    select count(r) > 0 from RowLine r where r.id = :rowId
      and (exists (select 1 from FieldEvent e where e.row.id = r.id)
        or exists (select 1 from CropMonitoringRecord m where m.row.id = r.id)
        or exists (select 1 from PhytosanitaryInspection i where i.rowId = r.id)
        or exists (select 1 from CropCycle c where c.rowId = r.id))
    """)
  boolean hasHistory(@Param("rowId") Long rowId);
}
