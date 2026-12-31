package com.yourco.agro.irrigation;

import com.yourco.agro.telemetry.SensorReading;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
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

  /** The newest admissible readings of each sector, up to the limit per sector. */
  @Query("""
    select new com.yourco.agro.irrigation.IrrigationSensorReadingRepository$SectorReading(
      s.id, d.id, r.id, r.recordedAt, r.soilMoisture)
    from IrrigationSector s
    join SensorDevice d on d.id = s.sensorDeviceId
    join lateral (
      select newest.id as id, newest.recordedAt as recordedAt, newest.soilMoisture as soilMoisture
      from SensorReading newest
      where newest.device.id = s.sensorDeviceId and newest.recordedAt >= s.createdAt
        and newest.recordedAt <= instant and newest.soilMoisture between 0 and :maxMoisture
      order by newest.recordedAt desc, newest.id desc limit :perSector) r
    where s.id in :sectorIds and d.active = true
    order by s.id, r.recordedAt desc, r.id desc
    """)
  List<SectorReading> findNewestBySector(@Param("sectorIds") Collection<Long> sectorIds,
                                         @Param("maxMoisture") double maxMoisture, @Param("perSector") int perSector);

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
