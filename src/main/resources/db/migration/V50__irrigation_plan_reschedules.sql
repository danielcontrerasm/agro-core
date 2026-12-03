CREATE TABLE irrigation_plan_reschedule (
  id BIGSERIAL PRIMARY KEY,
  plan_id BIGINT NOT NULL REFERENCES irrigation_plan(id) ON DELETE CASCADE,
  previous_scheduled_on DATE NOT NULL,
  previous_scheduled_time TIME(6) NOT NULL,
  scheduled_on DATE NOT NULL,
  scheduled_time TIME(6) NOT NULL,
  reason VARCHAR(2000) NOT NULL CHECK (CHAR_LENGTH(TRIM(reason)) > 0),
  changed_by BIGINT NOT NULL REFERENCES app_user(id),
  changed_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CHECK (previous_scheduled_on <> scheduled_on OR previous_scheduled_time <> scheduled_time)
);

CREATE INDEX idx_irrigation_plan_reschedule_history
  ON irrigation_plan_reschedule(plan_id, id DESC);
