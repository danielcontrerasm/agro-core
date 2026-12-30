package com.yourco.agro.events.repo;

import com.yourco.agro.events.entity.LegacyObservationRevision;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Reads and revises historical scouting observations and their audit trail. */
public interface LegacyObservationRepository extends Repository<LegacyObservationRevision, LegacyObservationRevision.Key> {
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select e.id from FieldEvent e where e.id = :eventId")
  Optional<Long> lockEvent(@Param("eventId") Long eventId);

  @Query("""
    select new com.yourco.agro.events.repo.LegacyObservationRepository$CurrentObservation(
      e.legacyObservationVersion, d.suspectedCatalogId, e.notes, d.symptoms, d.severity, d.problemCode)
    from FieldEvent e left join ObservationDetail d on d.eventId = e.id
    where e.id = :eventId and e.eventType = 'SCOUTING_OBSERVATION'
    """)
  List<CurrentObservation> findCurrent(@Param("eventId") Long eventId);

  @Query("""
    select new com.yourco.agro.events.repo.LegacyObservationRepository$RevisionView(
      r.version, r.editedAt, r.editedByUserId, u.name, r.reason,
      r.beforeNotes, r.beforeSymptoms, r.beforeSeverity, r.beforeProblemCode,
      r.afterNotes, r.afterSymptoms, r.afterSeverity, r.afterProblemCode)
    from LegacyObservationRevision r join AppUser u on u.id = r.editedByUserId
    where r.eventId = :eventId and r.version <= :version
    order by r.version desc
    """)
  List<RevisionView> findHistory(@Param("eventId") Long eventId, @Param("version") Long version);

  @Query("select p.code from PhytosanitaryProblem p where p.code = :code and p.active = true")
  List<String> findActiveProblemCode(@Param("code") String code);

  @Modifying(flushAutomatically = true)
  @Query("""
    update ObservationDetail d set d.symptoms = :symptoms, d.severity = :severity, d.problemCode = :problemCode
    where d.eventId = :eventId
    """)
  int updateDetail(@Param("eventId") Long eventId, @Param("symptoms") String symptoms,
                   @Param("severity") Integer severity, @Param("problemCode") String problemCode);

  @Modifying(flushAutomatically = true)
  @Query("""
    insert into ObservationDetail (eventId, symptoms, severity, problemCode)
    values (:eventId, :symptoms, :severity, :problemCode)
    """)
  int insertDetail(@Param("eventId") Long eventId, @Param("symptoms") String symptoms,
                   @Param("severity") Integer severity, @Param("problemCode") String problemCode);

  @Modifying(flushAutomatically = true)
  @Query("update FieldEvent e set e.notes = :notes, e.legacyObservationVersion = :version where e.id = :eventId")
  int updateEvent(@Param("eventId") Long eventId, @Param("notes") String notes, @Param("version") Long version);

  // edited_at keeps the database default, as the original insert did.
  @Modifying(flushAutomatically = true)
  @Query("""
    insert into LegacyObservationRevision (
      eventId, version, editedByUserId, reason,
      beforeNotes, beforeSymptoms, beforeSeverity, beforeProblemCode,
      afterNotes, afterSymptoms, afterSeverity, afterProblemCode)
    values (:eventId, :version, :editedByUserId, :reason,
      :beforeNotes, :beforeSymptoms, :beforeSeverity, :beforeProblemCode,
      :afterNotes, :afterSymptoms, :afterSeverity, :afterProblemCode)
    """)
  int insertRevision(@Param("eventId") Long eventId, @Param("version") Long version,
                     @Param("editedByUserId") Long editedByUserId, @Param("reason") String reason,
                     @Param("beforeNotes") String beforeNotes, @Param("beforeSymptoms") String beforeSymptoms,
                     @Param("beforeSeverity") Integer beforeSeverity, @Param("beforeProblemCode") String beforeProblemCode,
                     @Param("afterNotes") String afterNotes, @Param("afterSymptoms") String afterSymptoms,
                     @Param("afterSeverity") Integer afterSeverity, @Param("afterProblemCode") String afterProblemCode);

  record CurrentObservation(Long version, Long suspectedCatalogId, String notes, String symptoms, Integer severity,
                            String problemCode) {}

  record RevisionView(Long version, Instant editedAt, Long editedByUserId, String editorName, String reason,
                      String beforeNotes, String beforeSymptoms, Integer beforeSeverity, String beforeProblemCode,
                      String afterNotes, String afterSymptoms, Integer afterSeverity, String afterProblemCode) {}
}
