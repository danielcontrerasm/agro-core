package com.yourco.agro.catalog;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CropCatalogRepository extends JpaRepository<CropCatalog, Long> {
  List<CropCatalog> findByFarmIdOrderByNameAscIdAsc(Long farmId);

  boolean existsByFarmIdAndCode(Long farmId, String code);

  Optional<CropCatalog> findByIdAndFarmIdAndActiveTrue(Long id, Long farmId);
}
