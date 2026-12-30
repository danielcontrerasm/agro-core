package com.yourco.agro.irrigation;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

interface IrrigationWaterBalanceRepository extends JpaRepository<IrrigationWaterBalance, Long>,
  InsertedRecordReload<IrrigationWaterBalance> {
  @Query("""
    select w from IrrigationWaterBalance w join IrrigationSector s on s.id = w.sectorId
    join Block b on b.id = s.blockId join b.field f
    where f.farm.id = :farmId order by w.balanceDate desc, w.id desc
    """)
  List<IrrigationWaterBalance> findFarmBalances(@Param("farmId") Long farmId);

  boolean existsBySectorIdAndBalanceDateAndIdNot(Long sectorId, LocalDate balanceDate, Long id);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update IrrigationWaterBalance w set w.sectorId = :sectorId, w.balanceDate = :balanceDate,
      w.rainfallMm = :rainfallMm, w.et0Mm = :et0Mm, w.cropCoefficient = :cropCoefficient,
      w.rootDepthCm = :rootDepthCm, w.availableWaterMm = :availableWaterMm, w.requiredVolumeM3 = :requiredVolumeM3,
      w.appliedVolumeM3 = :appliedVolumeM3, w.deficitMm = :deficitMm, w.notes = :notes, w.version = w.version + 1
    where w.id = :balanceId and w.version = :version
    """)
  int updateBalance(@Param("balanceId") Long balanceId, @Param("version") Long version, @Param("sectorId") Long sectorId,
                    @Param("balanceDate") LocalDate balanceDate, @Param("rainfallMm") BigDecimal rainfallMm,
                    @Param("et0Mm") BigDecimal et0Mm, @Param("cropCoefficient") BigDecimal cropCoefficient,
                    @Param("rootDepthCm") BigDecimal rootDepthCm, @Param("availableWaterMm") BigDecimal availableWaterMm,
                    @Param("requiredVolumeM3") BigDecimal requiredVolumeM3,
                    @Param("appliedVolumeM3") BigDecimal appliedVolumeM3, @Param("deficitMm") BigDecimal deficitMm,
                    @Param("notes") String notes);
}
