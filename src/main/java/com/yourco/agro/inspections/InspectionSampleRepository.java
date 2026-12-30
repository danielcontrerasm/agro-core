package com.yourco.agro.inspections;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import static com.yourco.agro.inspections.InspectionSampleDtos.*;

interface InspectionSampleRepository extends Repository<InspectionFocusSample, Long> {
  String SAMPLE_CHAIN = """
    select new com.yourco.agro.inspections.InspectionSampleRepository$SampleRow(
      s.id, s.focusId, s.inspectionId, s.reference, s.matrix, s.origin, s.collectedAt, s.collectedBy,
      s.recordedByUserId, recorder.name, s.recordedAt, s.status, s.version, s.currentHolder,
      e.id, e.version, e.type, e.occurredAt, e.sender, e.recipient, e.notes, e.recordedAt, e.recordedByUserId,
      eventAuthor.name, e.inspectionId)
    from InspectionFocusSample s
    join AppUser recorder on recorder.id = s.recordedByUserId
    left join InspectionSampleCustodyEvent e on e.sampleId = s.id
    left join AppUser eventAuthor on eventAuthor.id = e.recordedByUserId
    """;

  @Query(SAMPLE_CHAIN + " where s.focusId = :focusId order by s.collectedAt desc, s.id desc, e.version")
  List<SampleRow> findFocusRows(@Param("focusId") Long focusId);

  @Query(SAMPLE_CHAIN + " where s.focusId = :focusId and s.id = :sampleId order by e.version")
  List<SampleRow> findSampleRows(@Param("focusId") Long focusId, @Param("sampleId") Long sampleId);

  @Query("select s.id from InspectionFocusSample s where s.focusId = :focusId and s.requestId = :requestId")
  Optional<Long> findRequestSampleId(@Param("focusId") Long focusId, @Param("requestId") UUID requestId);

  boolean existsByFocusIdAndReference(Long focusId, String reference);

  // Inserted without recorded_at so the column default keeps the database clock.
  @Modifying(flushAutomatically = true)
  @Query("""
    insert into InspectionFocusSample (focusId, inspectionId, requestId, reference, matrix, origin, collectedAt,
      collectedBy, currentHolder, recordedByUserId)
    values (:focusId, :inspectionId, :requestId, :reference, :matrix, :origin, :collectedAt, :collectedBy,
      :currentHolder, :userId)
    """)
  int insertSample(@Param("focusId") Long focusId, @Param("inspectionId") Long inspectionId,
                   @Param("requestId") UUID requestId, @Param("reference") String reference,
                   @Param("matrix") String matrix, @Param("origin") String origin,
                   @Param("collectedAt") Instant collectedAt, @Param("collectedBy") String collectedBy,
                   @Param("currentHolder") String currentHolder, @Param("userId") Long userId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select s.id from InspectionFocusSample s where s.focusId = :focusId and s.id = :sampleId")
  Optional<Long> findLockedSampleId(@Param("focusId") Long focusId, @Param("sampleId") Long sampleId);

  @Query("""
    select e.version from InspectionSampleCustodyEvent e where e.sampleId = :sampleId and e.requestId = :requestId
    """)
  Optional<Long> findEventVersionByRequest(@Param("sampleId") Long sampleId, @Param("requestId") UUID requestId);

  // Inserted without recorded_at so the column default keeps the database clock.
  @Modifying(flushAutomatically = true)
  @Query("""
    insert into InspectionSampleCustodyEvent (sampleId, inspectionId, requestId, version, type, occurredAt, sender,
      recipient, notes, recordedByUserId)
    values (:sampleId, :inspectionId, :requestId, :version, :type, :occurredAt, :sender, :recipient, :notes, :userId)
    """)
  int insertEvent(@Param("sampleId") Long sampleId, @Param("inspectionId") Long inspectionId,
                  @Param("requestId") UUID requestId, @Param("version") Long version, @Param("type") String type,
                  @Param("occurredAt") Instant occurredAt, @Param("sender") String sender,
                  @Param("recipient") String recipient, @Param("notes") String notes, @Param("userId") Long userId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update InspectionFocusSample s set s.status = :status, s.version = :version, s.currentHolder = :holder
    where s.id = :sampleId
    """)
  int updateCustody(@Param("sampleId") Long sampleId, @Param("status") String status, @Param("version") Long version,
                    @Param("holder") String holder);

  default List<Sample> listSamples(long focusId) {
    var bySample = findFocusRows(focusId).stream()
      .collect(Collectors.groupingBy(SampleRow::id, LinkedHashMap::new, Collectors.toList()));
    return bySample.values().stream().map(InspectionSampleRepository::readSample).toList();
  }

  default Optional<Sample> findSample(long focusId, long sampleId) {
    var rows = findSampleRows(focusId, sampleId);
    return rows.isEmpty() ? Optional.empty() : Optional.of(readSample(rows));
  }

  default Long findCollectedSampleId(long focusId, UUID requestId) {
    return findRequestSampleId(focusId, requestId).orElse(null);
  }

  default boolean hasReference(long focusId, String reference) {
    return existsByFocusIdAndReference(focusId, reference);
  }

  default long createSample(long focusId, long inspectionId, long authorId, CollectSample request) {
    insertSample(focusId, inspectionId, request.requestId(), request.reference().strip(), request.matrix().strip(),
      request.origin().strip(), request.collectedAt(), request.collectedBy().strip(), request.collectedBy().strip(),
      authorId);
    return findRequestSampleId(focusId, request.requestId()).orElseThrow();
  }

  default boolean lockSample(long focusId, long sampleId) {
    return findLockedSampleId(focusId, sampleId).isPresent();
  }

  default Long findEventVersion(long sampleId, UUID requestId) {
    return findEventVersionByRequest(sampleId, requestId).orElse(null);
  }

  default void appendEvent(Sample sample, long inspectionId, long authorId, RecordCustodyEvent request,
                           String recipient, String notes, SampleStatus nextStatus) {
    long version = sample.version() + 1;
    insertEvent(sample.id(), inspectionId, request.requestId(), version, request.type().name(), request.occurredAt(),
      sample.currentHolder(), recipient, notes, authorId);
    updateCustody(sample.id(), nextStatus.name(), version, recipient);
  }

  private static Sample readSample(List<SampleRow> rows) {
    var first = rows.get(0);
    var events = rows.stream().filter(row -> row.eventId() != null).map(SampleRow::toEvent).toList();
    return new Sample(first.id(), first.focusId(), first.inspectionId(), first.reference(), first.matrix(),
      first.origin(), first.collectedAt(), first.collectedBy(), first.recordedByUserId(), first.recordedByName(),
      first.recordedAt(), SampleStatus.valueOf(first.status()), first.version(), first.currentHolder(), events);
  }

  record SampleRow(Long id, Long focusId, Long inspectionId, String reference, String matrix, String origin,
                   Instant collectedAt, String collectedBy, Long recordedByUserId, String recordedByName,
                   Instant recordedAt, String status, Long version, String currentHolder, Long eventId,
                   Long eventVersion, String eventType, Instant eventOccurredAt, String eventSender,
                   String eventRecipient, String eventNotes, Instant eventRecordedAt, Long eventUserId,
                   String eventAuthor, Long eventInspectionId) {
    CustodyEvent toEvent() {
      return new CustodyEvent(eventId, eventVersion, CustodyEventType.valueOf(eventType), eventOccurredAt,
        eventSender, eventRecipient, eventNotes, eventRecordedAt, eventUserId, eventAuthor, eventInspectionId);
    }
  }
}
