package com.yourco.agro.irrigation;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

interface IrrigationRecurringScheduleHistoryRepository extends JpaRepository<IrrigationRecurringScheduleHistory, Long> {
  long countByScheduleId(Long scheduleId);

  List<IrrigationRecurringScheduleHistory> findByScheduleIdOrderByCreatedAtDescIdDesc(Long scheduleId);
}
