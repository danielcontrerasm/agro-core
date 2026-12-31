package com.yourco.agro.telemetry;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface SensorReadingRepository extends JpaRepository<SensorReading, Long> {
  List<SensorReading> findTop100ByDevice_IdAndRecordedAtBetweenOrderByRecordedAtDesc(Long deviceId, Instant from, Instant to);

  // The latest reading of each device located in one of the blocks, leaving out readings dated in the future.
  // The lookup runs once per device over the (device_id, recorded_at) index. Correlating it with r instead would
  // run it once per stored reading.
  @Query("""
    select r from SensorReading r join fetch r.device d join fetch d.block
    where r.id in (
      select (select latest.id from SensorReading latest where latest.device.id = located.id and latest.recordedAt <= instant
        order by latest.recordedAt desc, latest.id desc limit 1)
      from SensorDevice located where located.block.id in :blockIds)
    """)
  List<SensorReading> findLatestInBlocks(@Param("blockIds") Collection<Long> blockIds);
}
