package com.yourco.agro.fertilization;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

interface FertilizerProductRepository extends JpaRepository<FertilizerProduct, Long> {
  String PRODUCT_VIEW = """
    select new com.yourco.agro.fertilization.FertilizerProductRepository$ProductView(
      p.id, p.farmId, p.code, p.name, p.composition, p.defaultDoseUnit, p.notes, p.active, p.createdBy, p.createdAt,
      p.revision, p.updatedBy, p.updatedAt)
    from FertilizerProduct p
    """;

  @Query(PRODUCT_VIEW + " where p.id = :productId")
  Optional<ProductView> findProduct(@Param("productId") long productId);

  @Query(PRODUCT_VIEW + " where p.id = :productId and p.farmId = :farmId and p.active = true")
  Optional<ProductView> findActiveFarmProduct(@Param("productId") long productId, @Param("farmId") long farmId);

  @Query(PRODUCT_VIEW + " where p.farmId = :farmId and p.active = true order by p.name, p.id")
  List<ProductView> findActiveProducts(@Param("farmId") long farmId);

  @Query(PRODUCT_VIEW + " where p.farmId = :farmId order by p.name, p.id")
  List<ProductView> findProducts(@Param("farmId") long farmId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update FertilizerProduct p set p.code = :code, p.name = :name, p.composition = :composition,
      p.defaultDoseUnit = :defaultDoseUnit, p.notes = :notes, p.updatedBy = :updatedBy, p.updatedAt = instant,
      p.revision = p.revision + 1
    where p.id = :productId and p.revision = :revision
    """)
  int updateProduct(@Param("productId") long productId, @Param("revision") long revision, @Param("code") String code,
    @Param("name") String name, @Param("composition") String composition,
    @Param("defaultDoseUnit") String defaultDoseUnit, @Param("notes") String notes, @Param("updatedBy") long updatedBy);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update FertilizerProduct p set p.active = :active, p.updatedBy = :updatedBy, p.updatedAt = instant,
      p.revision = p.revision + 1
    where p.id = :productId and p.revision = :revision
    """)
  int updateActive(@Param("productId") long productId, @Param("revision") long revision,
    @Param("active") boolean active, @Param("updatedBy") long updatedBy);

  record ProductView(Long id, Long farmId, String code, String name, String composition, String defaultDoseUnit,
    String notes, Boolean active, Long createdBy, Instant createdAt, Long revision, Long updatedBy,
    Instant updatedAt) {
  }
}
