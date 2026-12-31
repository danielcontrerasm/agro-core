package com.yourco.agro.irrigation;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

interface IrrigationSectorRepository extends JpaRepository<IrrigationSector, Long>, InsertedRecordReload<IrrigationSector> {
  // A scalar read keeps the sector out of the persistence context until it is locked.
  @Query("select s.blockId from IrrigationSector s where s.id = :sectorId")
  Optional<Long> findBlockId(@Param("sectorId") Long sectorId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select s from IrrigationSector s where s.id = :sectorId")
  Optional<IrrigationSector> lockById(@Param("sectorId") Long sectorId);

  List<IrrigationSector> findByBlockIdInOrderByIdAsc(Collection<Long> blockIds);

  @Query("""
    select s from IrrigationSector s join Block b on b.id = s.blockId join b.field f
    where f.farm.id = :farmId order by s.id
    """)
  List<IrrigationSector> findFarmSectors(@Param("farmId") Long farmId);

  @Query("""
    select f.farm.id from IrrigationSector s join Block b on b.id = s.blockId join b.field f
    where s.id = :sectorId
    """)
  Optional<Long> findFarmId(@Param("sectorId") Long sectorId);

  boolean existsBySensorDeviceId(Long sensorDeviceId);

  @Query("select b.areaHa from Block b where b.id = :blockId")
  Double findBlockAreaHa(@Param("blockId") Long blockId);

  @Query("""
    select new com.yourco.agro.irrigation.IrrigationSectorRepository$SensorDeviceScope(d.id, f.id, b.id, d.active)
    from SensorDevice d join d.farm f left join d.block b where d.id = :deviceId
    """)
  Optional<SensorDeviceScope> findSensorDevice(@Param("deviceId") Long deviceId);

  record SensorDeviceScope(Long id, Long farmId, Long blockId, Boolean active) {
  }
}
