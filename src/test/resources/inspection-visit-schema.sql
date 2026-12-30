-- Mirrors the inspection column added by V48; the task and visit-work tables are outside these H2 slices.
ALTER TABLE phytosanitary_inspection ADD COLUMN scheduled_visit_date DATE;
