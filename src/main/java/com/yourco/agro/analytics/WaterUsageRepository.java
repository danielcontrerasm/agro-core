package com.yourco.agro.analytics;

import com.yourco.agro.irrigation.IrrigationSector;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

interface WaterUsageRepository extends Repository<IrrigationSector, Long> {
  @Query("""
    select new com.yourco.agro.analytics.WaterUsageRepository$SectorRow(s.id, s.details, b.id, b.code, b.areaHa)
    from IrrigationSector s join Block b on b.id = s.blockId join b.field f
    where f.farm.id = :farmId order by b.code, s.id
    """)
  List<SectorRow> findSectors(@Param("farmId") Long farmId);

  @Query("""
    select new com.yourco.agro.analytics.WaterUsageRepository$PlanRow(p.sectorId, p.details)
    from IrrigationPlan p
    join IrrigationSector s on s.id = p.sectorId join Block b on b.id = s.blockId join b.field f
    where f.farm.id = :farmId and p.status = 'SCHEDULED' and p.scheduledOn between :start and :end
    """)
  List<PlanRow> findScheduledPlans(@Param("farmId") Long farmId, @Param("start") LocalDate start,
                                   @Param("end") LocalDate end);

  @Query("""
    select new com.yourco.agro.analytics.WaterUsageRepository$ExecutionRow(
      e.planId, e.startedAt, e.volumeM3, e.volumeMode, p.sectorId)
    from IrrigationExecution e join IrrigationPlan p on p.id = e.planId
    join IrrigationSector s on s.id = p.sectorId join Block b on b.id = s.blockId join b.field f
    where f.farm.id = :farmId and e.startedAt >= :start and e.startedAt < :end
    """)
  List<ExecutionRow> findExecutions(@Param("farmId") Long farmId, @Param("start") Instant start,
                                    @Param("end") Instant end);

  @Query("""
    select new com.yourco.agro.analytics.WaterUsageRepository$BalanceRow(
      w.sectorId, w.rainfallMm, w.requiredVolumeM3, w.appliedVolumeM3, w.deficitMm)
    from IrrigationWaterBalance w
    join IrrigationSector s on s.id = w.sectorId join Block b on b.id = s.blockId join b.field f
    where f.farm.id = :farmId and w.balanceDate between :start and :end
    """)
  List<BalanceRow> findBalances(@Param("farmId") Long farmId, @Param("start") LocalDate start,
                                @Param("end") LocalDate end);

  @Query("""
    select new com.yourco.agro.analytics.WaterUsageRepository$MeasurementRow(m.sectorId, m.details)
    from IrrigationMeasurement m
    join IrrigationSector s on s.id = m.sectorId join Block b on b.id = s.blockId join b.field f
    where f.farm.id = :farmId and m.recordedAt >= :start and m.recordedAt < :end
    """)
  List<MeasurementRow> findMeasurements(@Param("farmId") Long farmId, @Param("start") Instant start,
                                        @Param("end") Instant end);

  record SectorRow(Long sectorId, String details, Long blockId, String blockCode, Double areaHa) {
  }

  record PlanRow(Long sectorId, String details) {
  }

  record ExecutionRow(Long planId, Instant startedAt, BigDecimal volumeM3, String volumeMode, Long sectorId) {
  }

  record BalanceRow(Long sectorId, BigDecimal rainfallMm, BigDecimal requiredVolumeM3, BigDecimal appliedVolumeM3,
                    BigDecimal deficitMm) {
  }

  record MeasurementRow(Long sectorId, String details) {
  }
}
