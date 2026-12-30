package com.yourco.agro.fertilization;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;

interface NutrientReferenceProfileRepository extends JpaRepository<NutrientReferenceProfile, Long> {
  @Query("select p.id from NutrientReferenceProfile p where p.farmId = :farmId and p.active = true order by p.id desc")
  List<Long> findActiveProfileIds(@Param("farmId") long farmId);

  @Query("""
    select new com.yourco.agro.fertilization.NutrientReferenceProfileRepository$ProfileRangeView(
      p.id, p.farmId, p.name, p.crop, p.variety, p.sampleType, p.version, p.source, p.active,
      r.nutrient, r.unit, r.lowerBound, r.upperBound)
    from NutrientReferenceProfile p join NutrientReferenceRange r on r.profileId = p.id
    where p.id = :profileId
    order by r.id
    """)
  List<ProfileRangeView> findProfileRanges(@Param("profileId") long profileId);

  // Profiles for the exact variety come before the crop-wide ones.
  @Query("""
    select new com.yourco.agro.fertilization.NutrientReferenceProfileRepository$ReferenceRangeView(
      p.id, p.name, p.version, p.source, r.nutrient, r.unit, r.lowerBound, r.upperBound)
    from NutrientReferenceProfile p join NutrientReferenceRange r on r.profileId = p.id
    where p.farmId = :farmId and lower(p.crop) = lower(:crop) and p.sampleType = :sampleType and p.active = true
      and (p.variety is null or lower(p.variety) = lower(:variety))
    order by case when p.variety is null then 1 else 0 end, p.id desc
    """)
  List<ReferenceRangeView> findCompatibleRanges(@Param("farmId") long farmId, @Param("crop") String crop,
    @Param("sampleType") String sampleType, @Param("variety") String variety);

  record ProfileRangeView(Long id, Long farmId, String name, String crop, String variety, String sampleType,
    String version, String source, Boolean active, String nutrient, String unit, BigDecimal lowerBound,
    BigDecimal upperBound) {
  }

  record ReferenceRangeView(Long profileId, String name, String version, String source, String nutrient,
    String unit, BigDecimal lowerBound, BigDecimal upperBound) {
  }
}
