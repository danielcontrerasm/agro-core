ALTER TABLE phytosanitary_inspection ADD COLUMN scheduled_visit_date DATE;

ALTER TABLE farm_task
  ADD COLUMN inspection_id BIGINT UNIQUE REFERENCES phytosanitary_inspection(id),
  ADD COLUMN followup_inspection_id BIGINT REFERENCES phytosanitary_inspection(id),
  ADD COLUMN inspection_work_active BOOLEAN,
  ADD CHECK ((inspection_id IS NULL AND followup_inspection_id IS NULL AND inspection_work_active IS NULL)
    OR (inspection_id IS NOT NULL AND inspection_work_active IS NOT NULL AND activity = 'scouting'));

CREATE TABLE inspection_visit_work_event (
  id BIGSERIAL PRIMARY KEY,
  inspection_id BIGINT NOT NULL REFERENCES phytosanitary_inspection(id) ON DELETE CASCADE,
  focus_id BIGINT NOT NULL REFERENCES phytosanitary_inspection(id) ON DELETE CASCADE,
  farm_id BIGINT NOT NULL REFERENCES farm(id) ON DELETE CASCADE,
  request_id UUID NOT NULL,
  version BIGINT NOT NULL CHECK (version > 0),
  action VARCHAR(10) NOT NULL CHECK (action IN ('ASSIGN', 'RESCHEDULE', 'REMIND')),
  assignee_id BIGINT NOT NULL REFERENCES app_user(id),
  due_date DATE NOT NULL,
  scheduled_date DATE,
  scheduled_time TIME,
  reason VARCHAR(2000) CHECK (length(trim(reason)) > 0),
  recorded_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
  recorded_by_user_id BIGINT NOT NULL REFERENCES app_user(id),
  read_at TIMESTAMPTZ,
  archived_at TIMESTAMPTZ,
  UNIQUE (inspection_id, request_id),
  UNIQUE (inspection_id, version),
  CHECK ((action = 'REMIND' AND scheduled_date IS NULL AND scheduled_time IS NULL)
    OR (action <> 'REMIND' AND scheduled_date IS NOT NULL AND scheduled_time IS NOT NULL
      AND read_at IS NULL AND archived_at IS NULL)),
  CHECK (action = 'ASSIGN' OR reason IS NOT NULL)
);

CREATE UNIQUE INDEX uq_visit_work_open_reminder ON inspection_visit_work_event (inspection_id, assignee_id)
  WHERE action = 'REMIND' AND read_at IS NULL AND archived_at IS NULL;
CREATE INDEX idx_visit_work_inbox ON inspection_visit_work_event (farm_id, assignee_id, recorded_at DESC, id DESC)
  WHERE action = 'REMIND';
