-- An issued forecast is never corrected, so its error can be measured once the target week closes.
-- Target week: starts on history_through + 1 + 7 * (horizon - 1).
CREATE TABLE harvest_forecast (
  id BIGSERIAL PRIMARY KEY,
  farm_id BIGINT NOT NULL REFERENCES farm(id) ON DELETE CASCADE,
  crop VARCHAR(20) NOT NULL CHECK (crop IN ('BANANA', 'PLANTAIN')),
  yield_unit VARCHAR(20) NOT NULL CHECK (yield_unit IN ('g', 'kg', 't', 'lb', 'cajas', 'racimos', 'unidades')),
  history_through DATE NOT NULL CHECK (EXTRACT(ISODOW FROM history_through) = 7),
  horizon INTEGER NOT NULL CHECK (horizon BETWEEN 1 AND 7),
  quantity DOUBLE PRECISION NOT NULL CHECK (quantity >= 0 AND quantity < 'Infinity'),
  method VARCHAR(20) NOT NULL CHECK (method IN ('MOVING_AVERAGE', 'LAST_WEEK', 'SEASONAL_AVERAGE', 'KNN')),
  selection_mae DOUBLE PRECISION CHECK (selection_mae >= 0 AND selection_mae < 'Infinity'),
  validation_weeks INTEGER NOT NULL CHECK (validation_weeks >= 0),
  consecutive_weeks INTEGER NOT NULL CHECK (consecutive_weeks >= 4),
  forecaster_version VARCHAR(40) NOT NULL CHECK (length(trim(forecaster_version)) > 0),
  issued_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (farm_id, crop, yield_unit, history_through, horizon, forecaster_version),
  CHECK ((selection_mae IS NULL) = (validation_weeks = 0))
);
