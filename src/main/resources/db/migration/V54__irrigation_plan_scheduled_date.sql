-- The current date of the turn, copied from details so that reports can filter by period.
-- occurrence_on keeps the original date of a recurring turn and does not follow a reschedule.
ALTER TABLE irrigation_plan ADD COLUMN scheduled_on DATE;
-- Java writes years after 9999 with a leading plus sign that PostgreSQL does not read.
UPDATE irrigation_plan SET scheduled_on = CAST(LTRIM(CAST(details AS JSON) ->> 'scheduledOn', '+') AS DATE);
ALTER TABLE irrigation_plan ALTER COLUMN scheduled_on SET NOT NULL;
CREATE INDEX idx_irrigation_plan_sector_date ON irrigation_plan(sector_id, scheduled_on);
