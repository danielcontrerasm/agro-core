CREATE TABLE inspection_focus_sample (
  id BIGSERIAL PRIMARY KEY,
  focus_id BIGINT NOT NULL REFERENCES phytosanitary_inspection(id) ON DELETE CASCADE,
  inspection_id BIGINT NOT NULL REFERENCES phytosanitary_inspection(id) ON DELETE CASCADE,
  request_id UUID NOT NULL,
  reference VARCHAR(120) NOT NULL CHECK (length(trim(reference)) > 0),
  matrix VARCHAR(100) NOT NULL CHECK (length(trim(matrix)) > 0),
  origin VARCHAR(250) NOT NULL CHECK (length(trim(origin)) > 0),
  collected_at TIMESTAMPTZ NOT NULL,
  collected_by VARCHAR(200) NOT NULL CHECK (length(trim(collected_by)) > 0),
  recorded_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
  recorded_by_user_id BIGINT NOT NULL REFERENCES app_user(id),
  status VARCHAR(12) NOT NULL DEFAULT 'COLLECTED' CHECK (status IN ('COLLECTED', 'DISPATCHED', 'RECEIVED')),
  current_holder VARCHAR(200) NOT NULL CHECK (length(trim(current_holder)) > 0),
  version BIGINT NOT NULL DEFAULT 0 CHECK (version >= 0),
  UNIQUE (focus_id, request_id),
  UNIQUE (focus_id, reference)
);

CREATE TABLE inspection_sample_custody_event (
  id BIGSERIAL PRIMARY KEY,
  sample_id BIGINT NOT NULL REFERENCES inspection_focus_sample(id) ON DELETE CASCADE,
  inspection_id BIGINT NOT NULL REFERENCES phytosanitary_inspection(id) ON DELETE CASCADE,
  request_id UUID NOT NULL,
  version BIGINT NOT NULL CHECK (version > 0),
  type VARCHAR(12) NOT NULL CHECK (type IN ('TRANSFERRED', 'DISPATCHED', 'RECEIVED')),
  occurred_at TIMESTAMPTZ NOT NULL,
  sender VARCHAR(200) NOT NULL CHECK (length(trim(sender)) > 0),
  recipient VARCHAR(200) NOT NULL CHECK (length(trim(recipient)) > 0),
  notes VARCHAR(2000),
  recorded_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
  recorded_by_user_id BIGINT NOT NULL REFERENCES app_user(id),
  UNIQUE (sample_id, request_id),
  UNIQUE (sample_id, version)
);

CREATE UNIQUE INDEX uq_sample_dispatch ON inspection_sample_custody_event(sample_id) WHERE type = 'DISPATCHED';
CREATE UNIQUE INDEX uq_sample_receipt ON inspection_sample_custody_event(sample_id) WHERE type = 'RECEIVED';
