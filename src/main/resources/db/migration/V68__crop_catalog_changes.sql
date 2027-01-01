-- Crops and varieties can be edited: revision rejects changes made over an outdated copy.
ALTER TABLE crop_catalog ADD COLUMN revision BIGINT NOT NULL DEFAULT 0;
ALTER TABLE crop_variety ADD COLUMN revision BIGINT NOT NULL DEFAULT 0;

-- A change without variety belongs to the crop itself. Codes never change.
CREATE TABLE crop_catalog_change (
  id BIGSERIAL PRIMARY KEY,
  crop_id BIGINT NOT NULL REFERENCES crop_catalog(id) ON DELETE CASCADE,
  variety_id BIGINT REFERENCES crop_variety(id) ON DELETE CASCADE,
  previous_name VARCHAR(150) NOT NULL,
  name VARCHAR(150) NOT NULL,
  previous_active BOOLEAN NOT NULL,
  active BOOLEAN NOT NULL,
  changed_by_user_id BIGINT NOT NULL REFERENCES app_user(id),
  changed_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CHECK (previous_name <> name OR previous_active <> active)
);

CREATE INDEX idx_crop_catalog_change_crop ON crop_catalog_change (crop_id, id DESC);
