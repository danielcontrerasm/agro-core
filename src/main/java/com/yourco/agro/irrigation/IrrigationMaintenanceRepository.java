package com.yourco.agro.irrigation;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

interface IrrigationMaintenanceRepository extends JpaRepository<IrrigationMaintenance, Long>,
  InsertedRecordReload<IrrigationMaintenance> {
  // Maintenance belongs to the farm of its sector or, without a sector, of its infrastructure.
  @Query("""
    select m from IrrigationMaintenance m
    left join IrrigationSector s on s.id = m.sectorId
    left join Block b on b.id = s.blockId left join b.field f
    left join IrrigationInfrastructure i on i.id = m.infrastructureId
    where coalesce(f.farm.id, i.farmId) = :farmId order by m.scheduledOn desc, m.id desc
    """)
  List<IrrigationMaintenance> findFarmMaintenance(@Param("farmId") Long farmId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update IrrigationMaintenance m set m.sectorId = :sectorId, m.infrastructureId = :infrastructureId,
      m.maintenanceType = :maintenanceType, m.scheduledOn = :scheduledOn, m.completedOn = :completedOn,
      m.status = :status, m.pressureKpa = :pressureKpa, m.flowM3h = :flowM3h, m.notes = :notes,
      m.version = m.version + 1
    where m.id = :maintenanceId and m.version = :version
    """)
  int updateMaintenance(@Param("maintenanceId") Long maintenanceId, @Param("version") Long version,
                        @Param("sectorId") Long sectorId, @Param("infrastructureId") Long infrastructureId,
                        @Param("maintenanceType") String maintenanceType, @Param("scheduledOn") LocalDate scheduledOn,
                        @Param("completedOn") LocalDate completedOn, @Param("status") String status,
                        @Param("pressureKpa") BigDecimal pressureKpa, @Param("flowM3h") BigDecimal flowM3h,
                        @Param("notes") String notes);
}
