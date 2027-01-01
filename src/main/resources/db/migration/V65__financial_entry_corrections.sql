-- One row for each correction of an expense or income. The values stay as they were saved, even if the entry columns change later.
CREATE TABLE farm_financial_entry_correction (
  id BIGSERIAL PRIMARY KEY,
  entry_id BIGINT NOT NULL REFERENCES farm_financial_entry(id) ON DELETE CASCADE,
  entry_version BIGINT NOT NULL CHECK (entry_version > 0),
  reason VARCHAR(1000) CHECK (CHAR_LENGTH(TRIM(reason)) > 0),
  corrected_by BIGINT NOT NULL REFERENCES app_user(id),
  corrected_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
  previous_values JSONB NOT NULL,
  new_values JSONB NOT NULL,
  UNIQUE (entry_id, entry_version)
);
