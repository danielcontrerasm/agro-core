package com.yourco.agro.telemetry;

import com.yourco.agro.auth.FarmAccess;
import com.yourco.agro.farm.entity.Block;
import com.yourco.agro.farm.repo.BlockRepository;
import com.yourco.agro.farm.repo.FarmRepository;
import jakarta.transaction.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class TelemetryService {
  // Field devices drift, so a reading may arrive dated slightly ahead of the server.
  private static final Duration CLOCK_TOLERANCE = Duration.ofMinutes(5);

  private final SensorDeviceRepository devices;
  private final SensorReadingRepository readings;
  private final AlertRuleRepository rules;
  private final FarmRepository farms;
  private final BlockRepository blocks;
  private final FarmAccess access;
  private final SensorAlertRepository alerts;

  public TelemetryService(SensorDeviceRepository devices, SensorReadingRepository readings,
                          AlertRuleRepository rules, FarmRepository farms, BlockRepository blocks,
                          FarmAccess access, SensorAlertRepository alerts) {
    this.devices = devices; this.readings = readings; this.rules = rules; this.farms = farms;
    this.blocks = blocks; this.access = access; this.alerts = alerts;
  }

  @Transactional
  public SensorDevice createDevice(TelemetryDtos.CreateDeviceRequest request) {
    access.require(request.farmId, true);
    if (devices.existsByDeviceKey(request.deviceKey)) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, "Device key already exists");
    }
    var device = new SensorDevice();
    device.setFarm(farms.findById(request.farmId).orElseThrow());
    if (request.blockId != null) {
      device.setBlock(requireFarmBlock(request.farmId, request.blockId));
    }
    device.setName(request.name); device.setDeviceKey(request.deviceKey);
    return devices.save(device);
  }

  /** A device or rule shows its block to every member of the farm, so the block has to be of the same farm. */
  private Block requireFarmBlock(long farmId, long blockId) {
    long blockFarmId = access.blockFarm(blockId);
    access.require(blockFarmId, true);
    if (blockFarmId != farmId) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El bloque no pertenece a la finca");
    }
    return blocks.findById(blockId).orElseThrow();
  }

  public List<SensorDevice> listDevices(Long farmId) {
    if (farmId != null) access.require(farmId, false);
    var farmIds = farmId == null ? access.farmIds() : List.of(farmId);
    return farmIds.stream().flatMap(id -> devices.findByFarm_Id(id).stream()).toList();
  }

  @Transactional
  public SensorReading ingest(Long deviceId, TelemetryDtos.CreateReadingRequest request) {
    var device = requireDevice(deviceId);
    access.require(device.getFarm().getId(), false);
    if (request.soilMoisture == null && request.airHumidity == null && request.airTemperature == null && request.soilTemperature == null) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "At least one sensor value is required");
    }
    if (request.recordedAt.isAfter(Instant.now().plus(CLOCK_TOLERANCE))) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "recordedAt must not be in the future");
    }
    var reading = new SensorReading(); reading.setDevice(device); reading.setRecordedAt(request.recordedAt);
    reading.setSoilMoisture(request.soilMoisture); reading.setAirHumidity(request.airHumidity);
    reading.setAirTemperature(request.airTemperature); reading.setSoilTemperature(request.soilTemperature);
    var saved = readings.save(reading);
    evaluateAlerts(device, saved);
    return saved;
  }

  public List<SensorReading> readings(Long deviceId, Instant from, Instant to) {
    var device = requireDevice(deviceId);
    access.require(device.getFarm().getId(), false);
    return readings.findTop100ByDevice_IdAndRecordedAtBetweenOrderByRecordedAtDesc(deviceId,
      from == null ? Instant.EPOCH : from, to == null ? Instant.now() : to);
  }

  @Transactional
  public AlertRule createRule(TelemetryDtos.CreateRuleRequest request) {
    access.require(request.farmId, true);
    if (!List.of("LT", "LTE", "GT", "GTE").contains(request.operator)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid alert operator");
    if (!List.of("INFO", "WARNING", "CRITICAL").contains(request.severity)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid alert severity");
    var rule = new AlertRule(); rule.setFarm(farms.findById(request.farmId).orElseThrow()); rule.setMetric(request.metric);
    if (request.blockId != null) rule.setBlock(requireFarmBlock(request.farmId, request.blockId));
    rule.setOperator(request.operator); rule.setThreshold(request.threshold); rule.setSeverity(request.severity); rule.setMessage(request.message);
    return rules.save(rule);
  }

  public List<Map<String, Object>> alerts(Long farmId, String status) {
    if (farmId != null) access.require(farmId, false);
    var farmIds = farmId == null ? access.farmIds() : List.of(farmId);
    if (status == null) {
      return farmIds.stream().flatMap(id -> this.alerts.findByFarmIdOrderByCreatedAtDesc(id).stream())
        .map(TelemetryService::toAlertRow).toList();
    }
    return farmIds.stream().flatMap(id -> this.alerts.findByFarmIdAndStatusOrderByCreatedAtDesc(id, status).stream())
      .map(TelemetryService::toAlertRow).toList();
  }

  @Transactional
  public void acknowledge(Long alertId) {
    Long farmId = alerts.findFarmId(alertId).orElse(null);
    access.require(farmId, false);
    alerts.acknowledge(alertId);
  }

  private SensorDevice requireDevice(Long deviceId) {
    return devices.findById(deviceId)
      .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Sensor not found"));
  }

  private void evaluateAlerts(SensorDevice device, SensorReading reading) {
    for (var rule : rules.findByFarm_IdAndActiveTrue(device.getFarm().getId())) {
      if (rule.getBlock() != null && (device.getBlock() == null || !rule.getBlock().getId().equals(device.getBlock().getId()))) continue;
      Double value = metricValue(rule.getMetric(), reading);
      if (value == null || !matches(rule.getOperator(), value, rule.getThreshold())) continue;
      // One open alert is enough until someone acknowledges it.
      if (alerts.hasOpenAlert(rule.getId(), device.getId())) continue;
      Long blockId = device.getBlock() == null ? null : device.getBlock().getId();
      var alert = new SensorAlert();
      alert.setRuleId(rule.getId());
      alert.setReadingId(reading.getId());
      alert.setFarmId(device.getFarm().getId());
      alert.setBlockId(blockId);
      alert.setMetric(rule.getMetric().name());
      alert.setValue(value);
      alert.setSeverity(rule.getSeverity());
      alert.setMessage(rule.getMessage());
      alerts.save(alert);
    }
  }

  // Keeps the snake_case keys that the alert endpoint already returns.
  private static Map<String, Object> toAlertRow(SensorAlert alert) {
    Map<String, Object> row = new LinkedHashMap<>();
    row.put("id", alert.getId());
    row.put("rule_id", alert.getRuleId());
    row.put("block_id", alert.getBlockId());
    row.put("metric", alert.getMetric());
    row.put("value", alert.getValue());
    row.put("severity", alert.getSeverity());
    row.put("message", alert.getMessage());
    row.put("status", alert.getStatus());
    row.put("created_at", alert.getCreatedAt());
    return row;
  }

  private Double metricValue(TelemetryMetric metric, SensorReading reading) {
    return switch (metric) {
      case SOIL_MOISTURE -> reading.getSoilMoisture(); case AIR_HUMIDITY -> reading.getAirHumidity();
      case AIR_TEMPERATURE -> reading.getAirTemperature(); case SOIL_TEMPERATURE -> reading.getSoilTemperature();
    };
  }

  private boolean matches(String operator, double value, double threshold) {
    return switch (operator) { case "LT" -> value < threshold; case "LTE" -> value <= threshold; case "GT" -> value > threshold; case "GTE" -> value >= threshold; default -> false; };
  }
}
