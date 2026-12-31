package com.yourco.agro.inspections;

import jakarta.persistence.LockModeType;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.LinearRing;
import org.locationtech.jts.geom.PrecisionModel;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import static com.yourco.agro.inspections.InspectionFocusDtos.*;

interface InspectionFocusRepository extends Repository<InspectionFocusRevision, Long> {
  enum LocationStatus { ACCEPTED, INVALID, OUTSIDE_BLOCK, OUTSIDE_ROW }
  record PreviousSubmission(RevisionView revision, boolean sameGeometry) {}

  // Follow-up visits of a focus that stay on the focus block.
  String FOCUS_VISITS = """
    with visits as (
      select i.id as id, i.blockId as blockId from PhytosanitaryInspection i
      where i.id = :focusId and i.blockId = :blockId
      union all
      select child.id as id, child.blockId as blockId from PhytosanitaryInspection child
      join visits parent on child.parentInspectionId = parent.id and child.blockId = parent.blockId
    )
    """;

  String REVISION_VIEW = """
    select new com.yourco.agro.inspections.InspectionFocusRepository$RevisionView(
      r.id, r.focusId, r.inspectionId, i.blockId, i.rowId, i.problemCode, r.version,
      cast(st_asgeojson(r.geom, 17, 0) as String), r.captureMethod, r.accuracyMeters, r.recordedAt,
      r.recordedByUserId, u.name)
    """;
  String REVISION_FROM = """
    from InspectionFocusRevision r join PhytosanitaryInspection i on i.id = r.inspectionId
    join AppUser u on u.id = r.recordedByUserId
    """;

  @Query("""
    with ancestry as (
      select i.id as id, i.parentInspectionId as parentId from PhytosanitaryInspection i where i.id = :inspectionId
      union all
      select p.id as id, p.parentInspectionId as parentId from PhytosanitaryInspection p
      join ancestry a on a.parentId = p.id
    )
    select a.id from ancestry a where a.parentId is null
    """)
  Long findRootInspectionId(@Param("inspectionId") Long inspectionId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select i.id from PhytosanitaryInspection i where i.id = :focusId")
  Optional<Long> lockFocus(@Param("focusId") Long focusId);

  @Query("select coalesce(max(r.version), 0) from InspectionFocusRevision r where r.focusId = :focusId")
  Long findLatestVersion(@Param("focusId") Long focusId);

  @Query(REVISION_VIEW + REVISION_FROM + " where r.focusId = :focusId order by r.version desc")
  List<RevisionView> findHistory(@Param("focusId") Long focusId);

  @Query(REVISION_VIEW + REVISION_FROM + " where r.focusId = :focusId and r.id = :revisionId")
  Optional<RevisionView> findRevision(@Param("focusId") Long focusId, @Param("revisionId") Long revisionId);

  @Query(REVISION_VIEW + REVISION_FROM + " where r.focusId = :focusId and r.requestId = :requestId")
  Optional<RevisionView> findRequestRevision(@Param("focusId") Long focusId, @Param("requestId") UUID requestId);

  // Equivalent to DISTINCT ON (focus_id) ... ORDER BY version DESC: versions are unique per focus.
  @Query(REVISION_VIEW + REVISION_FROM + """
    join Block b on b.id = i.blockId join Field f on f.id = b.field.id
    where f.farm.id = :farmId and r.version = (
      select max(latest.version) from InspectionFocusRevision latest
      join PhytosanitaryInspection visit on visit.id = latest.inspectionId
      join AppUser recorder on recorder.id = latest.recordedByUserId
      join Block visitBlock on visitBlock.id = visit.blockId join Field visitField on visitField.id = visitBlock.field.id
      where latest.focusId = r.focusId and visitField.farm.id = :farmId
    )
    order by r.focusId
    """)
  List<RevisionView> findLatestForFarm(@Param("farmId") Long farmId);

  @Query("""
    select cast(st_orderingequals(r.geom, st_geomfromgeojson(:geometry)) as Boolean)
    from InspectionFocusRevision r where r.id = :revisionId
    """)
  Boolean hasSameGeometry(@Param("revisionId") Long revisionId, @Param("geometry") String geometryJson);

  @Query("""
    select case
      when cast(st_isempty(st_geomfromgeojson(:geometry)) as Boolean) = true
        or cast(st_isvalid(st_geomfromgeojson(:geometry)) as Boolean) = false
        then 'INVALID'
      when cast(st_covers(st_collectionextract(st_makevalid(b.geom), 3), st_geomfromgeojson(:geometry)) as Boolean) = false
        then 'OUTSIDE_BLOCK'
      when i.rowId is null then 'ACCEPTED'
      when cast(st_geometrytype(st_geomfromgeojson(:geometry)) as String) = 'ST_Point' then case
        when cast(st_dwithin(geography(st_closestpoint(rl.geom, st_geomfromgeojson(:geometry))),
          geography(st_geomfromgeojson(:geometry)), 0.02) as Boolean) = true
        then 'ACCEPTED' else 'OUTSIDE_ROW' end
      when cast(st_intersects(rl.geom, st_geomfromgeojson(:geometry)) as Boolean) = true then 'ACCEPTED'
      else 'OUTSIDE_ROW'
    end
    from PhytosanitaryInspection i join Block b on b.id = i.blockId left join RowLine rl on rl.id = i.rowId
    where i.id = :inspectionId
    """)
  String findLocationStatus(@Param("inspectionId") Long inspectionId, @Param("geometry") String geometryJson);

  // Inserted without recorded_at so the column default keeps the database clock.
  @Modifying(flushAutomatically = true)
  @Query("""
    insert into InspectionFocusRevision (focusId, inspectionId, requestId, version, geom, captureMethod,
      accuracyMeters, recordedByUserId)
    values (:focusId, :inspectionId, :requestId, :version, :geometry, :captureMethod, :accuracyMeters, :userId)
    """)
  int insertRevision(@Param("focusId") Long focusId, @Param("inspectionId") Long inspectionId,
                     @Param("requestId") UUID requestId, @Param("version") Long version,
                     @Param("geometry") Geometry geometry, @Param("captureMethod") String captureMethod,
                     @Param("accuracyMeters") BigDecimal accuracyMeters, @Param("userId") Long userId);

  @Query("""
    select new com.yourco.agro.inspections.InspectionFocusRepository$VisitItem(s.inspectionId, s.id, s.reference,
      s.matrix, s.collectedAt)
    from InspectionFocusSample s join PhytosanitaryInspection i on i.id = s.inspectionId
    where s.focusId = :focusId and i.blockId = :blockId order by s.collectedAt, s.id
    """)
  List<VisitItem> findEvolutionSamples(@Param("focusId") Long focusId, @Param("blockId") Long blockId);

  @Query(FOCUS_VISITS + """
    select new com.yourco.agro.inspections.InspectionFocusRepository$VisitItem(t.inspectionId, t.id, t.description,
      t.product, t.occurredAt)
    from InspectionTreatment t join visits v on v.id = t.inspectionId order by t.occurredAt, t.id
    """)
  List<VisitItem> findEvolutionTreatments(@Param("focusId") Long focusId, @Param("blockId") Long blockId);

  @Query(FOCUS_VISITS + """
    select new com.yourco.agro.inspections.InspectionFocusRepository$VisitView(i.id, i.parentInspectionId,
      i.inspectedAt, i.inspectedPlants, i.affectedPlants, i.severityPercent, i.severityMethod, i.affectedAreaHa,
      i.assessmentStatus, i.resolved, i.canceledAt)
    from PhytosanitaryInspection i join visits v on v.id = i.id order by i.inspectedAt, i.id
    """)
  List<VisitView> findEvolutionVisitViews(@Param("focusId") Long focusId, @Param("blockId") Long blockId);

  default long findFocusId(long inspectionId) {
    return findRootInspectionId(inspectionId);
  }

  default long latestVersion(long focusId) {
    return findLatestVersion(focusId);
  }

  default Optional<PreviousSubmission> findPrevious(long focusId, RecordRevision request, String geometryJson) {
    return findRequestRevision(focusId, request.requestId())
      .map(revision -> new PreviousSubmission(revision,
        Boolean.TRUE.equals(hasSameGeometry(revision.id(), geometryJson))));
  }

  default LocationStatus checkLocation(long inspectionId, String geometryJson) {
    return LocationStatus.valueOf(findLocationStatus(inspectionId, geometryJson));
  }

  default RevisionView append(long focusId, long inspectionId, long userId, RecordRevision request) {
    insertRevision(focusId, inspectionId, request.requestId(), request.version() + 1, toGeometry(request.geometry()),
      request.captureMethod().strip(), request.accuracyMeters(), userId);
    return findRequestRevision(focusId, request.requestId()).orElseThrow();
  }

  // Builds the same 2D EPSG:4326 geometry that ST_GeomFromGeoJSON reads from the validated request.
  private static Geometry toGeometry(FocusGeometry geometry) {
    var factory = new GeometryFactory(new PrecisionModel(), 4326);
    if (geometry instanceof FocusPoint point) {
      return factory.createPoint(toCoordinate(point.coordinates()));
    }
    var rings = ((FocusPolygon) geometry).coordinates().stream()
      .map(ring -> factory.createLinearRing(ring.stream().map(InspectionFocusRepository::toCoordinate)
        .toArray(Coordinate[]::new)))
      .toList();
    return factory.createPolygon(rings.get(0), rings.subList(1, rings.size()).toArray(LinearRing[]::new));
  }

  private static Coordinate toCoordinate(List<Double> position) {
    return new Coordinate(position.get(0), position.get(1));
  }

  default List<EvolutionVisit> findEvolutionVisits(long focusId, long blockId) {
    Map<Long, List<EvolutionSample>> samples = findEvolutionSamples(focusId, blockId).stream()
      .collect(Collectors.groupingBy(VisitItem::inspectionId, Collectors.mapping(
        item -> new EvolutionSample(item.id(), item.firstText(), item.secondText(), item.recordedAt()),
        Collectors.toUnmodifiableList())));
    Map<Long, List<EvolutionTreatment>> treatments = findEvolutionTreatments(focusId, blockId).stream()
      .collect(Collectors.groupingBy(VisitItem::inspectionId, Collectors.mapping(
        item -> new EvolutionTreatment(item.id(), item.recordedAt(), item.firstText(), item.secondText()),
        Collectors.toUnmodifiableList())));
    return findEvolutionVisitViews(focusId, blockId).stream().map(visit -> {
      int inspectedPlants = visit.inspectedPlants();
      int affectedPlants = visit.affectedPlants();
      return new EvolutionVisit(visit.id(), visit.parentInspectionId(), visit.inspectedAt(), inspectedPlants,
        affectedPlants, InspectionDtos.calculateIncidencePercent(inspectedPlants, affectedPlants),
        visit.severityPercent(), visit.severityMethod(), visit.affectedAreaHa(),
        InspectionDtos.AssessmentStatus.valueOf(visit.assessmentStatus()), Boolean.TRUE.equals(visit.resolved()),
        visit.canceledAt(), samples.getOrDefault(visit.id(), List.of()), treatments.getOrDefault(visit.id(), List.of()));
    }).toList();
  }

  record RevisionView(Long id, Long focusId, Long inspectionId, Long blockId, Long rowId, String problemCode,
                      Long version, String geometryJson, String captureMethod, BigDecimal accuracyMeters,
                      Instant recordedAt, Long recordedByUserId, String recordedByName) {}

  // A sample (reference, matrix) or a treatment (description, product) recorded on one visit.
  record VisitItem(Long inspectionId, Long id, String firstText, String secondText, Instant recordedAt) {}

  record VisitView(Long id, Long parentInspectionId, Instant inspectedAt, Integer inspectedPlants,
                   Integer affectedPlants, Double severityPercent, String severityMethod, Double affectedAreaHa,
                   String assessmentStatus, Boolean resolved, Instant canceledAt) {}
}
