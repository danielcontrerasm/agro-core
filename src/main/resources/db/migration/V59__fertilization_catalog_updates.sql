-- Products and profiles can be edited: revision rejects changes made over an outdated copy.
ALTER TABLE fertilizer_product ADD COLUMN revision BIGINT NOT NULL DEFAULT 0;
ALTER TABLE fertilizer_product ADD COLUMN updated_by BIGINT REFERENCES app_user(id);
ALTER TABLE fertilizer_product ADD COLUMN updated_at TIMESTAMP WITH TIME ZONE;

ALTER TABLE nutrient_reference_profile ADD COLUMN revision BIGINT NOT NULL DEFAULT 0;
ALTER TABLE nutrient_reference_profile ADD COLUMN updated_by BIGINT REFERENCES app_user(id);
ALTER TABLE nutrient_reference_profile ADD COLUMN updated_at TIMESTAMP WITH TIME ZONE;
