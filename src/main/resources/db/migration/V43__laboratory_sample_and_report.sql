ALTER TABLE inspection_laboratory_result ADD COLUMN sample_id BIGINT REFERENCES inspection_focus_sample(id);
ALTER TABLE inspection_laboratory_result ADD COLUMN sample_linked_by_user_id BIGINT REFERENCES app_user(id);
ALTER TABLE inspection_laboratory_result ADD COLUMN sample_linked_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE inspection_laboratory_result ADD CONSTRAINT ck_laboratory_sample_link CHECK (
  (sample_id IS NULL AND sample_linked_by_user_id IS NULL AND sample_linked_at IS NULL)
  OR (sample_id IS NOT NULL AND sample_linked_by_user_id IS NOT NULL AND sample_linked_at IS NOT NULL)
);

CREATE INDEX idx_laboratory_result_sample ON inspection_laboratory_result (sample_id, result_on, id);

CREATE TABLE inspection_laboratory_report (
  result_id BIGINT PRIMARY KEY REFERENCES inspection_laboratory_result(id) ON DELETE CASCADE,
  original_name VARCHAR(250) NOT NULL,
  size_bytes INTEGER NOT NULL CHECK (size_bytes BETWEEN 1 AND 10485760),
  document_bytes BYTEA NOT NULL CHECK (octet_length(document_bytes) = size_bytes),
  uploaded_by_user_id BIGINT NOT NULL REFERENCES app_user(id),
  uploaded_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
