-- Lets a template change without altering the work already assigned with its previous text.
ALTER TABLE preventive_measure_template ADD COLUMN version BIGINT DEFAULT 0 NOT NULL;

-- Null means the assignment still matches its template; the application fills them on the first change.
ALTER TABLE preventive_measure_assignment ADD COLUMN template_name VARCHAR(180);
ALTER TABLE preventive_measure_assignment ADD COLUMN template_category VARCHAR(30);
ALTER TABLE preventive_measure_assignment ADD COLUMN template_instructions VARCHAR(4000);
