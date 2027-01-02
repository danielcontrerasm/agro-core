package com.yourco.agro.analytics;

import com.yourco.agro.events.entity.EventType;
import com.yourco.agro.farm.FarmBusinessDate;
import com.yourco.agro.farm.entity.Block;
import com.yourco.agro.monitoring.MonitoringRecordType;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

interface FarmReportRepository extends Repository<Block, Long> {
  @Query("""
    select new com.yourco.agro.analytics.FarmReportRepository$BlockRow(b.id, b.code, f.name, b.areaHa)
    from Block b join b.field f
    where f.farm.id = :farmId and (:fieldId is null or f.id = :fieldId) and (:blockId is null or b.id = :blockId)
    order by f.name, b.code, b.id
    """)
  List<BlockRow> findBlocks(@Param("farmId") Long farmId, @Param("fieldId") Long fieldId, @Param("blockId") Long blockId);

  // Records saved before the harvest date existed only have the instant of the record.
  @Query("""
    select new com.yourco.agro.analytics.FarmReportRepository$HarvestRow(
      r.actualHarvestDate, r.recordedAt, b.id, coalesce(f.name, blockField.name), lower(trim(r.yieldUnit)),
      r.harvestedQuantity, r.estimatedYield, r.rejectedQuantity, upper(trim(r.qualityGrade)))
    from CropMonitoringRecord r left join r.field f left join r.block b left join b.field blockField
    where coalesce(f.farm.id, blockField.farm.id) = :farmId
      and r.recordType = com.yourco.agro.monitoring.MonitoringRecordType.HARVEST
      and (r.actualHarvestDate between :from and :until
        or (r.actualHarvestDate is null and r.recordedAt >= :start and r.recordedAt < :end))
      and (:fieldId is null or coalesce(f.id, blockField.id) = :fieldId) and (:blockId is null or b.id = :blockId)
    """)
  List<HarvestRow> findHarvests(@Param("farmId") Long farmId, @Param("fieldId") Long fieldId, @Param("blockId") Long blockId,
                                @Param("from") LocalDate from, @Param("until") LocalDate until,
                                @Param("start") Instant start, @Param("end") Instant end);

  @Query("""
    select new com.yourco.agro.analytics.FarmReportRepository$MonitoringRow(r.recordType, r.recordedAt)
    from CropMonitoringRecord r left join r.field f left join r.block b left join b.field blockField
    where coalesce(f.farm.id, blockField.farm.id) = :farmId
      and r.recordType <> com.yourco.agro.monitoring.MonitoringRecordType.HARVEST
      and r.recordedAt >= :start and r.recordedAt < :end
      and (:fieldId is null or coalesce(f.id, blockField.id) = :fieldId) and (:blockId is null or b.id = :blockId)
    """)
  List<MonitoringRow> findOtherMonitoring(@Param("farmId") Long farmId, @Param("fieldId") Long fieldId,
                                          @Param("blockId") Long blockId, @Param("start") Instant start,
                                          @Param("end") Instant end);

  @Query("""
    select new com.yourco.agro.analytics.FarmReportRepository$EventRow(e.eventType, e.occurredAt)
    from FieldEvent e left join e.block b left join b.field f
      left join e.row r left join r.block rowBlock left join rowBlock.field rowField
    where coalesce(f.farm.id, rowField.farm.id) = :farmId and e.occurredAt >= :start and e.occurredAt < :end
      and (:fieldId is null or coalesce(f.id, rowField.id) = :fieldId)
      and (:blockId is null or coalesce(b.id, rowBlock.id) = :blockId)
    """)
  List<EventRow> findEvents(@Param("farmId") Long farmId, @Param("fieldId") Long fieldId, @Param("blockId") Long blockId,
                            @Param("start") Instant start, @Param("end") Instant end);

  // The whole history is needed: a later visit, even through an annulled one, closes the pending visit of its origin.
  @Query("""
    select new com.yourco.agro.analytics.FarmReportRepository$InspectionRow(
      i.id, i.parentInspectionId, i.blockId, i.problemCode, p.name, p.category, p.active, i.inspectedAt,
      i.inspectedPlants, i.affectedPlants, i.severityPercent, i.assessmentStatus, i.resolved, i.canceledAt,
      coalesce(i.scheduledVisitDate, i.nextVisit))
    from PhytosanitaryInspection i join PhytosanitaryProblem p on p.code = i.problemCode
    join Block b on b.id = i.blockId
    where b.field.farm.id = :farmId
    order by i.id
    """)
  List<InspectionRow> findInspections(@Param("farmId") Long farmId);

  @Query("""
    select coalesce(sum(e.volumeM3), 0)
    from IrrigationExecution e join IrrigationPlan p on p.id = e.planId
    join IrrigationSector s on s.id = p.sectorId join Block b on b.id = s.blockId join b.field f
    where f.farm.id = :farmId and e.startedAt >= :start and e.startedAt < :end
      and (:fieldId is null or f.id = :fieldId) and (:blockId is null or b.id = :blockId)
    """)
  BigDecimal sumAppliedWater(@Param("farmId") Long farmId, @Param("fieldId") Long fieldId, @Param("blockId") Long blockId,
                             @Param("start") Instant start, @Param("end") Instant end);

  // Workers only see their own tasks, like in the task list. Canceled and withdrawn tasks are not pending work.
  @Query("""
    select new com.yourco.agro.analytics.FarmReportRepository$WorkRow(t.scheduledDate, t.blockId, t.status)
    from FarmTask t join FarmMembership m on m.farmId = t.farmId and m.userId = :userId and m.status = 'ACTIVE'
    left join Block b on b.id = t.blockId
    where t.farmId = :farmId and t.scheduledDate between :from and :until
      and (m.role <> 'WORKER' or t.assigneeId = m.userId)
      and t.canceled = false and t.fertilizationCanceled = false
      and (t.inspectionWorkActive is null or t.inspectionWorkActive = true or t.status = 'completed')
      and (:fieldId is null or coalesce(t.fieldId, b.field.id) = :fieldId) and (:blockId is null or t.blockId = :blockId)
    """)
  List<WorkRow> findTasks(@Param("farmId") Long farmId, @Param("userId") Long userId, @Param("fieldId") Long fieldId,
                          @Param("blockId") Long blockId, @Param("from") LocalDate from, @Param("until") LocalDate until);

  @Query("""
    select new com.yourco.agro.analytics.FarmReportRepository$WorkRow(a.scheduledFor, a.blockId, a.status)
    from PreventiveMeasureAssignment a join Block b on b.id = a.blockId
    where b.field.farm.id = :farmId and a.scheduledFor between :from and :until
      and (:fieldId is null or b.field.id = :fieldId) and (:blockId is null or b.id = :blockId)
    """)
  List<WorkRow> findPreventiveWork(@Param("farmId") Long farmId, @Param("fieldId") Long fieldId, @Param("blockId") Long blockId,
                                   @Param("from") LocalDate from, @Param("until") LocalDate until);

  /** The block is null for tasks of a whole field. */
  record WorkRow(LocalDate date, Long blockId, String status) {}

  record BlockRow(Long id, String code, String fieldName, Double areaHa) {}

  record HarvestRow(LocalDate harvestDate, Instant recordedAt, Long blockId, String fieldName, String unit,
                    Double harvested, Double estimated, Double rejected, String qualityGrade) {}

  record MonitoringRow(MonitoringRecordType type, Instant recordedAt) {}

  record EventRow(EventType type, Instant occurredAt) {}

  record InspectionRow(Long id, Long parentId, Long blockId, String problemCode, String problemName, String problemCategory,
                       Boolean problemActive, Instant inspectedAt, Integer inspectedPlants, Integer affectedPlants, Double severityPercent,
                       String assessmentStatus, Boolean resolved, Instant canceledAt, LocalDate dueDate) {
    LocalDate inspectedOn() {
      return FarmBusinessDate.from(inspectedAt);
    }
  }
}
