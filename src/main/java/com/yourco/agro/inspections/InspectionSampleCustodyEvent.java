package com.yourco.agro.inspections;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.DynamicInsert;

@Entity
@Table(name = "inspection_sample_custody_event")
@DynamicInsert
public class InspectionSampleCustodyEvent {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "sample_id", nullable = false)
  private Long sampleId;

  @Column(name = "inspection_id", nullable = false)
  private Long inspectionId;

  @Column(name = "request_id", nullable = false)
  private UUID requestId;

  @Column(name = "version", nullable = false)
  private Long version;

  @Column(name = "type", nullable = false, length = 12)
  private String type;

  @Column(name = "occurred_at", nullable = false)
  private Instant occurredAt;

  @Column(name = "sender", nullable = false, length = 200)
  private String sender;

  @Column(name = "recipient", nullable = false, length = 200)
  private String recipient;

  @Column(name = "notes", length = 2000)
  private String notes;

  @Column(name = "recorded_at", nullable = false)
  private Instant recordedAt = Instant.now();

  @Column(name = "recorded_by_user_id", nullable = false)
  private Long recordedByUserId;

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getSampleId() { return sampleId; }
  public void setSampleId(Long sampleId) { this.sampleId = sampleId; }

  public Long getInspectionId() { return inspectionId; }
  public void setInspectionId(Long inspectionId) { this.inspectionId = inspectionId; }

  public UUID getRequestId() { return requestId; }
  public void setRequestId(UUID requestId) { this.requestId = requestId; }

  public Long getVersion() { return version; }
  public void setVersion(Long version) { this.version = version; }

  public String getType() { return type; }
  public void setType(String type) { this.type = type; }

  public Instant getOccurredAt() { return occurredAt; }
  public void setOccurredAt(Instant occurredAt) { this.occurredAt = occurredAt; }

  public String getSender() { return sender; }
  public void setSender(String sender) { this.sender = sender; }

  public String getRecipient() { return recipient; }
  public void setRecipient(String recipient) { this.recipient = recipient; }

  public String getNotes() { return notes; }
  public void setNotes(String notes) { this.notes = notes; }

  public Instant getRecordedAt() { return recordedAt; }
  public void setRecordedAt(Instant recordedAt) { this.recordedAt = recordedAt; }

  public Long getRecordedByUserId() { return recordedByUserId; }
  public void setRecordedByUserId(Long recordedByUserId) { this.recordedByUserId = recordedByUserId; }
}
