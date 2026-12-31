-- Measurements of one visit whose observation unit is not the plant. The plant count stays in phytosanitary_inspection.
CREATE TABLE inspection_measurement (
  id BIGSERIAL PRIMARY KEY,
  inspection_id BIGINT NOT NULL REFERENCES phytosanitary_inspection(id) ON DELETE CASCADE,
  unit VARCHAR(20) NOT NULL CHECK (unit IN ('LEAVES', 'TRAPS', 'AREA')),
  observed_amount NUMERIC(16, 6) CHECK (observed_amount >= 0),
  evaluated_amount NUMERIC(16, 6) CHECK (evaluated_amount > 0),
  pending_traps INTEGER CHECK (pending_traps >= 0),
  method VARCHAR(250) NOT NULL,
  created_by_user_id BIGINT NOT NULL REFERENCES app_user(id),
  created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE (inspection_id, unit, method),
  CONSTRAINT inspection_measurement_observed CHECK (observed_amount IS NOT NULL
    OR (unit = 'TRAPS' AND evaluated_amount IS NULL AND pending_traps IS NOT NULL)),
  CONSTRAINT inspection_measurement_proportion CHECK (unit = 'TRAPS' OR evaluated_amount IS NULL
    OR observed_amount <= evaluated_amount),
  CONSTRAINT inspection_measurement_traps CHECK (unit = 'TRAPS' OR pending_traps IS NULL)
);
