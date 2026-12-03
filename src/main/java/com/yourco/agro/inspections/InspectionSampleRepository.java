package com.yourco.agro.inspections;

import com.yourco.agro.persistence.JpaSql;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Repository;

import static com.yourco.agro.inspections.InspectionSampleDtos.*;

@Repository
class InspectionSampleRepository {
  private static final String SAMPLE_CHAIN = """
    SELECT s.*, recorder.name AS recorded_by_name, e.id AS event_id, e.version AS event_version, e.type,
      e.occurred_at, e.sender, e.recipient, e.notes, e.recorded_at AS event_recorded_at,
      e.recorded_by_user_id AS event_user_id, event_author.name AS event_author, e.inspection_id AS event_inspection_id
    FROM inspection_focus_sample s
    JOIN app_user recorder ON recorder.id = s.recorded_by_user_id
    LEFT JOIN inspection_sample_custody_event e ON e.sample_id = s.id
    LEFT JOIN app_user event_author ON event_author.id = e.recorded_by_user_id
    """;

  private final JpaSql queries;

  InspectionSampleRepository(JpaSql queries) {
    this.queries = queries;
  }

  List<Sample> listSamples(long focusId) {
    var rows = queries.select(SAMPLE_CHAIN + " WHERE s.focus_id = ? ORDER BY s.collected_at DESC, s.id DESC, e.version",
      row -> row, focusId);
    Map<Long, List<JpaSql.Row>> bySample = rows.stream()
      .collect(Collectors.groupingBy(row -> row.longValue("id"), LinkedHashMap::new, Collectors.toList()));
    return bySample.values().stream().map(this::readSample).toList();
  }

  Optional<Sample> findSample(long focusId, long sampleId) {
    var rows = queries.select(SAMPLE_CHAIN + " WHERE s.focus_id = ? AND s.id = ? ORDER BY e.version",
      row -> row, focusId, sampleId);
    return rows.isEmpty() ? Optional.empty() : Optional.of(readSample(rows));
  }

  Long findCollectedSampleId(long focusId, UUID requestId) {
    return queries.values("SELECT id FROM inspection_focus_sample WHERE focus_id = ? AND request_id = ?",
      Long.class, focusId, requestId).stream().findFirst().orElse(null);
  }

  boolean hasReference(long focusId, String reference) {
    return queries.value("SELECT count(*) FROM inspection_focus_sample WHERE focus_id = ? AND reference = ?",
      Long.class, focusId, reference) > 0;
  }

  long createSample(long focusId, long inspectionId, long authorId, CollectSample request) {
    return queries.insert("""
      INSERT INTO inspection_focus_sample(focus_id, inspection_id, request_id, reference, matrix, origin,
        collected_at, collected_by, current_holder, recorded_by_user_id)
      VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
      """, focusId, inspectionId, request.requestId(), request.reference().strip(), request.matrix().strip(),
      request.origin().strip(), request.collectedAt(), request.collectedBy().strip(), request.collectedBy().strip(), authorId);
  }

  boolean lockSample(long focusId, long sampleId) {
    return !queries.values("SELECT id FROM inspection_focus_sample WHERE focus_id = ? AND id = ? FOR UPDATE",
      Long.class, focusId, sampleId).isEmpty();
  }

  Long findEventVersion(long sampleId, UUID requestId) {
    return queries.values("SELECT version FROM inspection_sample_custody_event WHERE sample_id = ? AND request_id = ?",
      Long.class, sampleId, requestId).stream().findFirst().orElse(null);
  }

  void appendEvent(Sample sample, long inspectionId, long authorId, RecordCustodyEvent request,
    String recipient, String notes, SampleStatus nextStatus) {
    long version = sample.version() + 1;
    queries.execute("""
      INSERT INTO inspection_sample_custody_event(sample_id, inspection_id, request_id, version, type,
        occurred_at, sender, recipient, notes, recorded_by_user_id)
      VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
      """, sample.id(), inspectionId, request.requestId(), version, request.type().name(), request.occurredAt(),
      sample.currentHolder(), recipient, notes, authorId);
    queries.execute("UPDATE inspection_focus_sample SET status = ?, version = ?, current_holder = ? WHERE id = ?",
      nextStatus.name(), version, recipient, sample.id());
  }

  private Sample readSample(List<JpaSql.Row> rows) {
    var first = rows.get(0);
    var events = rows.stream().filter(row -> row.value("event_id", Long.class) != null).map(this::readEvent).toList();
    return new Sample(first.longValue("id"), first.longValue("focus_id"), first.longValue("inspection_id"),
      first.text("reference"), first.text("matrix"), first.text("origin"), first.instant("collected_at"),
      first.text("collected_by"), first.longValue("recorded_by_user_id"), first.text("recorded_by_name"),
      first.instant("recorded_at"), SampleStatus.valueOf(first.text("status")), first.longValue("version"),
      first.text("current_holder"), events);
  }

  private CustodyEvent readEvent(JpaSql.Row row) {
    return new CustodyEvent(row.longValue("event_id"), row.longValue("event_version"),
      CustodyEventType.valueOf(row.text("type")), row.instant("occurred_at"), row.text("sender"), row.text("recipient"),
      row.text("notes"), row.instant("event_recorded_at"), row.longValue("event_user_id"), row.text("event_author"),
      row.longValue("event_inspection_id"));
  }
}
