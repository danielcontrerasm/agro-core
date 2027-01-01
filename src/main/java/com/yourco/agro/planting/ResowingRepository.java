package com.yourco.agro.planting;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static com.yourco.agro.planting.ResowingDtos.*;

interface ResowingRepository extends JpaRepository<PlantingResowing, Long> {
  String RESOWING_VIEW = """
    select new com.yourco.agro.planting.ResowingRepository$ResowingView(
      r.id, s.cycleId, r.checkId, s.rowId, r.materialLotId, r.taskId, t.assigneeId, t.scheduledDate,
      r.plannedPlants, r.status, r.executedOn, r.replantedPlants, r.verifiedOn, r.establishedPlants)
    from PlantingResowing r
    join PlantingEstablishmentCheck s on s.id = r.checkId
    join FarmTask t on t.id = r.taskId
    """;

  @Query(RESOWING_VIEW + " where t.farmId = :farmId order by t.scheduledDate desc, r.id desc")
  List<ResowingView> findFarmResowings(@Param("farmId") Long farmId);

  @Query(RESOWING_VIEW + " where r.checkId = :checkId")
  Optional<ResowingView> findByCheck(@Param("checkId") Long checkId);

  @Query(RESOWING_VIEW + " where r.id = :resowingId")
  Optional<ResowingView> findResowing(@Param("resowingId") Long resowingId);

  @Query("""
    select r from PlantingResowing r join PlantingEstablishmentCheck s on s.id = r.checkId
    where s.cycleId = :cycleId order by r.id
    """)
  List<PlantingResowing> findCycleResowings(@Param("cycleId") Long cycleId);

  @Query("select r.checkId from PlantingResowing r where r.id = :resowingId")
  Optional<Long> findCheckId(@Param("resowingId") Long resowingId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update PlantingResowing r set r.status = 'EXECUTED', r.executedOn = :executedOn, r.replantedPlants = :replantedPlants,
      r.executedBy = :userId
    where r.id = :resowingId
    """)
  int recordExecution(@Param("resowingId") Long resowingId, @Param("executedOn") LocalDate executedOn,
                      @Param("replantedPlants") Integer replantedPlants, @Param("userId") Long userId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update PlantingResowing r set r.status = 'VERIFIED', r.verifiedOn = :verifiedOn,
      r.establishedPlants = :establishedPlants, r.verifiedBy = :userId
    where r.id = :resowingId
    """)
  int recordVerification(@Param("resowingId") Long resowingId, @Param("verifiedOn") LocalDate verifiedOn,
                         @Param("establishedPlants") Integer establishedPlants, @Param("userId") Long userId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update PlantingResowing r set r.status = 'CANCELED'
    where r.status = 'SCHEDULED'
      and r.checkId in (select s.id from PlantingEstablishmentCheck s where s.cycleId = :cycleId)
    """)
  int cancelScheduled(@Param("cycleId") Long cycleId);

  record ResowingView(Long id, Long cycleId, Long checkId, Long rowId, Long materialLotId, Long taskId,
                      Long responsibleId, LocalDate scheduledOn, Integer plannedPlants, String status,
                      LocalDate executedOn, Integer replantedPlants, LocalDate verifiedOn, Integer establishedPlants) {
    Resowing toResowing() {
      return new Resowing(id, cycleId, checkId, rowId, materialLotId, taskId, responsibleId, scheduledOn,
        plannedPlants, Status.valueOf(status), executedOn, replantedPlants, verifiedOn, establishedPlants);
    }
  }
}
