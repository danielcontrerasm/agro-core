package com.yourco.agro.farm.repo;

import com.yourco.agro.farm.dto.LocationGeometryDtos;
import com.yourco.agro.farm.entity.LocationGeometryChange;
import com.yourco.agro.farm.entity.LocationGeometryChange.LocationType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface LocationGeometryChangeRepository extends JpaRepository<LocationGeometryChange, Long> {
  @Query("select max(c.farmId) from LocationGeometryChange c where c.locationType = :locationType and c.locationId = :locationId")
  Optional<Long> findFarmId(@Param("locationType") LocationType locationType, @Param("locationId") Long locationId);

  @Query("""
    select new com.yourco.agro.farm.dto.LocationGeometryDtos$Change(c.id, c.previousGeom, c.geom, c.reason, author.name, c.changedAt)
    from LocationGeometryChange c join AppUser author on author.id = c.changedByUserId
    where c.locationType = :locationType and c.locationId = :locationId
    order by c.id desc
    """)
  List<LocationGeometryDtos.Change> findChanges(@Param("locationType") LocationType locationType, @Param("locationId") Long locationId);
}
