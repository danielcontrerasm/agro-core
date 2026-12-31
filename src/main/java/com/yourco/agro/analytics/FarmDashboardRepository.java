package com.yourco.agro.analytics;

import com.yourco.agro.farm.entity.Block;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;

interface FarmDashboardRepository extends Repository<Block, Long> {
  @Query("select count(b) from Block b where b.field.farm.id = :farmId")
  Long countBlocks(@Param("farmId") Long farmId);

  // Each record counts once, whether it belongs to a block or to a whole field.
  @Query("""
    select new com.yourco.agro.analytics.FarmDashboardRepository$UnitHarvest(
      lower(trim(r.yieldUnit)), coalesce(sum(r.harvestedQuantity), 0.0))
    from CropMonitoringRecord r left join r.field f left join r.block b left join b.field blockField
    where coalesce(f.farm.id, blockField.farm.id) = :farmId
      and r.recordType = com.yourco.agro.monitoring.MonitoringRecordType.HARVEST
    group by lower(trim(r.yieldUnit)) order by lower(trim(r.yieldUnit))
    """)
  List<UnitHarvest> findHarvestByUnit(@Param("farmId") Long farmId);

  @Query("""
    select count(r) from CropMonitoringRecord r left join r.field f left join r.block b left join b.field blockField
    where coalesce(f.farm.id, blockField.farm.id) = :farmId
      and r.recordType = com.yourco.agro.monitoring.MonitoringRecordType.HEALTH_OBSERVATION
    """)
  Long countHealthObservations(@Param("farmId") Long farmId);

  @Query("select count(a) from SensorAlert a where a.farmId = :farmId and a.status = 'OPEN'")
  Long countOpenAlerts(@Param("farmId") Long farmId);

  @Query("select count(d) from SensorDevice d where d.farm.id = :farmId and d.active = true")
  Long countConnectedDevices(@Param("farmId") Long farmId);

  @Query("""
    select new com.yourco.agro.analytics.FarmDashboardRepository$ExecutedWater(
      coalesce(sum(case when e.volumeMode = 'METER' then e.volumeM3 else 0 end), 0),
      coalesce(sum(case when e.volumeMode = 'FLOW' then e.volumeM3 else 0 end), 0))
    from IrrigationExecution e join IrrigationPlan p on p.id = e.planId
    join IrrigationSector s on s.id = p.sectorId join Block b on b.id = s.blockId join b.field f
    where f.farm.id = :farmId
    """)
  ExecutedWater findExecutedWater(@Param("farmId") Long farmId);

  record UnitHarvest(String unit, Double harvestedQuantity) {
  }

  record ExecutedWater(BigDecimal measuredVolumeM3, BigDecimal estimatedVolumeM3) {
  }
}
