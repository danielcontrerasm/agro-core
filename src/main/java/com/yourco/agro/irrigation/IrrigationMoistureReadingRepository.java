package com.yourco.agro.irrigation;

import com.yourco.agro.persistence.JpaSql;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
public class IrrigationMoistureReadingRepository {
  record ManualReading(long id, String details, long createdBy, String createdAt) {}
  public record MoistureReading(long sectorId, long id, Instant recordedAt, double moisture, boolean calibrationFailed) {}

  // Checks are dated in UTC. Only a successful check clears a failure; DUE is a reminder.
  private static final String READINGS = """
    SELECT s.id AS sector_id, r.id, r.recorded_at, r.soil_moisture,
      (SELECT c.calibration_status FROM irrigation_sensor_check c
       WHERE c.sector_id = s.id AND c.sensor_device_id = r.device_id
         AND c.calibration_status IN ('VALID', 'FAILED')
         AND c.checked_on <= CAST(TO_CHAR(r.recorded_at AT TIME ZONE 'UTC', 'YYYY-MM-DD') AS DATE)
       ORDER BY c.checked_on DESC, c.id DESC LIMIT 1) AS calibration_status
    FROM irrigation_sector s
    JOIN sensor_device d ON d.id = s.sensor_device_id
    JOIN sensor_reading r ON r.device_id = d.id
    """;

  private static final String SECTOR_FILTER = """
    WHERE s.id = ? AND d.active = TRUE AND r.recorded_at >= s.created_at
      AND r.recorded_at <= CURRENT_TIMESTAMP AND r.soil_moisture BETWEEN 0 AND ?
    """;
  private static final String RELIABLE_FILTER = " WHERE calibration_status IS NULL OR calibration_status = 'VALID'";
  private final JpaSql queries;

  public IrrigationMoistureReadingRepository(JpaSql queries) {
    this.queries = queries;
  }

  List<ManualReading> findRecentManual(long sectorId, int limit) {
    return queries.select("""
      SELECT id, details, created_by, created_at
      FROM irrigation_measurement
      WHERE sector_id = ? ORDER BY recorded_at DESC, id DESC LIMIT ?
      """, row -> new ManualReading(row.longValue("id"), row.text("details"), row.longValue("created_by"),
        row.text("created_at")), sectorId, limit);
  }

  List<MoistureReading> findRecent(long sectorId, double maxMoisture) {
    return queries.select(READINGS + SECTOR_FILTER + " ORDER BY r.recorded_at DESC, r.id DESC LIMIT 100",
      IrrigationMoistureReadingRepository::reading, sectorId, maxMoisture);
  }

  Optional<MoistureReading> findLatestReliable(long sectorId, double maxMoisture) {
    String sql = "SELECT * FROM (" + READINGS + SECTOR_FILTER + ") readings" + RELIABLE_FILTER
      + " ORDER BY recorded_at DESC, id DESC LIMIT 1";
    return queries.select(sql, IrrigationMoistureReadingRepository::reading, sectorId, maxMoisture).stream().findFirst();
  }

  public List<MoistureReading> findReliableForFarm(long farmId, Instant start, Instant end) {
    String farmFilter = """
      JOIN block b ON b.id = s.block_id JOIN field f ON f.id = b.field_id
      WHERE f.farm_id = ? AND r.recorded_at >= ? AND r.recorded_at < ?
        AND r.recorded_at >= s.created_at AND r.recorded_at <= CURRENT_TIMESTAMP
        AND r.soil_moisture BETWEEN 0 AND ?
      """;
    String sql = "SELECT * FROM (" + READINGS + farmFilter + ") readings" + RELIABLE_FILTER;
    return queries.select(sql, IrrigationMoistureReadingRepository::reading, farmId, start, end, Double.MAX_VALUE);
  }

  private static MoistureReading reading(JpaSql.Row row) {
    return new MoistureReading(row.longValue("sector_id"), row.longValue("id"), row.instant("recorded_at"),
      row.doubleValue("soil_moisture"), "FAILED".equals(row.text("calibration_status")));
  }
}
