package com.yourco.agro.irrigation;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

interface IrrigationMeasurementRepository extends JpaRepository<IrrigationMeasurement, Long>,
  InsertedRecordReload<IrrigationMeasurement> {
  /** The newest measurements of each sector, up to the limit per sector. */
  @Query("""
    select new com.yourco.agro.irrigation.IrrigationMeasurementRepository$SectorMeasurement(
      s.id, m.id, m.details, m.createdBy, m.createdAt)
    from IrrigationSector s
    join lateral (
      select newest.id as id, newest.details as details, newest.createdBy as createdBy,
        newest.createdAt as createdAt, newest.recordedAt as recordedAt
      from IrrigationMeasurement newest where newest.sectorId = s.id
      order by newest.recordedAt desc, newest.id desc limit :perSector) m
    where s.id in :sectorIds
    order by s.id, m.recordedAt desc, m.id desc
    """)
  List<SectorMeasurement> findNewestBySector(@Param("sectorIds") Collection<Long> sectorIds,
                                             @Param("perSector") int perSector);

  record SectorMeasurement(Long sectorId, Long id, String details, Long createdBy, Instant createdAt) {
  }
}
