package com.yourco.agro.analytics;

import com.yourco.agro.farm.entity.Block;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;

interface FarmDashboardRepository extends Repository<Block, Long> {
  // Field-level records without a block count once for every block of their field.
  @Query("""
    select new com.yourco.agro.analytics.FarmDashboardRepository$MonitoringTotals(
      count(distinct b.id),
      coalesce(sum(case when r.recordType = com.yourco.agro.monitoring.MonitoringRecordType.IRRIGATION
        then r.waterVolume else 0 end), 0),
      coalesce(sum(case when r.recordType = com.yourco.agro.monitoring.MonitoringRecordType.HARVEST
        then r.harvestedQuantity else 0 end), 0),
      count(case when r.recordType = com.yourco.agro.monitoring.MonitoringRecordType.HEALTH_OBSERVATION then 1 end))
    from Block b join b.field f
    left join CropMonitoringRecord r on r.block.id = b.id or (r.block.id is null and r.field.id = f.id)
    where f.farm.id = :farmId
    """)
  MonitoringTotals findMonitoringTotals(@Param("farmId") Long farmId);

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

  record MonitoringTotals(Long blocks, Double waterVolume, Double harvestedQuantity, Long healthObservations) {
  }

  record ExecutedWater(BigDecimal measuredVolumeM3, BigDecimal estimatedVolumeM3) {
  }
}
