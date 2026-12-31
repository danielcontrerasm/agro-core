-- The planned amounts of the turn, read from details so that the database can compare them with the executions.
-- PostgreSQL keeps them equal to details. Existing records do not change. An amount that is not a JSON number stays
-- null, so that one unexpected record cannot stop the migration.
ALTER TABLE irrigation_plan
  ADD COLUMN planned_volume_m3 NUMERIC GENERATED ALWAYS AS (
    CASE WHEN JSON_TYPEOF(CAST(details AS JSON) -> 'volumeM3') = 'number'
      THEN CAST(CAST(details AS JSON) ->> 'volumeM3' AS NUMERIC) END) STORED,
  ADD COLUMN planned_duration_minutes NUMERIC GENERATED ALWAYS AS (
    CASE WHEN JSON_TYPEOF(CAST(details AS JSON) -> 'durationMinutes') = 'number'
      THEN CAST(CAST(details AS JSON) ->> 'durationMinutes' AS NUMERIC) END) STORED;
