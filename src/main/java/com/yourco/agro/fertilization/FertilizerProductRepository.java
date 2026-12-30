package com.yourco.agro.fertilization;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

interface FertilizerProductRepository extends JpaRepository<FertilizerProduct, Long> {
  String PRODUCT_VIEW = """
    select new com.yourco.agro.fertilization.FertilizerProductRepository$ProductView(
      p.id, p.farmId, p.code, p.name, p.composition, p.defaultDoseUnit, p.notes, p.active, p.createdBy, p.createdAt)
    from FertilizerProduct p
    """;

  @Query(PRODUCT_VIEW + " where p.id = :productId")
  Optional<ProductView> findProduct(@Param("productId") long productId);

  @Query(PRODUCT_VIEW + " where p.id = :productId and p.farmId = :farmId and p.active = true")
  Optional<ProductView> findActiveFarmProduct(@Param("productId") long productId, @Param("farmId") long farmId);

  @Query("select p.id from FertilizerProduct p where p.farmId = :farmId and p.active = true order by p.name, p.id")
  List<Long> findActiveProductIds(@Param("farmId") long farmId);

  record ProductView(Long id, Long farmId, String code, String name, String composition, String defaultDoseUnit,
    String notes, Boolean active, Long createdBy, Instant createdAt) {
  }
}
