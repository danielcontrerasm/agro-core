ALTER TABLE fertilization_plan_task
  ADD COLUMN canceled_quantity NUMERIC(16,6) NOT NULL DEFAULT 0 CHECK (canceled_quantity >= 0);

ALTER TABLE farm_task
  ADD COLUMN fertilization_canceled BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE farm_task
  ADD CONSTRAINT farm_task_fertilization_canceled_check
    CHECK (NOT fertilization_canceled OR (activity = 'fertilization' AND status = 'blocked'));

CREATE TABLE fertilization_occurrence_change (
  id BIGSERIAL PRIMARY KEY,
  occurrence_id BIGINT NOT NULL REFERENCES fertilization_plan_task(id) ON DELETE CASCADE,
  operation_id UUID NOT NULL,
  action VARCHAR(20) NOT NULL CHECK (action IN ('RESCHEDULE', 'CANCEL_BALANCE')),
  previous_version BIGINT NOT NULL CHECK (previous_version >= 0),
  previous_occurrence_on DATE NOT NULL,
  occurrence_on DATE NOT NULL,
  applied_quantity NUMERIC(16,6) NOT NULL CHECK (applied_quantity >= 0),
  previous_pending_quantity NUMERIC(16,6) NOT NULL CHECK (previous_pending_quantity > 0),
  pending_quantity NUMERIC(16,6) NOT NULL CHECK (pending_quantity >= 0),
  canceled_quantity NUMERIC(16,6) NOT NULL CHECK (canceled_quantity >= 0),
  reason VARCHAR(4000) NOT NULL CHECK (CHAR_LENGTH(TRIM(reason)) > 0),
  changed_by BIGINT NOT NULL REFERENCES app_user(id),
  changed_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE (occurrence_id, operation_id),
  CHECK ((action = 'RESCHEDULE' AND previous_occurrence_on <> occurrence_on AND applied_quantity = 0
    AND pending_quantity = previous_pending_quantity AND canceled_quantity = 0)
    OR (action = 'CANCEL_BALANCE' AND previous_occurrence_on = occurrence_on
    AND pending_quantity = 0 AND canceled_quantity = previous_pending_quantity))
);
