-- V54 reads the date from JSON with PostgreSQL operators. These tables start empty, so H2 only needs the column.
ALTER TABLE irrigation_plan ADD COLUMN scheduled_on DATE NOT NULL;
-- V55 generates these from JSON. They stay empty in H2, so comparisons with them are tested on PostgreSQL.
ALTER TABLE irrigation_plan ADD COLUMN planned_volume_m3 NUMERIC(20,6);
ALTER TABLE irrigation_plan ADD COLUMN planned_duration_minutes NUMERIC(20,6);
