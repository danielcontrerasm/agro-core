package com.yourco.agro.irrigation;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;

interface IrrigationInfrastructureRepository extends JpaRepository<IrrigationInfrastructure, Long>,
  InsertedRecordReload<IrrigationInfrastructure> {
  List<IrrigationInfrastructure> findByFarmIdOrderByCodeAsc(Long farmId);

  boolean existsByFarmIdAndCodeAndIdNot(Long farmId, String code, Long id);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update IrrigationInfrastructure i set i.blockId = :blockId, i.sourceId = :sourceId, i.assetType = :assetType,
      i.code = :code, i.latitude = :latitude, i.longitude = :longitude, i.status = :status, i.notes = :notes,
      i.version = i.version + 1
    where i.id = :infrastructureId and i.version = :version
    """)
  int updateInfrastructure(@Param("infrastructureId") Long infrastructureId, @Param("version") Long version,
                           @Param("blockId") Long blockId, @Param("sourceId") Long sourceId,
                           @Param("assetType") String assetType, @Param("code") String code,
                           @Param("latitude") BigDecimal latitude, @Param("longitude") BigDecimal longitude,
                           @Param("status") String status, @Param("notes") String notes);
}
