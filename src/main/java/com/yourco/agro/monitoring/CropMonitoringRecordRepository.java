package com.yourco.agro.monitoring;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

public interface CropMonitoringRecordRepository extends JpaRepository<CropMonitoringRecord, Long> {
  // Quantities in different units cannot be added, so every total keeps its unit.
  @Query("""
    select new com.yourco.agro.monitoring.CropMonitoringRecordRepository$BlockHarvest(
      r.block.id, lower(trim(r.yieldUnit)), coalesce(sum(r.harvestedQuantity), 0.0), coalesce(sum(r.estimatedYield), 0.0))
    from CropMonitoringRecord r
    where r.block.id in :blockIds and r.recordType = com.yourco.agro.monitoring.MonitoringRecordType.HARVEST
    group by r.block.id, lower(trim(r.yieldUnit))
    order by r.block.id, lower(trim(r.yieldUnit))
    """)
  List<BlockHarvest> findHarvestByBlockAndUnit(@Param("blockIds") Collection<Long> blockIds);

  @Query("""
    select new com.yourco.agro.monitoring.CropMonitoringRecordRepository$BlockStage(r.block.id, r.growthStage)
    from CropMonitoringRecord r
    where r.block.id in :blockIds and r.growthStage is not null
      and r.recordType = com.yourco.agro.monitoring.MonitoringRecordType.HARVEST
      and not exists (select 1 from CropMonitoringRecord later
        where later.block.id = r.block.id and later.growthStage is not null
          and later.recordType = com.yourco.agro.monitoring.MonitoringRecordType.HARVEST
          and (later.recordedAt > r.recordedAt or (later.recordedAt = r.recordedAt and later.id > r.id)))
    """)
  List<BlockStage> findLatestHarvestStages(@Param("blockIds") Collection<Long> blockIds);

  record BlockHarvest(Long blockId, String unit, Double harvestedQuantity, Double estimatedYield) {}

  record BlockStage(Long blockId, String growthStage) {}

  interface DailyHarvest {
    LocalDate getHarvestDate();
    Double getQuantity();
  }

  @Query("""
    select r.actualHarvestDate as harvestDate, sum(r.harvestedQuantity) as quantity
    from CropMonitoringRecord r
    left join r.field f
    left join r.block b
    left join b.field blockField
    where coalesce(f.farm.id, blockField.farm.id) = :farmId
      and r.recordType = com.yourco.agro.monitoring.MonitoringRecordType.HARVEST
      and lower(trim(r.crop)) in :cropNames
      and lower(trim(r.yieldUnit)) = :yieldUnit
      and r.actualHarvestDate between :from and :through
      and r.harvestedQuantity between 0.0 and java.lang.Double.MAX_VALUE
    group by r.actualHarvestDate
    order by r.actualHarvestDate
    """)
  List<DailyHarvest> findDailyHarvest(@Param("farmId") long farmId,
                                     @Param("cropNames") List<String> cropNames,
                                     @Param("yieldUnit") String yieldUnit,
                                     @Param("from") LocalDate from,
                                     @Param("through") LocalDate through);

  interface HarvestSeriesRow {
    Long getFarmId();
    String getCrop();
    String getYieldUnit();
  }

  @Query("""
    select distinct coalesce(f.farm.id, blockField.farm.id) as farmId,
           lower(trim(r.crop)) as crop, lower(trim(r.yieldUnit)) as yieldUnit
    from CropMonitoringRecord r
    left join r.field f
    left join r.block b
    left join b.field blockField
    where r.recordType = com.yourco.agro.monitoring.MonitoringRecordType.HARVEST
      and r.actualHarvestDate between :from and :through
      and r.harvestedQuantity is not null
      and r.crop is not null
      and r.yieldUnit is not null
    """)
  List<HarvestSeriesRow> findHarvestSeries(@Param("from") LocalDate from, @Param("through") LocalDate through);

  @Query("""
    select r from CropMonitoringRecord r
    left join r.field f
    left join r.block b
    left join b.field blockField
    where coalesce(f.farm.id, blockField.farm.id) in :farmIds
      and (:blockId is null or r.block.id = :blockId)
      and (:fieldId is null or r.field.id = :fieldId)
      and (:cropCycleId is null or r.cropCycleId = :cropCycleId)
      and (:recordType is null or r.recordType = :recordType)
      and (cast(:fromTime as timestamp) is null or r.recordedAt >= :fromTime)
      and (cast(:toTime as timestamp) is null or r.recordedAt <= :toTime)
    order by r.recordedAt desc
    """)
  List<CropMonitoringRecord> search(@Param("farmIds") Collection<Long> farmIds,
                                    @Param("blockId") Long blockId,
                                    @Param("fieldId") Long fieldId,
                                    @Param("cropCycleId") Long cropCycleId,
                                    @Param("recordType") MonitoringRecordType recordType,
                                    @Param("fromTime") Instant fromTime,
                                    @Param("toTime") Instant toTime);
}
