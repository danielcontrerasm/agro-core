package com.yourco.agro.irrigation;

import com.yourco.agro.irrigation.IrrigationSensorCheckRepository.Calibration;
import com.yourco.agro.irrigation.IrrigationSensorReadingRepository.SectorReading;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * Reads soil moisture for irrigation sectors and marks the sensor readings taken under a failed calibration.
 * Checks are dated in UTC. Only a successful check clears a failure; DUE is a reminder.
 */
@Repository
public class IrrigationMoistureReadingRepository {
  record ManualReading(long id, String details, long createdBy, String createdAt) {}
  public record MoistureReading(long sectorId, long id, Instant recordedAt, double moisture, boolean calibrationFailed) {}

  private static final int RECENT_SENSOR_READINGS = 100;

  private final IrrigationMeasurementRepository measurements;
  private final IrrigationSensorReadingRepository sensorReadings;
  private final IrrigationSensorCheckRepository sensorChecks;

  public IrrigationMoistureReadingRepository(IrrigationMeasurementRepository measurements,
                                             IrrigationSensorReadingRepository sensorReadings,
                                             IrrigationSensorCheckRepository sensorChecks) {
    this.measurements = measurements;
    this.sensorReadings = sensorReadings;
    this.sensorChecks = sensorChecks;
  }

  List<ManualReading> findRecentManual(long sectorId, int limit) {
    return measurements.findBySectorIdOrderByRecordedAtDescIdDesc(sectorId, Limit.of(limit)).stream()
      .map(measurement -> new ManualReading(measurement.getId(), measurement.getDetails(), measurement.getCreatedBy(),
        measurement.getCreatedAt().toString()))
      .toList();
  }

  List<MoistureReading> findRecent(long sectorId, double maxMoisture) {
    var calibrations = CalibrationHistory.of(sensorChecks.findSectorCalibrations(sectorId));
    return sensorReadings.findNewest(sectorId, maxMoisture, Limit.of(RECENT_SENSOR_READINGS)).stream()
      .map(calibrations::toMoistureReading)
      .toList();
  }

  Optional<MoistureReading> findLatestReliable(long sectorId, double maxMoisture) {
    var calibrations = CalibrationHistory.of(sensorChecks.findSectorCalibrations(sectorId));
    var candidate = sensorReadings.findNewest(sectorId, maxMoisture, Limit.of(1)).stream().findFirst();
    while (candidate.isPresent()) {
      var reading = candidate.get();
      var failureStart = calibrations.failureStart(reading);
      if (failureStart.isEmpty()) {
        return Optional.of(calibrations.toMoistureReading(reading));
      }
      // Every reading from the failed check day up to this one is excluded, so continue before that day.
      candidate = sensorReadings.findNewestBefore(sectorId, maxMoisture, failureStart.get(), Limit.of(1))
        .stream().findFirst();
    }
    return Optional.empty();
  }

  public List<MoistureReading> findReliableForFarm(long farmId, Instant start, Instant end) {
    var calibrations = CalibrationHistory.of(sensorChecks.findFarmCalibrations(farmId));
    return sensorReadings.findFarmReadings(farmId, start, end, Double.MAX_VALUE).stream()
      .map(calibrations::toMoistureReading)
      .filter(reading -> !reading.calibrationFailed())
      .toList();
  }

  /** The decisive calibration status of each sector sensor, by the UTC day from which it applies. */
  private record CalibrationHistory(Map<SensorKey, TreeMap<LocalDate, String>> statusByDay) {
    static CalibrationHistory of(List<Calibration> calibrations) {
      var statusByDay = new HashMap<SensorKey, TreeMap<LocalDate, String>>();
      // Checks arrive by day and id, so the last check of a day decides that day.
      for (var calibration : calibrations) {
        statusByDay.computeIfAbsent(new SensorKey(calibration.sectorId(), calibration.sensorDeviceId()),
          ignored -> new TreeMap<>()).put(calibration.checkedOn(), calibration.status());
      }
      return new CalibrationHistory(statusByDay);
    }

    Optional<Instant> failureStart(SectorReading reading) {
      var days = statusByDay.get(new SensorKey(reading.sectorId(), reading.deviceId()));
      if (days == null) {
        return Optional.empty();
      }
      var decisive = days.floorEntry(reading.recordedAt().atZone(ZoneOffset.UTC).toLocalDate());
      if (decisive == null || !"FAILED".equals(decisive.getValue())) {
        return Optional.empty();
      }
      return Optional.of(decisive.getKey().atStartOfDay(ZoneOffset.UTC).toInstant());
    }

    MoistureReading toMoistureReading(SectorReading reading) {
      return new MoistureReading(reading.sectorId(), reading.id(), reading.recordedAt(), reading.moisture(),
        failureStart(reading).isPresent());
    }
  }

  private record SensorKey(Long sectorId, Long deviceId) {}
}
