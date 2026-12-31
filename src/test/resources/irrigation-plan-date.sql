-- V54 reads the date from JSON with PostgreSQL operators. These tables start empty, so H2 only needs the column.
ALTER TABLE irrigation_plan ADD COLUMN scheduled_on DATE NOT NULL;
