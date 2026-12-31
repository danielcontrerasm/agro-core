-- A canceled task stays blocked for clients that do not know the flag. Existing rows take FALSE and satisfy the check.
ALTER TABLE farm_task ADD COLUMN canceled BOOLEAN DEFAULT FALSE NOT NULL;
ALTER TABLE farm_task ADD CONSTRAINT farm_task_canceled_check CHECK (NOT canceled OR status = 'blocked');

-- Locations are kept as text so a field or block can still be deleted after its tasks move elsewhere.
CREATE TABLE farm_task_change (
  id BIGSERIAL PRIMARY KEY,
  task_id BIGINT NOT NULL REFERENCES farm_task(id) ON DELETE CASCADE,
  action VARCHAR(20) NOT NULL CHECK (action IN ('REPLAN', 'CANCEL')),
  previous_status VARCHAR(20) NOT NULL,
  previous_date DATE NOT NULL,
  scheduled_date DATE NOT NULL,
  previous_time TIME NOT NULL,
  scheduled_time TIME NOT NULL,
  previous_assignee_id BIGINT NOT NULL REFERENCES app_user(id),
  assignee_id BIGINT NOT NULL REFERENCES app_user(id),
  previous_location TEXT NOT NULL,
  location TEXT NOT NULL,
  reason VARCHAR(2000) NOT NULL CHECK (CHAR_LENGTH(TRIM(reason)) > 0),
  changed_by_user_id BIGINT NOT NULL REFERENCES app_user(id),
  changed_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_farm_task_change_task ON farm_task_change (task_id, id DESC);
