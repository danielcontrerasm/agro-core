package com.yourco.agro.irrigation;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

interface IrrigationSensorCheckRepository extends JpaRepository<IrrigationSensorCheck, Long>,
  InsertedRecordReload<IrrigationSensorCheck> {
  String CALIBRATION = """
    select new com.yourco.agro.irrigation.IrrigationSensorCheckRepository$Calibration(
      c.sectorId, c.sensorDeviceId, c.checkedOn, c.calibrationStatus)
    from IrrigationSensorCheck c
    """;
  // DUE is only a reminder, so it never changes whether readings are reliable.
  String DECISIVE = " c.calibrationStatus in ('VALID', 'FAILED') order by c.checkedOn, c.id";

  @Query("""
    select c from IrrigationSensorCheck c join IrrigationSector s on s.id = c.sectorId
    join Block b on b.id = s.blockId join b.field f
    where f.farm.id = :farmId order by c.checkedOn desc, c.id desc
    """)
  List<IrrigationSensorCheck> findFarmChecks(@Param("farmId") Long farmId);

  @Query(CALIBRATION + " where c.sectorId in :sectorIds and" + DECISIVE)
  List<Calibration> findSectorCalibrations(@Param("sectorIds") Collection<Long> sectorIds);

  @Query(CALIBRATION + """
     join IrrigationSector s on s.id = c.sectorId join Block b on b.id = s.blockId join b.field f
    where f.farm.id = :farmId and""" + DECISIVE)
  List<Calibration> findFarmCalibrations(@Param("farmId") Long farmId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update IrrigationSensorCheck c set c.sectorId = :sectorId, c.sensorDeviceId = :sensorDeviceId,
      c.checkedOn = :checkedOn, c.calibrationStatus = :calibrationStatus, c.referenceValue = :referenceValue,
      c.observedValue = :observedValue, c.technician = :technician, c.notes = :notes, c.version = c.version + 1
    where c.id = :checkId and c.version = :version
    """)
  int updateCheck(@Param("checkId") Long checkId, @Param("version") Long version, @Param("sectorId") Long sectorId,
                  @Param("sensorDeviceId") Long sensorDeviceId, @Param("checkedOn") LocalDate checkedOn,
                  @Param("calibrationStatus") String calibrationStatus, @Param("referenceValue") BigDecimal referenceValue,
                  @Param("observedValue") BigDecimal observedValue, @Param("technician") String technician,
                  @Param("notes") String notes);

  record Calibration(Long sectorId, Long sensorDeviceId, LocalDate checkedOn, String status) {
  }
}
