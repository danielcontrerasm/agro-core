package com.yourco.agro.analytics;

import com.yourco.agro.farm.entity.Block;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

interface InputReportRepository extends Repository<Block, Long> {
  @Query("""
    select new com.yourco.agro.analytics.InputReportRepository$ApplicationRow(
      b.id, b.code, f.name, p.details, a.quantity, e.occurredAt)
    from FertilizationApplication a join FertilizationPlan p on p.id = a.planId join FieldEvent e on e.id = a.eventId
      join Block b on b.id = p.blockId join b.field f
    where f.farm.id = :farmId and e.occurredAt >= :start and e.occurredAt < :end
      and (:fieldId is null or f.id = :fieldId) and (:blockId is null or b.id = :blockId)
    order by a.id
    """)
  List<ApplicationRow> findApplications(@Param("farmId") Long farmId, @Param("fieldId") Long fieldId, @Param("blockId") Long blockId,
                                        @Param("start") Instant start, @Param("end") Instant end);

  // An application leaves the stock on the day it happened. Other movements, including the
  // adjustment of a corrected application, only have the instant of the record.
  @Query("""
    select new com.yourco.agro.analytics.InputReportRepository$MovementTotal(l.productId, m.direction, sum(m.quantity))
    from InventoryMovement m join InventoryLot l on l.id = m.lotId
    where m.farmId = :farmId
      and (m.appliedOn between :from and :until or (m.appliedOn is null and m.createdAt >= :start and m.createdAt < :end))
    group by l.productId, m.direction
    """)
  List<MovementTotal> sumMovements(@Param("farmId") Long farmId, @Param("from") LocalDate from, @Param("until") LocalDate until,
                                   @Param("start") Instant start, @Param("end") Instant end);

  record ApplicationRow(Long blockId, String blockCode, String fieldName, String planDetails, BigDecimal quantity, Instant occurredAt) {}

  record MovementTotal(Long productId, String direction, BigDecimal quantity) {}
}
