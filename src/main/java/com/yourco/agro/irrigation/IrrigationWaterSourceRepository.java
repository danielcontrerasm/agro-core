package com.yourco.agro.irrigation;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;

interface IrrigationWaterSourceRepository extends JpaRepository<IrrigationWaterSource, Long>,
  InsertedRecordReload<IrrigationWaterSource> {
  List<IrrigationWaterSource> findByFarmIdOrderByNameAsc(Long farmId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update IrrigationWaterSource w set w.name = :name, w.sourceType = :sourceType, w.latitude = :latitude,
      w.longitude = :longitude, w.capacityM3 = :capacityM3, w.active = :active, w.notes = :notes,
      w.version = w.version + 1
    where w.id = :sourceId and w.version = :version
    """)
  int updateSource(@Param("sourceId") Long sourceId, @Param("version") Long version, @Param("name") String name,
                   @Param("sourceType") String sourceType, @Param("latitude") BigDecimal latitude,
                   @Param("longitude") BigDecimal longitude, @Param("capacityM3") BigDecimal capacityM3,
                   @Param("active") Boolean active, @Param("notes") String notes);
}
