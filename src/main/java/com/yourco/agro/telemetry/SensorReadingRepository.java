package com.yourco.agro.telemetry;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface SensorReadingRepository extends JpaRepository<SensorReading, Long> {
  List<SensorReading> findTop100ByDevice_IdAndRecordedAtBetweenOrderByRecordedAtDesc(Long deviceId, Instant from, Instant to);

  // The latest reading of each device located in one of the blocks.
  @Query("""
    select r from SensorReading r join fetch r.device d join fetch d.block b
    where b.id in :blockIds
      and not exists (select 1 from SensorReading later where later.device.id = d.id
        and (later.recordedAt > r.recordedAt or (later.recordedAt = r.recordedAt and later.id > r.id)))
    """)
  List<SensorReading> findLatestInBlocks(@Param("blockIds") Collection<Long> blockIds);
}
