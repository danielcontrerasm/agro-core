package com.yourco.agro.inventory;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

interface InventoryProductRepository extends JpaRepository<InventoryProduct, Long> {
  String APPLICATION_PRODUCT = """
    select new com.yourco.agro.inventory.InventoryProductRepository$ApplicationProductView(p.id, p.name, p.unit)
    from InventoryProduct p
    """;

  @Query("""
    select new com.yourco.agro.inventory.InventoryProductRepository$ProductStock(
      p.id, p.code, p.name, p.category, p.unit, p.minimum,
      coalesce(sum(l.balance), 0),
      coalesce(sum(case when l.expiresOn is null or l.expiresOn >= :today then l.balance else 0 end), 0))
    from InventoryProduct p
    left join InventoryLot l on l.productId = p.id and l.farmId = p.farmId
    where p.farmId = :farmId
    group by p.id, p.code, p.name, p.category, p.unit, p.minimum
    order by p.name, p.code, p.id
    """)
  List<ProductStock> findProductStock(@Param("farmId") Long farmId, @Param("today") LocalDate today);

  @Query("select p.id from InventoryProduct p where p.farmId = :farmId and p.id = :productId")
  Optional<Long> findProductId(@Param("farmId") Long farmId, @Param("productId") Long productId);

  @Query(APPLICATION_PRODUCT + " where p.farmId = :farmId and p.id = :productId")
  Optional<ApplicationProductView> findApplicationProduct(@Param("farmId") Long farmId, @Param("productId") Long productId);

  @Query(APPLICATION_PRODUCT + " where p.farmId = :farmId")
  List<ApplicationProductView> findApplicationProducts(@Param("farmId") Long farmId);

  record ProductStock(Long id, String code, String name, String category, String unit, BigDecimal minimum,
                      BigDecimal balance, BigDecimal available) {
  }

  record ApplicationProductView(Long id, String name, String unit) {
    InventoryDtos.ApplicationProduct toProduct() {
      return new InventoryDtos.ApplicationProduct(id, name, unit);
    }
  }
}
