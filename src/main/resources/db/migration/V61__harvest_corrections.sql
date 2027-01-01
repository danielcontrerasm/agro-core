-- One row for each correction of a harvest. The values stay as they were saved, even if the harvest columns change later.
CREATE TABLE harvest_correction (
  id BIGSERIAL PRIMARY KEY,
  record_id BIGINT NOT NULL REFERENCES crop_monitoring_record(id) ON DELETE CASCADE,
  record_version BIGINT NOT NULL CHECK (record_version > 0),
  reason VARCHAR(1000) CHECK (CHAR_LENGTH(TRIM(reason)) > 0),
  corrected_by_user_id BIGINT NOT NULL REFERENCES app_user(id),
  corrected_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
  previous_values JSONB NOT NULL,
  new_values JSONB NOT NULL,
  UNIQUE (record_id, record_version)
);
