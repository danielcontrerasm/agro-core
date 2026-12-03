ALTER TABLE planting_plan ADD COLUMN reserved_plants BIGINT NOT NULL DEFAULT 0,
  ADD CONSTRAINT ck_planting_plan_reservation CHECK (
    reserved_plants BETWEEN 0 AND target_plants AND (reserved_plants = 0 OR status = 'APPROVED')
  );

ALTER TABLE planting_execution ADD COLUMN request_id UUID,
  ADD CONSTRAINT uq_planting_execution_request UNIQUE (plan_id, request_id);

CREATE INDEX idx_planting_execution_material ON planting_execution(material_lot_id);
CREATE INDEX idx_planting_plan_material ON planting_plan(material_lot_id);

CREATE VIEW planting_plan_progress AS
SELECT p.id AS plan_id, p.cycle_id, p.status, p.planned_area_ha, p.target_plants,
       p.reserved_plants, COALESCE(SUM(e.area_ha), 0) AS executed_area_ha,
       COALESCE(SUM(e.plants_planted), 0) AS plants_planted,
       COALESCE(SUM(e.plants_rejected), 0) AS plants_rejected,
       MIN(e.executed_on) AS first_execution_on, MAX(e.executed_on) AS last_execution_on
FROM planting_plan p LEFT JOIN planting_execution e ON e.plan_id = p.id
GROUP BY p.id;

CREATE VIEW planting_material_balance AS
SELECT lot.id AS material_lot_id, COALESCE(lot.quantity_accepted, 0) AS quantity_accepted,
       COALESCE(used.quantity_consumed, 0) AS quantity_consumed,
       COALESCE(held.quantity_reserved, 0) AS quantity_reserved
FROM planting_material_lot lot
LEFT JOIN (
  SELECT material_lot_id, SUM(CAST(plants_planted AS BIGINT) + plants_rejected) AS quantity_consumed
  FROM planting_execution GROUP BY material_lot_id
) used ON used.material_lot_id = lot.id
LEFT JOIN (
  SELECT material_lot_id, SUM(reserved_plants) AS quantity_reserved
  FROM planting_plan GROUP BY material_lot_id
) held ON held.material_lot_id = lot.id;

-- Older plans could overcommit a lot. Preserve every execution and allocate only
-- the whole plants still on hand, in approval order, to outstanding commitments.
WITH outstanding AS (
  SELECT p.id, p.material_lot_id, p.approved_at,
         GREATEST(0, p.target_plants - progress.plants_planted - progress.plants_rejected) AS needed,
         GREATEST(0, FLOOR(balance.quantity_accepted - balance.quantity_consumed)) AS on_hand
  FROM planting_plan p
  JOIN planting_plan_progress progress ON progress.plan_id = p.id
  JOIN crop_cycle c ON c.id = p.cycle_id
  JOIN planting_material_balance balance ON balance.material_lot_id = p.material_lot_id
  WHERE p.status = 'APPROVED' AND c.status NOT IN ('CLOSED', 'CANCELED')
), allocated AS (
  SELECT id, needed, on_hand, COALESCE(SUM(needed) OVER (
    PARTITION BY material_lot_id ORDER BY approved_at NULLS LAST, id
    ROWS BETWEEN UNBOUNDED PRECEDING AND 1 PRECEDING
  ), 0) AS prior_needed
  FROM outstanding
)
UPDATE planting_plan p
SET reserved_plants = LEAST(allocated.needed, GREATEST(0, allocated.on_hand - allocated.prior_needed))
FROM allocated WHERE allocated.id = p.id;
