package com.yourco.agro.monitoring;

import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

interface HarvestCorrectionRepository extends Repository<HarvestCorrection, Long> {
  HarvestCorrection save(HarvestCorrection correction);

  @Query("""
    select new com.yourco.agro.monitoring.HarvestCorrectionRepository$CorrectionView(
      c.recordVersion, c.correctedAt, c.correctedByUserId, u.name, c.reason, c.previousValues, c.newValues)
    from HarvestCorrection c join AppUser u on u.id = c.correctedByUserId
    where c.recordId = :recordId order by c.recordVersion desc
    """)
  List<CorrectionView> findByRecord(@Param("recordId") Long recordId);

  record CorrectionView(
    @Schema(description = "Versión del registro que dejó la corrección")
    Long version,
    Instant correctedAt,
    Long correctedByUserId,
    String correctedByName,
    @Schema(description = "Nulo si el cliente no lo envió", nullable = true)
    String reason,
    HarvestSnapshot before,
    HarvestSnapshot after
  ) {}
}
