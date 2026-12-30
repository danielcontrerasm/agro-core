package com.yourco.agro.irrigation;

import com.yourco.agro.telemetry.SensorReading;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

interface IrrigationSensorReadingRepository extends Repository<SensorReading, Long> {
  String READINGS = """
    select new com.yourco.agro.irrigation.IrrigationSensorReadingRepository$SectorReading(
      s.id, d.id, r.id, r.recordedAt, r.soilMoisture)
    from IrrigationSector s
    join SensorDevice d on d.id = s.sensorDeviceId
    join SensorReading r on r.device.id = d.id
    """;
  String ADMISSIBLE = """
     d.active = true and r.recordedAt >= s.createdAt and r.recordedAt <= instant
      and r.soilMoisture between 0 and :maxMoisture
    """;
  String NEWEST_FIRST = " order by r.recordedAt desc, r.id desc";

  @Query(READINGS + " where s.id = :sectorId and" + ADMISSIBLE + NEWEST_FIRST)
  List<SectorReading> findNewest(@Param("sectorId") Long sectorId, @Param("maxMoisture") double maxMoisture,
                                 Limit limit);

  @Query(READINGS + " where s.id = :sectorId and r.recordedAt < :before and" + ADMISSIBLE + NEWEST_FIRST)
  List<SectorReading> findNewestBefore(@Param("sectorId") Long sectorId, @Param("maxMoisture") double maxMoisture,
                                       @Param("before") Instant before, Limit limit);

  @Query(READINGS + """
     join Block b on b.id = s.blockId join b.field f
    where f.farm.id = :farmId and r.recordedAt >= :start and r.recordedAt < :end and""" + ADMISSIBLE)
  List<SectorReading> findFarmReadings(@Param("farmId") Long farmId, @Param("start") Instant start,
                                       @Param("end") Instant end, @Param("maxMoisture") double maxMoisture);

  record SectorReading(Long sectorId, Long deviceId, Long id, Instant recordedAt, Double moisture) {
  }
}
