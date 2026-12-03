package com.yourco.agro.inspections;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yourco.agro.persistence.JpaSql;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import static com.yourco.agro.inspections.InspectionFocusDtos.*;

@Repository
public class InspectionFocusRepository {
  enum LocationStatus { ACCEPTED, INVALID, OUTSIDE_BLOCK, OUTSIDE_ROW }
  record PreviousSubmission(FocusRevision revision, boolean sameGeometry) {}
  private record VisitItem<T>(long inspectionId, T item) {}

  private static final String FOCUS_VISITS = """
    WITH RECURSIVE visits AS (
      SELECT id, block_id FROM phytosanitary_inspection WHERE id = ? AND block_id = ?
      UNION ALL
      SELECT i.id, i.block_id FROM phytosanitary_inspection i
      JOIN visits parent ON i.parent_inspection_id = parent.id AND i.block_id = parent.block_id
    )
    """;

  private static final String REVISION_COLUMNS = """
    r.id, r.focus_id, r.inspection_id, r.version, r.capture_method, r.accuracy_meters,
    r.recorded_at, r.recorded_by_user_id, u.name AS recorded_by_name, i.block_id, i.row_id,
    i.problem_code, ST_AsGeoJSON(r.geom, 17, 0) AS geometry
    """;
  private static final String REVISION_FROM = """
    FROM inspection_focus_revision r JOIN phytosanitary_inspection i ON i.id = r.inspection_id
    JOIN app_user u ON u.id = r.recorded_by_user_id
    """;
  private final JpaSql queries;
  private final ObjectMapper json;

  InspectionFocusRepository(JpaSql queries, ObjectMapper json) {
    this.queries = queries;
    this.json = json;
  }

  long findFocusId(long inspectionId) {
    return queries.value("""
      WITH RECURSIVE ancestry AS (
        SELECT id, parent_inspection_id FROM phytosanitary_inspection WHERE id = ?
        UNION ALL
        SELECT p.id, p.parent_inspection_id FROM phytosanitary_inspection p
        JOIN ancestry a ON a.parent_inspection_id = p.id
      )
      SELECT id FROM ancestry WHERE parent_inspection_id IS NULL
      """, Long.class, inspectionId);
  }

  void lockFocus(long focusId) {
    queries.value("SELECT id FROM phytosanitary_inspection WHERE id = ? FOR UPDATE", Long.class, focusId);
  }

  long latestVersion(long focusId) {
    return queries.value("SELECT COALESCE(MAX(version), 0) FROM inspection_focus_revision WHERE focus_id = ?",
      Long.class, focusId);
  }

  List<FocusRevision> findHistory(long focusId) {
    return queries.select("SELECT " + REVISION_COLUMNS + REVISION_FROM
      + " WHERE r.focus_id = ? ORDER BY r.version DESC", this::revision, focusId);
  }

  List<EvolutionVisit> findEvolutionVisits(long focusId, long blockId) {
    var samples = groupByVisit(queries.select("""
      SELECT s.inspection_id, s.id, s.reference, s.matrix, s.collected_at FROM inspection_focus_sample s
      JOIN phytosanitary_inspection i ON i.id = s.inspection_id
      WHERE s.focus_id = ? AND i.block_id = ? ORDER BY s.collected_at, s.id
      """, row -> new VisitItem<>(row.longValue("inspection_id"), new EvolutionSample(
        row.longValue("id"), row.text("reference"), row.text("matrix"), row.instant("collected_at"))), focusId, blockId));
    var treatments = groupByVisit(queries.select(FOCUS_VISITS + """
      SELECT t.inspection_id, t.id, t.occurred_at, t.description, t.product
      FROM inspection_treatment t JOIN visits ON visits.id = t.inspection_id ORDER BY t.occurred_at, t.id
      """, row -> new VisitItem<>(row.longValue("inspection_id"), new EvolutionTreatment(
        row.longValue("id"), row.instant("occurred_at"), row.text("description"), row.text("product"))), focusId, blockId));

    return queries.select(FOCUS_VISITS + """
      SELECT i.id, i.parent_inspection_id, i.inspected_at, i.inspected_plants, i.affected_plants,
        i.severity_percent, i.severity_method, i.affected_area_ha, i.assessment_status, i.resolved, i.canceled_at
      FROM phytosanitary_inspection i JOIN visits ON visits.id = i.id ORDER BY i.inspected_at, i.id
      """, row -> {
        long inspectionId = row.longValue("id");
        int inspectedPlants = row.intValue("inspected_plants");
        int affectedPlants = row.intValue("affected_plants");
        return new EvolutionVisit(inspectionId, row.value("parent_inspection_id", Long.class), row.instant("inspected_at"),
          inspectedPlants, affectedPlants, InspectionDtos.calculateIncidencePercent(inspectedPlants, affectedPlants),
          row.doubleValue("severity_percent"), row.text("severity_method"), row.value("affected_area_ha", Double.class),
          InspectionDtos.AssessmentStatus.valueOf(row.text("assessment_status")), row.booleanValue("resolved"),
          row.instant("canceled_at"), samples.getOrDefault(inspectionId, List.of()), treatments.getOrDefault(inspectionId, List.of()));
      }, focusId, blockId);
  }

  private static <T> Map<Long, List<T>> groupByVisit(List<VisitItem<T>> items) {
    return items.stream().collect(Collectors.groupingBy(VisitItem::inspectionId,
      Collectors.mapping(VisitItem::item, Collectors.toUnmodifiableList())));
  }

  Optional<FocusRevision> findRevision(long focusId, long revisionId) {
    return queries.select("SELECT " + REVISION_COLUMNS + REVISION_FROM
      + " WHERE r.focus_id = ? AND r.id = ?", this::revision, focusId, revisionId).stream().findFirst();
  }

  List<FocusRevision> findLatestForFarm(long farmId) {
    return queries.select("SELECT DISTINCT ON (r.focus_id) " + REVISION_COLUMNS + REVISION_FROM + """
      JOIN block b ON b.id = i.block_id JOIN field f ON f.id = b.field_id
      WHERE f.farm_id = ? ORDER BY r.focus_id, r.version DESC
      """, this::revision, farmId);
  }

  Optional<PreviousSubmission> findPrevious(long focusId, RecordRevision request, String geometryJson) {
    return queries.select("SELECT " + REVISION_COLUMNS + """
      , ST_OrderingEquals(r.geom, ST_GeomFromGeoJSON(CAST(? AS jsonb))) AS same_geometry
      """ + REVISION_FROM + " WHERE r.focus_id = ? AND r.request_id = ?",
      row -> new PreviousSubmission(revision(row), row.booleanValue("same_geometry")),
      geometryJson, focusId, request.requestId()).stream().findFirst();
  }

  LocationStatus checkLocation(long inspectionId, String geometryJson) {
    String status = queries.value("""
      WITH focus AS (SELECT ST_GeomFromGeoJSON(CAST(? AS jsonb)) AS geom)
      SELECT CASE
        WHEN ST_IsEmpty(focus.geom) OR NOT ST_IsValid(focus.geom) THEN 'INVALID'
        WHEN NOT ST_Covers(ST_CollectionExtract(ST_MakeValid(b.geom), 3), focus.geom) THEN 'OUTSIDE_BLOCK'
        WHEN i.row_id IS NULL THEN 'ACCEPTED'
        WHEN GeometryType(focus.geom) = 'POINT' THEN CASE
          WHEN ST_DWithin(CAST(ST_ClosestPoint(rl.geom, focus.geom) AS geography), CAST(focus.geom AS geography), 0.02)
          THEN 'ACCEPTED' ELSE 'OUTSIDE_ROW' END
        WHEN ST_Intersects(rl.geom, focus.geom) THEN 'ACCEPTED'
        ELSE 'OUTSIDE_ROW'
      END FROM phytosanitary_inspection i JOIN block b ON b.id = i.block_id
      LEFT JOIN row_line rl ON rl.id = i.row_id CROSS JOIN focus WHERE i.id = ?
      """, String.class, geometryJson, inspectionId);
    return LocationStatus.valueOf(status);
  }

  FocusRevision append(long focusId, long inspectionId, long userId, RecordRevision request, String geometryJson) {
    long id = queries.insert("""
      INSERT INTO inspection_focus_revision (focus_id, inspection_id, request_id, version, geom,
        capture_method, accuracy_meters, recorded_by_user_id)
      VALUES (?, ?, ?, ?, ST_GeomFromGeoJSON(CAST(? AS jsonb)), ?, ?, ?)
      """, focusId, inspectionId, request.requestId(), request.version() + 1, geometryJson,
      request.captureMethod().strip(), request.accuracyMeters(), userId);
    return findRevision(focusId, id).orElseThrow();
  }

  String writeGeometry(FocusGeometry geometry) {
    try {
      return json.writerFor(FocusGeometry.class).writeValueAsString(geometry);
    } catch (JsonProcessingException error) {
      throw new IllegalStateException("No se pudo serializar la geometría del foco", error);
    }
  }

  private FocusRevision revision(JpaSql.Row row) {
    try {
      var geometry = json.readValue(row.text("geometry"), FocusGeometry.class);
      return new FocusRevision(row.longValue("id"), row.longValue("focus_id"), row.longValue("inspection_id"),
        row.longValue("block_id"), row.value("row_id", Long.class), row.text("problem_code"), row.longValue("version"),
        geometry, row.text("capture_method"), row.value("accuracy_meters", java.math.BigDecimal.class),
        row.instant("recorded_at"), row.longValue("recorded_by_user_id"), row.text("recorded_by_name"));
    } catch (JsonProcessingException error) {
      throw new IllegalStateException("No se pudo leer la geometría del foco", error);
    }
  }
}
