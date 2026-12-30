package com.yourco.agro.events.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import org.hibernate.annotations.DynamicInsert;

@Entity
@Table(name = "legacy_observation_revision")
@DynamicInsert
@IdClass(LegacyObservationRevision.Key.class)
public class LegacyObservationRevision {
  @Id
  @Column(name = "event_id", nullable = false)
  private Long eventId;

  @Id
  @Column(name = "version", nullable = false)
  private Long version;

  @Column(name = "edited_at", nullable = false)
  private Instant editedAt = Instant.now();

  @Column(name = "edited_by_user_id", nullable = false)
  private Long editedByUserId;

  @Column(name = "reason", nullable = false)
  private String reason;

  @Column(name = "before_notes")
  private String beforeNotes;

  @Column(name = "before_symptoms")
  private String beforeSymptoms;

  @Column(name = "before_severity")
  private Integer beforeSeverity;

  @Column(name = "before_problem_code", length = 40)
  private String beforeProblemCode;

  @Column(name = "after_notes")
  private String afterNotes;

  @Column(name = "after_symptoms")
  private String afterSymptoms;

  @Column(name = "after_severity")
  private Integer afterSeverity;

  @Column(name = "after_problem_code", length = 40)
  private String afterProblemCode;

  public Long getEventId() { return eventId; }
  public void setEventId(Long eventId) { this.eventId = eventId; }

  public Long getVersion() { return version; }
  public void setVersion(Long version) { this.version = version; }

  public Instant getEditedAt() { return editedAt; }
  public void setEditedAt(Instant editedAt) { this.editedAt = editedAt; }

  public Long getEditedByUserId() { return editedByUserId; }
  public void setEditedByUserId(Long editedByUserId) { this.editedByUserId = editedByUserId; }

  public String getReason() { return reason; }
  public void setReason(String reason) { this.reason = reason; }

  public String getBeforeNotes() { return beforeNotes; }
  public void setBeforeNotes(String beforeNotes) { this.beforeNotes = beforeNotes; }

  public String getBeforeSymptoms() { return beforeSymptoms; }
  public void setBeforeSymptoms(String beforeSymptoms) { this.beforeSymptoms = beforeSymptoms; }

  public Integer getBeforeSeverity() { return beforeSeverity; }
  public void setBeforeSeverity(Integer beforeSeverity) { this.beforeSeverity = beforeSeverity; }

  public String getBeforeProblemCode() { return beforeProblemCode; }
  public void setBeforeProblemCode(String beforeProblemCode) { this.beforeProblemCode = beforeProblemCode; }

  public String getAfterNotes() { return afterNotes; }
  public void setAfterNotes(String afterNotes) { this.afterNotes = afterNotes; }

  public String getAfterSymptoms() { return afterSymptoms; }
  public void setAfterSymptoms(String afterSymptoms) { this.afterSymptoms = afterSymptoms; }

  public Integer getAfterSeverity() { return afterSeverity; }
  public void setAfterSeverity(Integer afterSeverity) { this.afterSeverity = afterSeverity; }

  public String getAfterProblemCode() { return afterProblemCode; }
  public void setAfterProblemCode(String afterProblemCode) { this.afterProblemCode = afterProblemCode; }

  public static class Key implements Serializable {
    private Long eventId;
    private Long version;

    protected Key() {
    }

    public Key(Long eventId, Long version) {
      this.eventId = eventId;
      this.version = version;
    }

    public Long getEventId() { return eventId; }
    public Long getVersion() { return version; }

    @Override
    public boolean equals(Object other) {
      return other instanceof Key key && Objects.equals(eventId, key.eventId) && Objects.equals(version, key.version);
    }

    @Override
    public int hashCode() {
      return Objects.hash(eventId, version);
    }
  }
}
