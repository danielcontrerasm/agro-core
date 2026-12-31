-- Each correction links the application, whose original stock movement stays as it was, to the stock adjustment.
ALTER TABLE fertilization_application ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

CREATE TABLE fertilization_application_correction (
  id BIGSERIAL PRIMARY KEY,
  application_id BIGINT NOT NULL REFERENCES fertilization_application(id),
  operation_id UUID NOT NULL,
  previous_quantity NUMERIC(16,6) NOT NULL CHECK (previous_quantity > 0),
  quantity NUMERIC(16,6) NOT NULL CHECK (quantity > 0),
  previous_cost_cop NUMERIC(14,2) NOT NULL CHECK (previous_cost_cop >= 0),
  cost_cop NUMERIC(14,2) NOT NULL CHECK (cost_cop >= 0),
  inventory_movement_id BIGINT NOT NULL UNIQUE REFERENCES inventory_movement(id),
  reason VARCHAR(4000) NOT NULL CHECK (CHAR_LENGTH(TRIM(reason)) > 0),
  corrected_by BIGINT NOT NULL REFERENCES app_user(id),
  corrected_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE (application_id, operation_id),
  CHECK (quantity <> previous_quantity)
);
