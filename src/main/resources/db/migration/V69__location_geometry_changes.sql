-- Outlines can be edited: the revision rejects changes made over an outdated copy.
ALTER TABLE field ADD COLUMN geometry_revision BIGINT NOT NULL DEFAULT 0;
ALTER TABLE block ADD COLUMN geometry_revision BIGINT NOT NULL DEFAULT 0;
ALTER TABLE row_line ADD COLUMN geometry_revision BIGINT NOT NULL DEFAULT 0;

-- The location is kept by id and name, so its changes survive after a place without history is deleted.
CREATE TABLE location_geometry_change (
  id BIGSERIAL PRIMARY KEY,
  farm_id BIGINT NOT NULL REFERENCES farm(id) ON DELETE CASCADE,
  location_type VARCHAR(10) NOT NULL CHECK (location_type IN ('FIELD', 'BLOCK', 'ROW')),
  location_id BIGINT NOT NULL,
  location_name TEXT NOT NULL,
  previous_geom geometry(Geometry, 4326) NOT NULL,
  geom geometry(Geometry, 4326) NOT NULL,
  reason VARCHAR(2000) NOT NULL CHECK (CHAR_LENGTH(TRIM(reason)) > 0),
  changed_by_user_id BIGINT NOT NULL REFERENCES app_user(id),
  changed_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_location_geometry_change_location ON location_geometry_change (location_type, location_id, id DESC);
