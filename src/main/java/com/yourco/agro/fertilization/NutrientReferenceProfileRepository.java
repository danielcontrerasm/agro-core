package com.yourco.agro.fertilization;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;

interface NutrientReferenceProfileRepository extends JpaRepository<NutrientReferenceProfile, Long> {
  String PROFILE_RANGE_VIEW = """
    select new com.yourco.agro.fertilization.NutrientReferenceProfileRepository$ProfileRangeView(
      p.id, p.farmId, p.name, p.crop, p.variety, p.sampleType, p.version, p.source, p.active, p.revision,
      r.nutrient, r.unit, r.method, r.lowerBound, r.upperBound)
    from NutrientReferenceProfile p join NutrientReferenceRange r on r.profileId = p.id
    """;

  @Query(PROFILE_RANGE_VIEW + " where p.id = :profileId order by r.id")
  List<ProfileRangeView> findProfileRanges(@Param("profileId") long profileId);

  @Query(PROFILE_RANGE_VIEW + " where p.farmId = :farmId and p.active = true order by p.id desc, r.id")
  List<ProfileRangeView> findActiveRanges(@Param("farmId") long farmId);

  @Query(PROFILE_RANGE_VIEW + " where p.farmId = :farmId order by p.id desc, r.id")
  List<ProfileRangeView> findRanges(@Param("farmId") long farmId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update NutrientReferenceProfile p set p.name = :name, p.crop = :crop, p.variety = :variety,
      p.sampleType = :sampleType, p.version = :version, p.source = :source, p.updatedBy = :updatedBy,
      p.updatedAt = instant, p.revision = p.revision + 1
    where p.id = :profileId and p.revision = :revision
    """)
  int updateProfile(@Param("profileId") long profileId, @Param("revision") long revision, @Param("name") String name,
    @Param("crop") String crop, @Param("variety") String variety, @Param("sampleType") String sampleType,
    @Param("version") String version, @Param("source") String source, @Param("updatedBy") long updatedBy);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update NutrientReferenceProfile p set p.active = :active, p.updatedBy = :updatedBy, p.updatedAt = instant,
      p.revision = p.revision + 1
    where p.id = :profileId and p.revision = :revision
    """)
  int updateActive(@Param("profileId") long profileId, @Param("revision") long revision,
    @Param("active") boolean active, @Param("updatedBy") long updatedBy);

  record ProfileRangeView(Long id, Long farmId, String name, String crop, String variety, String sampleType,
    String version, String source, Boolean active, Long revision, String nutrient, String unit, String method, BigDecimal lowerBound,
    BigDecimal upperBound) {
  }
}
