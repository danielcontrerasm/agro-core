package com.yourco.agro.irrigation;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

interface IrrigationRecurringScheduleHistoryRepository extends JpaRepository<IrrigationRecurringScheduleHistory, Long> {
  @Query("""
    select new com.yourco.agro.irrigation.IrrigationRecurringScheduleHistoryRepository$HistoryCount(h.scheduleId, count(h))
    from IrrigationRecurringScheduleHistory h where h.scheduleId in :scheduleIds group by h.scheduleId
    """)
  List<HistoryCount> countChanges(@Param("scheduleIds") Collection<Long> scheduleIds);

  record HistoryCount(Long scheduleId, Long changes) {
  }

  List<IrrigationRecurringScheduleHistory> findByScheduleIdOrderByCreatedAtDescIdDesc(Long scheduleId);
}
