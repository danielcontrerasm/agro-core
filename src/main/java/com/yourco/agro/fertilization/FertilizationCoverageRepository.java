package com.yourco.agro.fertilization;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.Optional;

interface FertilizationCoverageRepository extends Repository<FertilizationPlan, Long> {
  enum PolygonStatus { VALID, INVALID, OUTSIDE_BLOCK }

  record CoverageResult(String coveredGeoJson, String pendingGeoJson, BigDecimal coveredHectares,
    BigDecimal pendingHectares, BigDecimal blockHectares, long unmappedApplicationCount, boolean usesPreviousOutline) {}

  record CoverageRow(String coveredGeoJson, String pendingGeoJson, Double coveredHectares, Double pendingHectares,
    Double blockHectares, Long unmappedApplicationCount) {}

  @Query("select p.blockId from FertilizationPlan p where p.id = :planId")
  Optional<Long> findBlockId(@Param("planId") long planId);

  @Query("""
    select count(o) > 0 from FertilizationPlanTask o where o.planId = :planId and o.taskId = :taskId
    """)
  boolean hasTask(@Param("planId") long planId, @Param("taskId") long taskId);

  @Query("""
    with footprint as (
      select st_setsrid(st_geomfromgeojson(cast(:geoJson as String)), 4326) as geom,
        st_unaryunion(st_collectionextract(st_makevalid(b.geom), 3)) as blockGeom
      from Block b where b.id = :blockId
    )
    select case
      when st_isempty(f.geom) or cast(st_isvalid(f.geom) as Boolean) = false then 'INVALID'
      when cast(st_covers(f.blockGeom, f.geom) as Boolean) = false then 'OUTSIDE_BLOCK'
      else 'VALID'
    end
    from footprint f
    """)
  String findPolygonStatus(@Param("blockId") long blockId, @Param("geoJson") String geoJson);

  default PolygonStatus validatePolygon(long blockId, String geoJson) {
    return PolygonStatus.valueOf(findPolygonStatus(blockId, geoJson));
  }

  /**
   * The first change of the block outline after the last application. The outline it replaced is the one those
   * applications used. Without applications or later changes there is none.
   */
  @Query("""
    select min(c.id) from LocationGeometryChange c
    where c.locationType = com.yourco.agro.farm.entity.LocationGeometryChange.LocationType.BLOCK
      and c.locationId = :blockId
      and c.changedAt > (select max(a.createdAt) from FertilizationApplication a
        where a.planId = :planId and (cast(:taskId as Long) is null or a.taskId = :taskId))
    """)
  Optional<Long> findLaterOutlineChange(@Param("planId") long planId, @Param("taskId") Long taskId, @Param("blockId") long blockId);

  // Hibernate Spatial registers st_union only with two arguments, so st_unaryunion(st_collect(...)) is the aggregate union.
  @Query("""
    with target as (
      select st_unaryunion(st_collectionextract(st_makevalid(coalesce(c.previousGeom, b.geom)), 3)) as geom
      from Block b left join LocationGeometryChange c on c.id = :outlineChangeId where b.id = :blockId
    ), recorded as (
      select st_unaryunion(st_collect(a.coverageGeom)) as geom,
        count(*) filter (where a.coverageGeom is null) as unmappedCount
      from FertilizationApplication a
      where a.planId = :planId and (cast(:taskId as Long) is null or a.taskId = :taskId)
    ), parts as (
      select t.geom as blockGeom, r.unmappedCount as unmappedCount,
        st_collectionextract(st_intersection(t.geom, r.geom), 3) as coveredGeom
      from target t, recorded r
    ), zones as (
      select p.blockGeom as blockGeom, p.unmappedCount as unmappedCount, p.coveredGeom as coveredGeom,
        case when p.coveredGeom is null then p.blockGeom
          else st_collectionextract(st_difference(p.blockGeom, p.coveredGeom), 3)
        end as pendingGeom
      from parts p
    )
    select new com.yourco.agro.fertilization.FertilizationCoverageRepository$CoverageRow(
      case when not st_isempty(z.coveredGeom)
        then cast(st_asgeojson(st_forcepolygonccw(st_multi(z.coveredGeom)), 15, 0) as String) end,
      case when not st_isempty(z.pendingGeom)
        then cast(st_asgeojson(st_forcepolygonccw(st_multi(z.pendingGeom)), 15, 0) as String) end,
      coalesce(cast(st_area(geography(z.coveredGeom)) as Double), 0) / 10000,
      cast(st_area(geography(z.pendingGeom)) as Double) / 10000,
      cast(st_area(geography(z.blockGeom)) as Double) / 10000,
      z.unmappedCount)
    from zones z
    """)
  CoverageRow findCoverage(@Param("planId") long planId, @Param("taskId") Long taskId, @Param("blockId") long blockId,
    @Param("outlineChangeId") Long outlineChangeId);

  default CoverageResult calculateCoverage(long planId, Long taskId, long blockId) {
    var outlineChange = findLaterOutlineChange(planId, taskId, blockId);
    var row = findCoverage(planId, taskId, blockId, outlineChange.orElse(null));
    return new CoverageResult(row.coveredGeoJson(), row.pendingGeoJson(), toHectares(row.coveredHectares()),
      toHectares(row.pendingHectares()), toHectares(row.blockHectares()), row.unmappedApplicationCount(), outlineChange.isPresent());
  }

  /**
   * Reproduces PostgreSQL's ROUND(CAST(area AS numeric), 6): HQL casts to BigDecimal as numeric(38,2), so the
   * conversion happens here with the 15 significant digits PostgreSQL uses for double precision values.
   */
  private static BigDecimal toHectares(Double hectares) {
    if (hectares == null) {
      return null;
    }
    return new BigDecimal(hectares).round(new MathContext(15, RoundingMode.HALF_EVEN)).setScale(6, RoundingMode.HALF_UP);
  }
}
