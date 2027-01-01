package com.yourco.agro.farm.repo;

import com.yourco.agro.farm.entity.Block;
import jakarta.persistence.LockModeType;
import org.locationtech.jts.geom.Polygon;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface BlockRepository extends JpaRepository<Block, Long> {
  // Deleting a block cascades to these records or leaves them without a location.
  String HAS_HISTORY = """
    (exists (select 1 from CropCycle c where c.blockId = b.id)
      or exists (select 1 from CropMonitoringRecord m where m.block.id = b.id)
      or exists (select 1 from PhytosanitaryInspection i where i.blockId = b.id)
      or exists (select 1 from SoilAnalysis a where a.blockId = b.id)
      or exists (select 1 from IrrigationSector s where s.blockId = b.id)
      or exists (select 1 from PreventiveMeasureAssignment p where p.blockId = b.id)
      or exists (select 1 from FarmTask t where t.blockId = b.id)
      or exists (select 1 from IrrigationInfrastructure n where n.blockId = b.id)
      or exists (select 1 from SensorReading d where d.device.block.id = b.id)
      or exists (select 1 from SensorAlert a where a.blockId = b.id
        or a.ruleId in (select l.id from AlertRule l where l.block.id = b.id))
      or exists (select 1 from FarmFinancialEntry x where x.blockId = b.id)
      or exists (select 1 from FieldEvent e left join e.row r where e.block.id = b.id or r.block.id = b.id))
    """;

  String HAS_ACCOUNTED_TREATMENT = """
    exists (select 1 from InspectionTreatment t join PhytosanitaryInspection i on i.id = t.inspectionId
      where i.blockId = b.id and t.operationId is not null)
    """;

  @Query("select count(b) > 0 from Block b where b.id = :blockId and " + HAS_ACCOUNTED_TREATMENT)
  boolean hasAccountedTreatment(@Param("blockId") Long blockId);

  @Query("select count(b) > 0 from Block b where b.field.id = :fieldId and " + HAS_ACCOUNTED_TREATMENT)
  boolean hasFieldAccountedTreatment(@Param("fieldId") Long fieldId);

  @Query("select count(b) > 0 from Block b where b.id = :blockId and " + HAS_HISTORY)
  boolean hasHistory(@Param("blockId") Long blockId);

  @Query("select count(b) > 0 from Block b where b.field.id = :fieldId and " + HAS_HISTORY)
  boolean hasFieldBlockHistory(@Param("fieldId") Long fieldId);

  // Creating and reshaping rows takes this lock.
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select b from Block b where b.id = :blockId")
  Optional<Block> lockById(@Param("blockId") Long blockId);

  @Query("select b.field.id from Block b where b.id = :blockId")
  Optional<Long> findFieldId(@Param("blockId") Long blockId);

  @Query("""
    select a.coverageGeom from FertilizationApplication a join FertilizationPlan p on p.id = a.planId
    where p.blockId = :blockId and a.coverageGeom is not null
    """)
  List<Polygon> findFertilizationZones(@Param("blockId") Long blockId);

  @Query("select count(b) > 0 from Block b where b.field.id = :fieldId and lower(trim(b.code)) = lower(cast(:code as String))")
  boolean existsInField(@Param("fieldId") Long fieldId, @Param("code") String code);

  List<Block> findByField_Id(Long fieldId);
  List<Block> findByField_Farm_IdInOrderByIdAsc(Collection<Long> farmIds);
}
