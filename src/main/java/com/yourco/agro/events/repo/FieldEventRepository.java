package com.yourco.agro.events.repo;

import com.yourco.agro.events.entity.FieldEvent;
import com.yourco.agro.events.entity.EventType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface FieldEventRepository extends JpaRepository<FieldEvent, Long>, EventHistoryQueries {

  // The event JSON nests the whole location, so it is fetched here. The block decides the farm, as in FarmAccess.eventFarm.
  @Query("select e from FieldEvent e " +
         "left join fetch e.block b left join fetch b.field bf left join fetch bf.farm " +
         "left join fetch e.row r left join fetch r.block rb left join fetch rb.field rf left join fetch rf.farm " +
         "where coalesce(bf.farm.id, rf.farm.id) in :farmIds " +
         "and (cast(:from as timestamp) is null or e.occurredAt >= :from) " +
         "and (cast(:to as timestamp) is null or e.occurredAt <= :to) " +
         "and (cast(:eventType as string) is null or e.eventType = :eventType) " +
         "and (:blockId is null or e.block.id = :blockId) " +
         "and (:rowId is null or e.row.id = :rowId) " +
         "order by e.id")
  List<FieldEvent> search(
    @Param("farmIds") Collection<Long> farmIds,
    @Param("from") Instant from,
    @Param("to") Instant to,
    @Param("eventType") EventType eventType,
    @Param("blockId") Long blockId,
    @Param("rowId") Long rowId
  );

  @Query("select e.row.id, max(od.severity), count(e.id), max(e.occurredAt) " +
         "from FieldEvent e join ObservationDetail od on od.eventId = e.id " +
         "where e.eventType = 'SCOUTING_OBSERVATION' and e.row is not null " +
         "and e.row.block.field.farm.id in :farmIds " +
         "and (cast(:from as timestamp) is null or e.occurredAt >= :from) " +
         "and (cast(:to as timestamp) is null or e.occurredAt <= :to) " +
         "group by e.row.id order by e.row.id")
  List<Object[]> aggregateRowDisease(
    @Param("farmIds") Collection<Long> farmIds,
    @Param("from") Instant from,
    @Param("to") Instant to
  );
}
