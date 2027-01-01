package com.yourco.agro.catalog;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface CropCatalogChangeRepository extends JpaRepository<CropCatalogChange, Long> {
  @Query("""
    select new com.yourco.agro.catalog.CropCatalogDtos$Change(c.id, c.varietyId, c.previousName, c.name,
      c.previousActive, c.active, author.name, c.changedAt)
    from CropCatalogChange c join AppUser author on author.id = c.changedByUserId
    where c.cropId = :cropId
    order by c.id desc
    """)
  List<CropCatalogDtos.Change> findChanges(@Param("cropId") Long cropId);

  // State changes keep the name, so they are not renames.
  @Query("""
    select new com.yourco.agro.catalog.CropNames$Rename(c.cropId, c.varietyId, crop.name, c.previousName, c.name)
    from CropCatalogChange c join CropCatalog crop on crop.id = c.cropId
    where crop.farmId = :farmId and c.previousName <> c.name
    order by c.id desc
    """)
  List<CropNames.Rename> findRenames(@Param("farmId") Long farmId);
}
