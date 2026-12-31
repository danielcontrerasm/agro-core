-- One preparation task per cycle, with the calendar rule that set its date as it was at that moment.
CREATE TABLE planting_preparation_task (
  id BIGSERIAL PRIMARY KEY,
  cycle_id BIGINT NOT NULL UNIQUE REFERENCES crop_cycle(id) ON DELETE CASCADE,
  task_id BIGINT NOT NULL UNIQUE REFERENCES farm_task(id),
  calendar_id BIGINT REFERENCES planting_calendar(id) ON DELETE SET NULL,
  season_name VARCHAR(150) NOT NULL,
  preparation_lead_days INTEGER NOT NULL CHECK (preparation_lead_days > 0),
  planned_planting_from DATE NOT NULL,
  created_by BIGINT NOT NULL REFERENCES app_user(id),
  created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_planting_preparation_calendar ON planting_preparation_task(calendar_id);
