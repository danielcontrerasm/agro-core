package com.yourco.agro.workforce;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

interface WorkforceCrewRepository extends JpaRepository<WorkforceCrew, Long> {
  @Query("""
    select new com.yourco.agro.workforce.WorkforceCrewRepository$CrewRow(c.id, c.name, c.version)
    from WorkforceCrew c where c.farmId = :farmId order by c.name, c.id
    """)
  List<CrewRow> findCrews(@Param("farmId") Long farmId);

  @Query("select c.farmId from WorkforceCrew c where c.id = :crewId")
  Optional<Long> findFarmId(@Param("crewId") Long crewId);

  @Modifying(flushAutomatically = true)
  @Query("""
    update WorkforceCrew c set c.name = :name, c.nameKey = :nameKey, c.version = c.version + 1
    where c.id = :crewId and c.version = :version
    """)
  int updateCrew(@Param("crewId") Long crewId, @Param("version") Integer version, @Param("name") String name,
                 @Param("nameKey") String nameKey);

  record CrewRow(Long id, String name, Integer version) {
  }
}
