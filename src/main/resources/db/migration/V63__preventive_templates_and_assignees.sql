-- Lets a template change without altering the work already assigned with its previous text.
ALTER TABLE preventive_measure_template ADD COLUMN version BIGINT DEFAULT 0 NOT NULL;

-- Null means the assignment still matches its template; the application fills them on the first change.
ALTER TABLE preventive_measure_assignment ADD COLUMN template_name VARCHAR(180);
ALTER TABLE preventive_measure_assignment ADD COLUMN template_category VARCHAR(30);
ALTER TABLE preventive_measure_assignment ADD COLUMN template_instructions VARCHAR(4000);

CREATE TABLE preventive_measure_assignee_change (
  id BIGSERIAL PRIMARY KEY,
  assignment_id BIGINT NOT NULL REFERENCES preventive_measure_assignment(id) ON DELETE CASCADE,
  previous_assignee_id BIGINT REFERENCES app_user(id),
  assignee_id BIGINT NOT NULL REFERENCES app_user(id),
  changed_by_user_id BIGINT NOT NULL REFERENCES app_user(id),
  changed_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_preventive_assignee_change_assignment
  ON preventive_measure_assignee_change (assignment_id, id DESC);
