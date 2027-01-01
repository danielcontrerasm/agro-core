package com.yourco.agro.catalog;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CropCatalogRepository extends JpaRepository<CropCatalog, Long> {
  List<CropCatalog> findByFarmIdOrderByNameAscIdAsc(Long farmId);

  boolean existsByFarmIdAndCode(Long farmId, String code);

  Optional<CropCatalog> findByIdAndFarmIdAndActiveTrue(Long id, Long farmId);

  Optional<CropCatalog> findByIdAndFarmId(Long id, Long farmId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select c from CropCatalog c where c.id = :cropId")
  Optional<CropCatalog> lockById(@Param("cropId") Long cropId);

  @Query("select c.farmId from CropCatalog c where c.id = :cropId")
  Optional<Long> findFarmId(@Param("cropId") Long cropId);
}
