-- The planned amounts of the turn, read from details so that the database can compare them with the executions.
-- PostgreSQL keeps them equal to details. Existing records do not change.
ALTER TABLE irrigation_plan
  ADD COLUMN planned_volume_m3 NUMERIC
    GENERATED ALWAYS AS (CAST(CAST(details AS JSON) ->> 'volumeM3' AS NUMERIC)) STORED,
  ADD COLUMN planned_duration_minutes NUMERIC
    GENERATED ALWAYS AS (CAST(CAST(details AS JSON) ->> 'durationMinutes' AS NUMERIC)) STORED;
