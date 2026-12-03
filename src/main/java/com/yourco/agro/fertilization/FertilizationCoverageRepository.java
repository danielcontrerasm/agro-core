package com.yourco.agro.fertilization;

import com.yourco.agro.persistence.JpaSql;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.Optional;

@Repository
public class FertilizationCoverageRepository {
  enum PolygonStatus { VALID, INVALID, OUTSIDE_BLOCK }

  record CoverageResult(String coveredGeoJson, String pendingGeoJson, BigDecimal coveredHectares,
    BigDecimal pendingHectares, BigDecimal blockHectares, long unmappedApplicationCount) {}

  private final JpaSql queries;

  FertilizationCoverageRepository(JpaSql queries) {
    this.queries = queries;
  }

  Optional<Long> findBlockId(long planId) {
    return Optional.ofNullable(queries.value("SELECT block_id FROM fertilization_plan WHERE id = ?", Long.class, planId));
  }

  boolean hasTask(long planId, long taskId) {
    return Boolean.TRUE.equals(queries.value("""
      SELECT EXISTS (SELECT 1 FROM fertilization_plan_task WHERE plan_id = ? AND task_id = ?)
      """, Boolean.class, planId, taskId));
  }

  PolygonStatus validatePolygon(long blockId, String geoJson) {
    String status = queries.value("""
      WITH footprint AS (
        SELECT ST_SetSRID(ST_GeomFromGeoJSON(CAST(? AS jsonb)), 4326) AS geom
      )
      SELECT CASE
        WHEN ST_IsEmpty(footprint.geom) OR NOT ST_IsValid(footprint.geom) THEN 'INVALID'
        WHEN NOT ST_Covers(ST_UnaryUnion(ST_CollectionExtract(ST_MakeValid(block.geom), 3)), footprint.geom)
          THEN 'OUTSIDE_BLOCK'
        ELSE 'VALID'
      END
      FROM footprint CROSS JOIN block WHERE block.id = ?
      """, String.class, geoJson, blockId);
    return PolygonStatus.valueOf(status);
  }

  CoverageResult calculateCoverage(long planId, Long taskId, long blockId) {
    return queries.selectOne("""
      WITH target AS (
        SELECT ST_UnaryUnion(ST_CollectionExtract(ST_MakeValid(geom), 3)) AS geom
        FROM block WHERE id = ?
      ), recorded AS (
        SELECT ST_Union(coverage_geom) AS geom,
          COUNT(*) FILTER (WHERE coverage_geom IS NULL) AS unmapped_count
        FROM fertilization_application
        WHERE plan_id = ? AND (CAST(? AS bigint) IS NULL OR task_id = ?)
      ), parts AS (
        SELECT target.geom AS block_geom, recorded.unmapped_count,
          ST_CollectionExtract(ST_Intersection(target.geom, recorded.geom), 3) AS covered_geom
        FROM target CROSS JOIN recorded
      ), zones AS (
        SELECT block_geom, unmapped_count, covered_geom,
          CASE WHEN covered_geom IS NULL THEN block_geom
            ELSE ST_CollectionExtract(ST_Difference(block_geom, covered_geom), 3)
          END AS pending_geom
        FROM parts
      )
      SELECT CASE WHEN NOT ST_IsEmpty(covered_geom)
          THEN ST_AsGeoJSON(ST_ForcePolygonCCW(ST_Multi(covered_geom)), 15, 0) END AS covered_json,
        CASE WHEN NOT ST_IsEmpty(pending_geom)
          THEN ST_AsGeoJSON(ST_ForcePolygonCCW(ST_Multi(pending_geom)), 15, 0) END AS pending_json,
        ROUND(CAST(COALESCE(ST_Area(CAST(covered_geom AS geography)), 0) / 10000 AS numeric), 6) AS covered_ha,
        ROUND(CAST(ST_Area(CAST(pending_geom AS geography)) / 10000 AS numeric), 6) AS pending_ha,
        ROUND(CAST(ST_Area(CAST(block_geom AS geography)) / 10000 AS numeric), 6) AS block_ha,
        unmapped_count
      FROM zones
      """, row -> new CoverageResult(row.text("covered_json"), row.text("pending_json"),
      row.value("covered_ha", BigDecimal.class), row.value("pending_ha", BigDecimal.class),
      row.value("block_ha", BigDecimal.class), row.longValue("unmapped_count")), blockId, planId, taskId, taskId);
  }
}
