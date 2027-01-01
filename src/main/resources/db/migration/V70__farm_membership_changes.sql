-- Starts empty: the changes made before this migration were not recorded and cannot be reconstructed.
CREATE TABLE farm_membership_change (
  id BIGSERIAL PRIMARY KEY,
  farm_id BIGINT NOT NULL REFERENCES farm(id) ON DELETE CASCADE,
  user_id BIGINT NOT NULL REFERENCES app_user(id),
  -- Null when the person had no access to the farm.
  previous_role VARCHAR(20),
  role VARCHAR(20) NOT NULL,
  changed_by_user_id BIGINT NOT NULL REFERENCES app_user(id),
  changed_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_farm_membership_change_farm ON farm_membership_change (farm_id, id DESC);
