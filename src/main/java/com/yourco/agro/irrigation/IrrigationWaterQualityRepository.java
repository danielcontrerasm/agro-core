package com.yourco.agro.irrigation;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

interface IrrigationWaterQualityRepository extends JpaRepository<IrrigationWaterQuality, Long>,
  InsertedRecordReload<IrrigationWaterQuality> {
  @Query("""
    select q from IrrigationWaterQuality q join IrrigationWaterSource s on s.id = q.sourceId
    where s.farmId = :farmId order by q.sampledOn desc, q.id desc
    """)
  List<IrrigationWaterQuality> findFarmQuality(@Param("farmId") Long farmId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update IrrigationWaterQuality q set q.sourceId = :sourceId, q.sampledOn = :sampledOn, q.ph = :ph,
      q.conductivityDsM = :conductivityDsM, q.salinityPpm = :salinityPpm, q.suspendedSolidsMgL = :suspendedSolidsMgL,
      q.laboratoryReference = :laboratoryReference, q.notes = :notes, q.version = q.version + 1
    where q.id = :qualityId and q.version = :version
    """)
  int updateQuality(@Param("qualityId") Long qualityId, @Param("version") Long version, @Param("sourceId") Long sourceId,
                    @Param("sampledOn") LocalDate sampledOn, @Param("ph") BigDecimal ph,
                    @Param("conductivityDsM") BigDecimal conductivityDsM, @Param("salinityPpm") BigDecimal salinityPpm,
                    @Param("suspendedSolidsMgL") BigDecimal suspendedSolidsMgL,
                    @Param("laboratoryReference") String laboratoryReference, @Param("notes") String notes);
}
