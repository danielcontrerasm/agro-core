package com.yourco.agro.irrigation;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.List;
import java.util.Map;

public class IrrigationDtos {
  // Largest value that each NUMERIC(precision, scale) column of V13 can store.
  private static final String MAX_NUMERIC_8_2 = "999999.99";
  private static final String MAX_NUMERIC_8_4 = "9999.9999";
  private static final String MAX_NUMERIC_12_3 = "999999999.999";
  private static final String MAX_NUMERIC_12_4 = "99999999.9999";
  private static final String MAX_NUMERIC_16_3 = "9999999999999.999";
  private static final String MAX_NUMERIC_16_6 = "9999999999.999999";

  public enum WaterSourceType { WELL, RESERVOIR, CANAL, RIVER, RAINWATER, OTHER }
  public enum AssetType { PUMP, VALVE, PIPE, FILTER, METER, DRAIN, CANAL, RESERVOIR, OTHER }
  public enum AssetStatus { ACTIVE, INACTIVE, MAINTENANCE }
  public enum MaintenanceType { FILTER_WASH, PUMP_CHECK, VALVE_CHECK, LEAK_REPAIR, METER_CALIBRATION, DRAIN_CLEANING, OTHER }
  public enum MaintenanceStatus { PLANNED, IN_PROGRESS, COMPLETED, BLOCKED }
  public enum CalibrationStatus { VALID, DUE, FAILED }
  public enum MoistureUnit { VWC_PERCENT, GRAV_PERCENT, KPA }
  public enum VolumeMode { METER, FLOW }
  public enum VolumeUnit { L, M3 }
  public enum RecurrenceUnit { DAILY, WEEKLY }
  public record Sector(@NotNull Long blockId, @NotBlank @Size(max=100) String name,
    @NotNull @DecimalMin(value="0",inclusive=false) @DecimalMax("1000000") BigDecimal areaHa,
    @NotBlank @Size(max=150) String system, @NotBlank @Size(max=150) String waterSource,
    @DecimalMin(value="0",inclusive=false) @DecimalMax("1000000") BigDecimal flowM3h,
    @NotNull MoistureUnit unit, @NotNull @Min(1) @Max(300) Integer depthCm,
    Long sensorDeviceId, @DecimalMin("0") @DecimalMax("1000000") BigDecimal lowerBound,
    @DecimalMin("0") @DecimalMax("1000000") BigDecimal upperBound,
    @NotNull @Min(1) @Max(720) Integer maxAgeHours,
    @NotBlank @Size(max=2000) String technicalBasis) {}
  public record Thresholds(@NotNull @Min(0) Long version,
    @DecimalMin("0") @DecimalMax("1000000") BigDecimal lowerBound,
    @DecimalMin("0") @DecimalMax("1000000") BigDecimal upperBound,
    @NotNull @Min(1) @Max(720) Integer maxAgeHours,
    @NotBlank @Size(max=2000) String technicalBasis) {}
  public record Measurement(@NotNull Long sectorId, @NotNull @PastOrPresent Instant recordedAt,
    @NotNull @DecimalMin("0") @DecimalMax("1000000") BigDecimal value,
    @NotNull MoistureUnit unit, @NotNull @Min(1) @Max(300) Integer depthCm,
    @NotBlank @Size(max=200) String instrument,
    @DecimalMin("0") @DecimalMax("10000") BigDecimal rainMm,
    @Size(max=1000) String drainage, @Size(max=2000) String notes) {}
  public record Plan(@NotNull Long sectorId, @NotNull LocalDate scheduledOn, @NotNull LocalTime scheduledTime,
    @NotNull @DecimalMin(value="0",inclusive=false) @DecimalMax("43200") @Digits(integer=5,fraction=6) BigDecimal durationMinutes,
    @NotNull @DecimalMin(value="0",inclusive=false) @DecimalMax("1000000000") @Digits(integer=10,fraction=6) BigDecimal volumeM3,
    @NotNull Long assigneeId, @NotBlank @Size(max=2000) String justification,
    @NotBlank @Size(max=1000) String instructions) {}
  public record RecurringSchedule(@NotNull Long sectorId, @NotNull LocalDate startDate, @NotNull LocalDate endDate,
    @NotNull LocalTime scheduledTime, @NotNull RecurrenceUnit recurrenceUnit,
    @NotNull @Min(1) @Max(365) Integer recurrenceInterval,
    @NotNull @DecimalMin(value="0",inclusive=false) @DecimalMax("43200") @Digits(integer=5,fraction=6) BigDecimal durationMinutes,
    @NotNull @DecimalMin(value="0",inclusive=false) @DecimalMax("1000000000") @Digits(integer=10,fraction=6) BigDecimal volumeM3,
    @NotNull Long assigneeId, @NotBlank @Size(max=2000) String justification,
    @NotBlank @Size(max=1000) String instructions) {}
  public record RecurringScheduleUpdate(@NotNull Long sectorId, @NotNull LocalDate startDate, @NotNull LocalDate endDate,
    @NotNull LocalTime scheduledTime, @NotNull RecurrenceUnit recurrenceUnit,
    @NotNull @Min(1) @Max(365) Integer recurrenceInterval,
    @NotNull @DecimalMin(value="0",inclusive=false) @DecimalMax("43200") @Digits(integer=5,fraction=6) BigDecimal durationMinutes,
    @NotNull @DecimalMin(value="0",inclusive=false) @DecimalMax("1000000000") @Digits(integer=10,fraction=6) BigDecimal volumeM3,
    @NotNull Long assigneeId, @NotBlank @Size(max=2000) String justification,
    @NotBlank @Size(max=1000) String instructions, @NotNull @Min(0) Long version) {}
  public record RecurringScheduleAction(@NotNull @Min(0) Long version, @Size(max=2000) String reason) {}
  public record Cancel(@NotNull @Min(0) Long version, @NotBlank @Size(max=2000) String reason) {}
  public record ReschedulePlan(@NotNull LocalDate scheduledOn, @NotNull LocalTime scheduledTime,
    @NotBlank @Size(max=2000) String reason, @NotNull @Min(0) Long version) {}
  public record PlanReschedule(long id, long planId, LocalDate previousScheduledOn, LocalTime previousScheduledTime,
    LocalDate scheduledOn, LocalTime scheduledTime, String reason, long changedBy, String changedByName, Instant changedAt) {}
  public record Execution(@NotNull @PastOrPresent Instant startedAt, @NotNull @PastOrPresent Instant endedAt,
    @NotNull @DecimalMin("0") @DecimalMax("43200") @Digits(integer=5,fraction=6) BigDecimal interruptionMinutes,
    @NotNull VolumeMode volumeMode, VolumeUnit meterUnit,
    @DecimalMin("0") @DecimalMax("1000000000000") BigDecimal meterStart,
    @DecimalMin("0") @DecimalMax("1000000000000") BigDecimal meterEnd,
    @DecimalMin(value="0",inclusive=false) @DecimalMax("1000000") BigDecimal flowM3h,
    @Size(max=2000) String varianceReason, @Size(max=2000) String notes) {}
  public record WaterSource(@NotNull Long farmId, @NotBlank @Size(max=150) String name, @NotNull WaterSourceType sourceType,
    @DecimalMin("-90") @DecimalMax("90") BigDecimal latitude, @DecimalMin("-180") @DecimalMax("180") BigDecimal longitude,
    @DecimalMin("0") @DecimalMax(MAX_NUMERIC_16_3) BigDecimal capacityM3, @Size(max=2000) String notes) {}
  public record WaterSourceUpdate(@NotBlank @Size(max=150) String name, @NotNull WaterSourceType sourceType,
    @DecimalMin("-90") @DecimalMax("90") BigDecimal latitude, @DecimalMin("-180") @DecimalMax("180") BigDecimal longitude,
    @DecimalMin("0") @DecimalMax(MAX_NUMERIC_16_3) BigDecimal capacityM3, @NotNull Boolean active, @Size(max=2000) String notes,
    @NotNull @Min(0) Long version) {}
  public record WaterQuality(@NotNull @PastOrPresent LocalDate sampledOn, @DecimalMin("0") @DecimalMax("14") BigDecimal ph,
    @DecimalMin("0") @DecimalMax(MAX_NUMERIC_12_4) BigDecimal conductivityDsM, @DecimalMin("0") @DecimalMax(MAX_NUMERIC_12_3) BigDecimal salinityPpm,
    @DecimalMin("0") @DecimalMax(MAX_NUMERIC_12_3) BigDecimal suspendedSolidsMgL, @Size(max=300) String laboratoryReference, @Size(max=2000) String notes) {}
  public record WaterQualityUpdate(@NotNull Long sourceId, @NotNull @PastOrPresent LocalDate sampledOn,
    @DecimalMin("0") @DecimalMax("14") BigDecimal ph, @DecimalMin("0") @DecimalMax(MAX_NUMERIC_12_4) BigDecimal conductivityDsM,
    @DecimalMin("0") @DecimalMax(MAX_NUMERIC_12_3) BigDecimal salinityPpm, @DecimalMin("0") @DecimalMax(MAX_NUMERIC_12_3) BigDecimal suspendedSolidsMgL,
    @Size(max=300) String laboratoryReference, @Size(max=2000) String notes,
    @NotNull @Min(0) Long version) {}
  public record Infrastructure(@NotNull Long farmId, Long blockId, Long sourceId, @NotNull AssetType assetType,
    @NotBlank @Size(max=100) String code, @DecimalMin("-90") @DecimalMax("90") BigDecimal latitude,
    @DecimalMin("-180") @DecimalMax("180") BigDecimal longitude, @NotNull AssetStatus status, @Size(max=2000) String notes) {}
  public record InfrastructureUpdate(Long blockId, Long sourceId, @NotNull AssetType assetType,
    @NotBlank @Size(max=100) String code, @DecimalMin("-90") @DecimalMax("90") BigDecimal latitude,
    @DecimalMin("-180") @DecimalMax("180") BigDecimal longitude, @NotNull AssetStatus status,
    @Size(max=2000) String notes, @NotNull @Min(0) Long version) {}
  public record WaterBalance(@NotNull Long sectorId, @NotNull @PastOrPresent LocalDate balanceDate,
    @NotNull @DecimalMin("0") @DecimalMax(MAX_NUMERIC_12_3) BigDecimal rainfallMm, @DecimalMin("0") @DecimalMax(MAX_NUMERIC_12_3) BigDecimal et0Mm,
    @DecimalMin("0") @DecimalMax(MAX_NUMERIC_8_4) BigDecimal cropCoefficient, @DecimalMin("0.01") @DecimalMax(MAX_NUMERIC_8_2) BigDecimal rootDepthCm,
    @DecimalMin("0") @DecimalMax(MAX_NUMERIC_12_3) BigDecimal availableWaterMm, @DecimalMin("0") @DecimalMax(MAX_NUMERIC_16_6) BigDecimal requiredVolumeM3,
    @DecimalMin("0") @DecimalMax(MAX_NUMERIC_16_6) BigDecimal appliedVolumeM3, @DecimalMin("0") @DecimalMax(MAX_NUMERIC_12_3) BigDecimal deficitMm, @Size(max=2000) String notes) {}
  public record WaterBalanceUpdate(@NotNull Long sectorId, @NotNull @PastOrPresent LocalDate balanceDate,
    @NotNull @DecimalMin("0") @DecimalMax(MAX_NUMERIC_12_3) BigDecimal rainfallMm, @DecimalMin("0") @DecimalMax(MAX_NUMERIC_12_3) BigDecimal et0Mm,
    @DecimalMin("0") @DecimalMax(MAX_NUMERIC_8_4) BigDecimal cropCoefficient, @DecimalMin("0.01") @DecimalMax(MAX_NUMERIC_8_2) BigDecimal rootDepthCm,
    @DecimalMin("0") @DecimalMax(MAX_NUMERIC_12_3) BigDecimal availableWaterMm, @DecimalMin("0") @DecimalMax(MAX_NUMERIC_16_6) BigDecimal requiredVolumeM3,
    @DecimalMin("0") @DecimalMax(MAX_NUMERIC_16_6) BigDecimal appliedVolumeM3, @DecimalMin("0") @DecimalMax(MAX_NUMERIC_12_3) BigDecimal deficitMm, @Size(max=2000) String notes,
    @NotNull @Min(0) Long version) {}
  public record Maintenance(@NotNull MaintenanceType maintenanceType, @NotNull LocalDate scheduledOn,
    Long sectorId, Long infrastructureId, @NotNull MaintenanceStatus status, @PastOrPresent LocalDate completedOn,
    @DecimalMin("0") @DecimalMax(MAX_NUMERIC_12_3) BigDecimal pressureKpa, @DecimalMin("0") @DecimalMax(MAX_NUMERIC_12_3) BigDecimal flowM3h, @Size(max=2000) String notes) {}
  public record MaintenanceUpdate(@NotNull MaintenanceType maintenanceType, @NotNull LocalDate scheduledOn,
    Long sectorId, Long infrastructureId, @NotNull MaintenanceStatus status, @PastOrPresent LocalDate completedOn,
    @DecimalMin("0") @DecimalMax(MAX_NUMERIC_12_3) BigDecimal pressureKpa, @DecimalMin("0") @DecimalMax(MAX_NUMERIC_12_3) BigDecimal flowM3h, @Size(max=2000) String notes,
    @NotNull @Min(0) Long version) {}
  public record SensorCheck(@NotNull Long sectorId, @NotNull Long sensorDeviceId, @NotNull @PastOrPresent LocalDate checkedOn,
    @NotNull CalibrationStatus calibrationStatus, @DecimalMin("0") @DecimalMax(MAX_NUMERIC_16_6) BigDecimal referenceValue,
    @DecimalMin("0") @DecimalMax(MAX_NUMERIC_16_6) BigDecimal observedValue, @Size(max=150) String technician, @Size(max=2000) String notes) {}
  public record SensorCheckUpdate(@NotNull Long sectorId, @NotNull Long sensorDeviceId,
    @NotNull @PastOrPresent LocalDate checkedOn, @NotNull CalibrationStatus calibrationStatus,
    @DecimalMin("0") @DecimalMax(MAX_NUMERIC_16_6) BigDecimal referenceValue, @DecimalMin("0") @DecimalMax(MAX_NUMERIC_16_6) BigDecimal observedValue,
    @Size(max=150) String technician, @Size(max=2000) String notes, @NotNull @Min(0) Long version) {}

  /** Plans from newest to oldest. nextCursor is null on the last page and total appears only on the first one. */
  public record PlanPage(List<Map<String,Object>> items, String nextCursor, Long total) {}

  /** Executions from the last to finish. nextCursor is null on the last page and totals appears only on the first one. */
  public record ExecutionPage(List<Map<String,Object>> items, String nextCursor, ExecutionTotals totals) {}

  public record ExecutionTotals(long count, BigDecimal volumeM3, BigDecimal durationMinutes, long sectorCount,
                                long meteredCount) {}
}
