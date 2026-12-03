ALTER TABLE fertilization_application
  ADD COLUMN coverage_geom geometry(Polygon, 4326) GENERATED ALWAYS AS (
    CASE WHEN jsonb_typeof(CAST(details AS jsonb) -> 'coverageGeometry') = 'object'
      THEN ST_SetSRID(ST_GeomFromGeoJSON(CAST(details AS jsonb) -> 'coverageGeometry'), 4326)
    END
  ) STORED,
  ADD CONSTRAINT fertilization_application_coverage_geom_check CHECK (
    coverage_geom IS NULL OR (NOT ST_IsEmpty(coverage_geom) AND ST_IsValid(coverage_geom))
  );
