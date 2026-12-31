package com.yourco.agro.telemetry;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

interface SensorAlertRepository extends JpaRepository<SensorAlert, Long> {
  List<SensorAlert> findByFarmIdOrderByCreatedAtDesc(Long farmId);

  List<SensorAlert> findByFarmIdAndStatusOrderByCreatedAtDesc(Long farmId, String status);

  @Query("select a.farmId from SensorAlert a where a.id = :alertId")
  Optional<Long> findFarmId(@Param("alertId") Long alertId);

  @Query("""
    select count(a) > 0 from SensorAlert a join SensorReading r on r.id = a.readingId
    where a.ruleId = :ruleId and a.status = 'OPEN' and r.device.id = :deviceId
    """)
  boolean hasOpenAlert(@Param("ruleId") Long ruleId, @Param("deviceId") Long deviceId);

  // Clearing keeps alert entities loaded earlier in the transaction from hiding the new status.
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("update SensorAlert a set a.status = 'ACKNOWLEDGED' where a.id = :alertId")
  int acknowledge(@Param("alertId") Long alertId);
}
