package com.yourco.agro.catalog;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CropVarietyRepository extends JpaRepository<CropVariety, Long> {
  @Query("""
    select v from CropVariety v
    where v.cropId in (select c.id from CropCatalog c where c.farmId = :farmId)
    order by v.name, v.id
    """)
  List<CropVariety> findFarmVarieties(@Param("farmId") Long farmId);

  boolean existsByCropIdAndCode(Long cropId, String code);

  Optional<CropVariety> findByIdAndCropIdAndActiveTrue(Long id, Long cropId);

  Optional<CropVariety> findByIdAndCropId(Long id, Long cropId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select v from CropVariety v where v.id = :varietyId")
  Optional<CropVariety> lockById(@Param("varietyId") Long varietyId);
}
