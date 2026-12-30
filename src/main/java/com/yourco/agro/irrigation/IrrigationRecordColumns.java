package com.yourco.agro.irrigation;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds the JSON bodies of the water management records exactly as the endpoints have published them.
 * Create and update responses use the column names in table order. The farm listing uses the same columns
 * in camelCase, the field names the irrigation page reads.
 */
final class IrrigationRecordColumns {
  static final List<String> WATER_SOURCE_LISTING = List.of("id", "farm_id", "name", "source_type", "latitude",
    "longitude", "capacity_m3", "active", "notes", "version", "created_by", "created_at");
  static final List<String> WATER_QUALITY_LISTING = List.of("id", "source_id", "sampled_on", "ph",
    "conductivity_ds_m", "salinity_ppm", "suspended_solids_mg_l", "laboratory_reference", "notes", "version",
    "created_by", "created_at");
  static final List<String> INFRASTRUCTURE_LISTING = List.of("id", "farm_id", "block_id", "source_id", "asset_type",
    "code", "latitude", "longitude", "status", "notes", "version", "created_by", "created_at");
  static final List<String> WATER_BALANCE_LISTING = List.of("id", "sector_id", "balance_date", "rainfall_mm",
    "et0_mm", "crop_coefficient", "root_depth_cm", "available_water_mm", "required_volume_m3", "applied_volume_m3",
    "deficit_mm", "notes", "version", "created_by", "created_at");
  static final List<String> MAINTENANCE_LISTING = List.of("id", "sector_id", "infrastructure_id", "maintenance_type",
    "scheduled_on", "completed_on", "status", "pressure_kpa", "flow_m3h", "notes", "task_id", "version",
    "created_by", "created_at");
  static final List<String> SENSOR_CHECK_LISTING = List.of("id", "sector_id", "sensor_device_id", "checked_on",
    "calibration_status", "reference_value", "observed_value", "technician", "notes", "version", "created_by",
    "created_at");
  static final List<String> SCHEDULE_HISTORY_LISTING = List.of("id", "schedule_id", "action", "details",
    "created_by", "created_at");

  private IrrigationRecordColumns() {
  }

  static Map<String, Object> listing(Map<String, Object> columns, List<String> names) {
    var row = new LinkedHashMap<String, Object>();
    for (var name : names) {
      row.put(camelCase(name), columns.get(name));
    }
    return row;
  }

  private static String camelCase(String column) {
    var name = new StringBuilder();
    boolean upper = false;
    for (char character : column.toCharArray()) {
      if (character == '_') {
        upper = true;
      } else {
        name.append(upper ? Character.toUpperCase(character) : character);
        upper = false;
      }
    }
    return name.toString();
  }

  static Map<String, Object> of(IrrigationWaterSource source) {
    var columns = new LinkedHashMap<String, Object>();
    columns.put("id", source.getId());
    columns.put("farm_id", source.getFarmId());
    columns.put("name", source.getName());
    columns.put("source_type", source.getSourceType());
    columns.put("latitude", source.getLatitude());
    columns.put("longitude", source.getLongitude());
    columns.put("capacity_m3", source.getCapacityM3());
    columns.put("active", source.getActive());
    columns.put("notes", source.getNotes());
    columns.put("version", source.getVersion());
    columns.put("created_by", source.getCreatedBy());
    columns.put("created_at", source.getCreatedAt());
    return columns;
  }

  static Map<String, Object> of(IrrigationWaterQuality quality) {
    var columns = new LinkedHashMap<String, Object>();
    columns.put("id", quality.getId());
    columns.put("source_id", quality.getSourceId());
    columns.put("sampled_on", quality.getSampledOn());
    columns.put("ph", quality.getPh());
    columns.put("conductivity_ds_m", quality.getConductivityDsM());
    columns.put("salinity_ppm", quality.getSalinityPpm());
    columns.put("suspended_solids_mg_l", quality.getSuspendedSolidsMgL());
    columns.put("laboratory_reference", quality.getLaboratoryReference());
    columns.put("notes", quality.getNotes());
    columns.put("created_by", quality.getCreatedBy());
    columns.put("created_at", quality.getCreatedAt());
    columns.put("version", quality.getVersion());
    return columns;
  }

  static Map<String, Object> of(IrrigationInfrastructure infrastructure) {
    var columns = new LinkedHashMap<String, Object>();
    columns.put("id", infrastructure.getId());
    columns.put("farm_id", infrastructure.getFarmId());
    columns.put("block_id", infrastructure.getBlockId());
    columns.put("source_id", infrastructure.getSourceId());
    columns.put("asset_type", infrastructure.getAssetType());
    columns.put("code", infrastructure.getCode());
    columns.put("latitude", infrastructure.getLatitude());
    columns.put("longitude", infrastructure.getLongitude());
    columns.put("status", infrastructure.getStatus());
    columns.put("notes", infrastructure.getNotes());
    columns.put("version", infrastructure.getVersion());
    columns.put("created_by", infrastructure.getCreatedBy());
    columns.put("created_at", infrastructure.getCreatedAt());
    return columns;
  }

  static Map<String, Object> of(IrrigationWaterBalance balance) {
    var columns = new LinkedHashMap<String, Object>();
    columns.put("id", balance.getId());
    columns.put("sector_id", balance.getSectorId());
    columns.put("balance_date", balance.getBalanceDate());
    columns.put("rainfall_mm", balance.getRainfallMm());
    columns.put("et0_mm", balance.getEt0Mm());
    columns.put("crop_coefficient", balance.getCropCoefficient());
    columns.put("root_depth_cm", balance.getRootDepthCm());
    columns.put("available_water_mm", balance.getAvailableWaterMm());
    columns.put("required_volume_m3", balance.getRequiredVolumeM3());
    columns.put("applied_volume_m3", balance.getAppliedVolumeM3());
    columns.put("deficit_mm", balance.getDeficitMm());
    columns.put("notes", balance.getNotes());
    columns.put("created_by", balance.getCreatedBy());
    columns.put("created_at", balance.getCreatedAt());
    columns.put("version", balance.getVersion());
    return columns;
  }

  static Map<String, Object> of(IrrigationMaintenance maintenance) {
    var columns = new LinkedHashMap<String, Object>();
    columns.put("id", maintenance.getId());
    columns.put("sector_id", maintenance.getSectorId());
    columns.put("infrastructure_id", maintenance.getInfrastructureId());
    columns.put("maintenance_type", maintenance.getMaintenanceType());
    columns.put("scheduled_on", maintenance.getScheduledOn());
    columns.put("completed_on", maintenance.getCompletedOn());
    columns.put("status", maintenance.getStatus());
    columns.put("pressure_kpa", maintenance.getPressureKpa());
    columns.put("flow_m3h", maintenance.getFlowM3h());
    columns.put("notes", maintenance.getNotes());
    columns.put("task_id", maintenance.getTaskId());
    columns.put("created_by", maintenance.getCreatedBy());
    columns.put("created_at", maintenance.getCreatedAt());
    columns.put("version", maintenance.getVersion());
    return columns;
  }

  static Map<String, Object> of(IrrigationSensorCheck check) {
    var columns = new LinkedHashMap<String, Object>();
    columns.put("id", check.getId());
    columns.put("sector_id", check.getSectorId());
    columns.put("sensor_device_id", check.getSensorDeviceId());
    columns.put("checked_on", check.getCheckedOn());
    columns.put("calibration_status", check.getCalibrationStatus());
    columns.put("reference_value", check.getReferenceValue());
    columns.put("observed_value", check.getObservedValue());
    columns.put("technician", check.getTechnician());
    columns.put("notes", check.getNotes());
    columns.put("created_by", check.getCreatedBy());
    columns.put("created_at", check.getCreatedAt());
    columns.put("version", check.getVersion());
    return columns;
  }

  static Map<String, Object> of(IrrigationRecurringScheduleHistory history) {
    var columns = new LinkedHashMap<String, Object>();
    columns.put("id", history.getId());
    columns.put("schedule_id", history.getScheduleId());
    columns.put("action", history.getAction());
    columns.put("details", history.getDetails());
    columns.put("created_by", history.getCreatedBy());
    columns.put("created_at", history.getCreatedAt());
    return columns;
  }
}
