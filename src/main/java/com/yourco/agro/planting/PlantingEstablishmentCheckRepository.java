package com.yourco.agro.planting;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

interface PlantingEstablishmentCheckRepository
  extends JpaRepository<PlantingEstablishmentCheck, Long>, PlantingRecordReload<PlantingEstablishmentCheck> {
  List<PlantingEstablishmentCheck> findByCycleIdOrderByCheckedOnDescIdDesc(Long cycleId);

  @Query("""
    select new com.yourco.agro.planting.PlantingEstablishmentCheckRepository$CheckSample(
      s.checkedOn, s.plantsChecked, s.survivingPlants)
    from PlantingEstablishmentCheck s where s.cycleId = :cycleId order by s.checkedOn desc, s.id desc
    """)
  List<CheckSample> findLatestSamples(@Param("cycleId") Long cycleId, Limit limit);

  default Optional<CheckSample> findLatestSample(Long cycleId) {
    return findLatestSamples(cycleId, Limit.of(1)).stream().findFirst();
  }

  @Query("""
    select new com.yourco.agro.planting.PlantingEstablishmentCheckRepository$MortalityCheck(
      s.id, s.cycleId, c.blockId, f.farm.id, r.id, r.rowCode, s.checkedOn, s.deadPlants, s.replacedPlants)
    from PlantingEstablishmentCheck s
    join CropCycle c on c.id = s.cycleId
    join Block b on b.id = c.blockId
    join b.field f
    left join RowLine r on r.id = s.rowId and r.block.id = b.id
    where s.id = :checkId
    """)
  Optional<MortalityCheck> findMortalityCheck(@Param("checkId") Long checkId);

  record CheckSample(LocalDate checkedOn, Integer plantsChecked, Integer survivingPlants) {}

  record MortalityCheck(Long id, Long cycleId, Long blockId, Long farmId, Long rowId, String rowCode,
                        LocalDate checkedOn, Integer deadPlants, Integer replacedPlants) {}
}
