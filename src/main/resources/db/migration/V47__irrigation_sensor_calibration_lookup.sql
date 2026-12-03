CREATE INDEX idx_irrigation_sensor_calibration_lookup
  ON irrigation_sensor_check (sector_id, sensor_device_id, checked_on DESC, id DESC)
  WHERE calibration_status IN ('VALID', 'FAILED');
