-- The interpretation applied to an analysis, kept when reference profiles change later.
ALTER TABLE soil_analysis ADD COLUMN interpretations TEXT;
-- Ranges saved before this version have no method and do not interpret results.
ALTER TABLE nutrient_reference_range ADD COLUMN method VARCHAR(150);
