package com.yourco.agro.catalog;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

interface CropCatalogChangeRepository extends JpaRepository<CropCatalogChange, Long> {
  @Query("""
    select new com.yourco.agro.catalog.CropCatalogDtos$Change(c.id, c.varietyId, c.previousName, c.name,
      c.previousActive, c.active, author.name, c.changedAt)
    from CropCatalogChange c join AppUser author on author.id = c.changedByUserId
    where c.cropId = :cropId
    order by c.id desc
    """)
  List<CropCatalogDtos.Change> findChanges(@Param("cropId") Long cropId);
}
