package com.yourco.agro.irrigation;

import com.yourco.agro.auth.FarmMembershipRepository;
import com.yourco.agro.farm.repo.BlockRepository;
import org.springframework.stereotype.Component;

/** The persistence the irrigation workflows coordinate, grouped to keep the service constructor readable. */
@Component
record IrrigationRepositories(
  IrrigationSectorRepository sectors,
  IrrigationSectorRevisionRepository sectorRevisions,
  IrrigationMeasurementRepository measurements,
  IrrigationPlanRepository plans,
  IrrigationPlanRescheduleRepository reschedules,
  IrrigationExecutionRepository executions,
  IrrigationRecurringScheduleRepository recurringSchedules,
  IrrigationRecurringScheduleHistoryRepository scheduleHistory,
  IrrigationWaterSourceRepository waterSources,
  IrrigationWaterQualityRepository waterQuality,
  IrrigationInfrastructureRepository infrastructure,
  IrrigationWaterBalanceRepository waterBalances,
  IrrigationMaintenanceRepository maintenance,
  IrrigationSensorCheckRepository sensorChecks,
  IrrigationTaskRepository tasks,
  IrrigationEventRepository events,
  FarmMembershipRepository memberships,
  BlockRepository blocks) {
}
