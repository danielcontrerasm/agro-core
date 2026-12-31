package com.yourco.agro.fertilization;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;

interface NutrientReferenceProfileRepository extends JpaRepository<NutrientReferenceProfile, Long> {
  String PROFILE_RANGE_VIEW = """
    select new com.yourco.agro.fertilization.NutrientReferenceProfileRepository$ProfileRangeView(
      p.id, p.farmId, p.name, p.crop, p.variety, p.sampleType, p.version, p.source, p.active,
      r.nutrient, r.unit, r.method, r.lowerBound, r.upperBound)
    from NutrientReferenceProfile p join NutrientReferenceRange r on r.profileId = p.id
    """;

  @Query(PROFILE_RANGE_VIEW + " where p.id = :profileId order by r.id")
  List<ProfileRangeView> findProfileRanges(@Param("profileId") long profileId);

  @Query(PROFILE_RANGE_VIEW + " where p.farmId = :farmId and p.active = true order by p.id desc, r.id")
  List<ProfileRangeView> findActiveRanges(@Param("farmId") long farmId);

  record ProfileRangeView(Long id, Long farmId, String name, String crop, String variety, String sampleType,
    String version, String source, Boolean active, String nutrient, String unit, String method, BigDecimal lowerBound,
    BigDecimal upperBound) {
  }
}
