package com.yourco.agro.irrigation;

import com.yourco.agro.irrigation.IrrigationDtos.PlanReschedule;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

interface IrrigationPlanRescheduleRepository extends JpaRepository<IrrigationPlanReschedule, Long> {
  String HISTORY = """
    select new com.yourco.agro.irrigation.IrrigationDtos$PlanReschedule(h.id, h.planId, h.previousScheduledOn,
      h.previousScheduledTime, h.scheduledOn, h.scheduledTime, h.reason, h.changedBy, u.name, h.changedAt)
    from IrrigationPlanReschedule h join AppUser u on u.id = h.changedBy
    """;

  @Query(HISTORY + " where h.id = :changeId")
  PlanReschedule findChange(@Param("changeId") Long changeId);

  @Query(HISTORY + " where h.planId = :planId order by h.id desc")
  List<PlanReschedule> findChanges(@Param("planId") Long planId);
}
