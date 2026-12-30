package com.yourco.agro.inspections;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface PhytosanitaryMonitoringAlertRepository extends JpaRepository<PhytosanitaryMonitoringAlert, Long> {
  String ALERT_VIEW = """
    select new com.yourco.agro.inspections.PhytosanitaryMonitoringAlertRepository$AlertView(
      a.id, a.planId, a.inspectionId, f.farm.id, p.blockId, p.problemCode, a.incidencePercent, a.thresholdPercent,
      a.createdAt, a.reviewNotes, a.reviewedByUserId, a.reviewedAt, a.version, i.canceledAt)
    from PhytosanitaryMonitoringAlert a
    join PhytosanitaryMonitoringPlan p on p.id = a.planId
    join PhytosanitaryInspection i on i.id = a.inspectionId
    join Block b on b.id = p.blockId
    join Field f on f.id = b.field.id
    """;

  @Query(ALERT_VIEW + " where f.farm.id = :farmId order by a.createdAt desc, a.id desc")
  List<AlertView> findFarmAlerts(@Param("farmId") Long farmId);

  @Query(ALERT_VIEW + " where a.id = :alertId")
  Optional<AlertView> findAlert(@Param("alertId") Long alertId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update PhytosanitaryMonitoringAlert a
    set a.reviewNotes = :notes, a.reviewedAt = :reviewedAt, a.reviewedByUserId = :userId, a.version = a.version + 1
    where a.id = :alertId and a.version = :version and a.reviewedAt is null
    """)
  int review(@Param("alertId") Long alertId, @Param("version") Long version, @Param("notes") String notes,
             @Param("reviewedAt") Instant reviewedAt, @Param("userId") Long userId);

  @Modifying(flushAutomatically = true)
  @Query("""
    insert into PhytosanitaryMonitoringAlert (planId, inspectionId, incidencePercent, thresholdPercent)
    select p.id, :inspectionId, :incidencePercent, p.incidenceThresholdPercent from PhytosanitaryMonitoringPlan p
    where p.blockId = :blockId and p.problemCode = :problemCode and p.active = true and p.startDate <= :inspectedOn
      and p.incidenceThresholdPercent <= :incidencePercent
    """)
  int recordThresholdAlerts(@Param("inspectionId") Long inspectionId, @Param("incidencePercent") Double incidencePercent,
                            @Param("blockId") Long blockId, @Param("problemCode") String problemCode,
                            @Param("inspectedOn") LocalDate inspectedOn);

  record AlertView(Long id, Long planId, Long inspectionId, Long farmId, Long blockId, String problemCode,
                   Double incidencePercent, Double thresholdPercent, Instant createdAt, String reviewNotes,
                   Long reviewedByUserId, Instant reviewedAt, Long version, Instant inspectionCanceledAt) {
    InspectionMonitoringDtos.Alert toAlert() {
      var status = reviewedAt == null ? InspectionMonitoringDtos.AlertStatus.OPEN : InspectionMonitoringDtos.AlertStatus.REVIEWED;
      return new InspectionMonitoringDtos.Alert(id, planId, inspectionId, farmId, blockId, problemCode, incidencePercent,
        thresholdPercent, createdAt, status, reviewNotes, reviewedByUserId, reviewedAt, version, inspectionCanceledAt);
    }
  }
}
