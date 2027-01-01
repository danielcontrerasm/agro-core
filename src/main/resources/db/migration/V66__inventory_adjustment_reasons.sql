-- A movement with a reason is a stock adjustment. Purchases, withdrawals and applications have none.
ALTER TABLE inventory_movement ADD COLUMN adjustment_reason VARCHAR(1000);
ALTER TABLE inventory_movement ADD CONSTRAINT inventory_movement_adjustment_check CHECK (
  adjustment_reason IS NULL OR (CHAR_LENGTH(TRIM(adjustment_reason)) > 0 AND applied_on IS NULL)
);
