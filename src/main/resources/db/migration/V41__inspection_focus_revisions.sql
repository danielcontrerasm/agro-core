CREATE TABLE inspection_focus_revision (
  id BIGSERIAL PRIMARY KEY,
  focus_id BIGINT NOT NULL REFERENCES phytosanitary_inspection(id) ON DELETE CASCADE,
  inspection_id BIGINT NOT NULL REFERENCES phytosanitary_inspection(id) ON DELETE CASCADE,
  version BIGINT NOT NULL CHECK (version > 0),
  request_id UUID NOT NULL,
  geom geometry(Geometry, 4326) NOT NULL,
  capture_method VARCHAR(250) NOT NULL CHECK (length(trim(capture_method)) > 0),
  accuracy_meters NUMERIC(11,3) CHECK (accuracy_meters > 0),
  recorded_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
  recorded_by_user_id BIGINT NOT NULL REFERENCES app_user(id),
  UNIQUE (focus_id, version),
  UNIQUE (focus_id, request_id),
  CHECK (GeometryType(geom) IN ('POINT', 'POLYGON') AND NOT ST_IsEmpty(geom) AND ST_IsValid(geom)
    AND ST_CoveredBy(geom, ST_MakeEnvelope(-180, -90, 180, 90, 4326)))
);

CREATE INDEX idx_inspection_focus_visit ON inspection_focus_revision (inspection_id);
