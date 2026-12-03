ALTER TABLE planting_establishment_check
  ADD COLUMN row_id BIGINT REFERENCES row_line(id);

-- A historical check may only inherit a location already identified by its cycle.
UPDATE planting_establishment_check AS sample
SET row_id = cycle.row_id FROM crop_cycle AS cycle
JOIN row_line AS r ON r.id = cycle.row_id AND r.block_id = cycle.block_id
WHERE sample.cycle_id = cycle.id;

CREATE TABLE planting_resowing (
  id BIGSERIAL PRIMARY KEY,
  check_id BIGINT NOT NULL UNIQUE REFERENCES planting_establishment_check(id) ON DELETE CASCADE,
  task_id BIGINT NOT NULL UNIQUE REFERENCES farm_task(id),
  material_lot_id BIGINT NOT NULL REFERENCES planting_material_lot(id),
  planned_plants INTEGER NOT NULL CHECK (planned_plants > 0),
  status VARCHAR(15) NOT NULL CHECK (status IN ('SCHEDULED', 'EXECUTED', 'VERIFIED', 'CANCELED')),
  created_by BIGINT NOT NULL REFERENCES app_user(id),
  created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
  executed_on DATE,
  executed_by BIGINT REFERENCES app_user(id),
  replanted_plants INTEGER CHECK (replanted_plants BETWEEN 1 AND planned_plants),
  verified_on DATE CHECK (verified_on >= executed_on),
  verified_by BIGINT REFERENCES app_user(id),
  established_plants INTEGER CHECK (established_plants BETWEEN 0 AND replanted_plants),
  CHECK (CASE WHEN status IN ('EXECUTED', 'VERIFIED') THEN
    executed_on IS NOT NULL AND executed_by IS NOT NULL AND replanted_plants IS NOT NULL
    ELSE executed_on IS NULL AND executed_by IS NULL AND replanted_plants IS NULL END),
  CHECK (CASE WHEN status = 'VERIFIED' THEN
    verified_on IS NOT NULL AND verified_by IS NOT NULL AND established_plants IS NOT NULL
    ELSE verified_on IS NULL AND verified_by IS NULL AND established_plants IS NULL END)
);
CREATE INDEX idx_planting_resowing_material ON planting_resowing(material_lot_id);

CREATE OR REPLACE VIEW planting_material_balance AS
SELECT lot.id AS material_lot_id, COALESCE(lot.quantity_accepted, 0) AS quantity_accepted,
       COALESCE(used.quantity_consumed, 0) AS quantity_consumed,
       COALESCE(held.quantity_reserved, 0) AS quantity_reserved
FROM planting_material_lot lot
LEFT JOIN (
  SELECT material_lot_id, SUM(quantity) AS quantity_consumed FROM (
    SELECT material_lot_id, CAST(plants_planted AS BIGINT) + plants_rejected AS quantity FROM planting_execution
    UNION ALL
    SELECT material_lot_id, replanted_plants FROM planting_resowing WHERE status IN ('EXECUTED', 'VERIFIED')
  ) consumption GROUP BY material_lot_id
) used ON used.material_lot_id = lot.id
LEFT JOIN (
  SELECT material_lot_id, SUM(quantity) AS quantity_reserved FROM (
    SELECT material_lot_id, reserved_plants AS quantity FROM planting_plan
    UNION ALL
    SELECT material_lot_id, planned_plants FROM planting_resowing WHERE status = 'SCHEDULED'
  ) reservations GROUP BY material_lot_id
) held ON held.material_lot_id = lot.id;

CREATE VIEW planting_cycle_field_dates AS
SELECT p.cycle_id, e.executed_on
FROM planting_execution e JOIN planting_plan p ON p.id = e.plan_id
UNION ALL
SELECT s.cycle_id, r.executed_on
FROM planting_resowing r JOIN planting_establishment_check s ON s.id = r.check_id
WHERE r.executed_on IS NOT NULL;
