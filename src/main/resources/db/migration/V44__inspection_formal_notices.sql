CREATE TABLE inspection_formal_notice (
  id BIGSERIAL PRIMARY KEY,
  focus_id BIGINT NOT NULL REFERENCES phytosanitary_inspection(id) ON DELETE CASCADE,
  inspection_id BIGINT NOT NULL REFERENCES phytosanitary_inspection(id) ON DELETE CASCADE,
  request_id UUID NOT NULL,
  block_id BIGINT NOT NULL,
  row_id BIGINT,
  problem_code VARCHAR(40) NOT NULL,
  focus_revision_version BIGINT,
  cause VARCHAR(2000) NOT NULL CHECK (length(trim(cause)) > 0),
  authority VARCHAR(250) NOT NULL CHECK (length(trim(authority)) > 0),
  protocol VARCHAR(250) NOT NULL CHECK (length(trim(protocol)) > 0),
  protocol_version VARCHAR(100) NOT NULL CHECK (length(trim(protocol_version)) > 0),
  created_at TIMESTAMPTZ NOT NULL,
  created_by_user_id BIGINT NOT NULL REFERENCES app_user(id),
  UNIQUE (focus_id, request_id),
  FOREIGN KEY (focus_id, focus_revision_version) REFERENCES inspection_focus_revision(focus_id, version)
);

CREATE TABLE inspection_notice_evidence (
  notice_id BIGINT NOT NULL REFERENCES inspection_formal_notice(id) ON DELETE CASCADE,
  position INTEGER NOT NULL CHECK (position >= 0 AND position < 50),
  -- Snapshot of the visit already referenced by the selected source. A second FK would
  -- lock a sibling visit while its own author can be waiting to lock the shared focus.
  inspection_id BIGINT NOT NULL,
  photo_id VARCHAR(36) REFERENCES photo_asset(id),
  evidence_id BIGINT REFERENCES inspection_evidence(id),
  result_id BIGINT REFERENCES inspection_laboratory_result(id),
  label TEXT NOT NULL,
  PRIMARY KEY (notice_id, position),
  CHECK (num_nonnulls(photo_id, evidence_id, result_id) = 1),
  UNIQUE (notice_id, photo_id),
  UNIQUE (notice_id, evidence_id),
  UNIQUE (notice_id, result_id)
);

CREATE TABLE inspection_notice_event (
  id BIGSERIAL PRIMARY KEY,
  notice_id BIGINT NOT NULL REFERENCES inspection_formal_notice(id) ON DELETE CASCADE,
  inspection_id BIGINT NOT NULL REFERENCES phytosanitary_inspection(id) ON DELETE CASCADE,
  request_id UUID NOT NULL,
  version BIGINT NOT NULL CHECK (version > 0),
  action VARCHAR(20) NOT NULL CHECK (action IN ('RECOMMEND','DISMISS','AUTHORIZE','SEND','ACKNOWLEDGE','CANCEL')),
  reason VARCHAR(2000) CHECK (length(trim(reason)) > 0),
  channel VARCHAR(150) CHECK (length(trim(channel)) > 0),
  receipt_reference VARCHAR(250) CHECK (length(trim(receipt_reference)) > 0),
  external_at TIMESTAMPTZ,
  recorded_at TIMESTAMPTZ NOT NULL,
  recorded_by_user_id BIGINT NOT NULL REFERENCES app_user(id),
  UNIQUE (notice_id, request_id),
  UNIQUE (notice_id, version),
  UNIQUE (notice_id, action),
  CHECK (action NOT IN ('RECOMMEND','DISMISS','CANCEL') OR reason IS NOT NULL),
  CHECK ((action = 'SEND') = (channel IS NOT NULL)),
  CHECK (action <> 'ACKNOWLEDGE' OR receipt_reference IS NOT NULL),
  CHECK (receipt_reference IS NULL OR action IN ('SEND','ACKNOWLEDGE')),
  CHECK (external_at IS NULL OR (action IN ('SEND','ACKNOWLEDGE') AND external_at <= recorded_at))
);
