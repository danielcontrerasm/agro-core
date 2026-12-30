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
@Table(name = "inspection_notice_event")
@DynamicInsert
public class InspectionNoticeEvent {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "notice_id", nullable = false)
  private Long noticeId;

  @Column(name = "inspection_id", nullable = false)
  private Long inspectionId;

  @Column(name = "request_id", nullable = false)
  private UUID requestId;

  @Column(name = "version", nullable = false)
  private Long version;

  @Column(name = "action", nullable = false, length = 20)
  private String action;

  @Column(name = "reason", length = 2000)
  private String reason;

  @Column(name = "channel", length = 150)
  private String channel;

  @Column(name = "receipt_reference", length = 250)
  private String receiptReference;

  @Column(name = "external_at")
  private Instant externalAt;

  @Column(name = "recorded_at", nullable = false)
  private Instant recordedAt;

  @Column(name = "recorded_by_user_id", nullable = false)
  private Long recordedByUserId;

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getNoticeId() { return noticeId; }
  public void setNoticeId(Long noticeId) { this.noticeId = noticeId; }

  public Long getInspectionId() { return inspectionId; }
  public void setInspectionId(Long inspectionId) { this.inspectionId = inspectionId; }

  public UUID getRequestId() { return requestId; }
  public void setRequestId(UUID requestId) { this.requestId = requestId; }

  public Long getVersion() { return version; }
  public void setVersion(Long version) { this.version = version; }

  public String getAction() { return action; }
  public void setAction(String action) { this.action = action; }

  public String getReason() { return reason; }
  public void setReason(String reason) { this.reason = reason; }

  public String getChannel() { return channel; }
  public void setChannel(String channel) { this.channel = channel; }

  public String getReceiptReference() { return receiptReference; }
  public void setReceiptReference(String receiptReference) { this.receiptReference = receiptReference; }

  public Instant getExternalAt() { return externalAt; }
  public void setExternalAt(Instant externalAt) { this.externalAt = externalAt; }

  public Instant getRecordedAt() { return recordedAt; }
  public void setRecordedAt(Instant recordedAt) { this.recordedAt = recordedAt; }

  public Long getRecordedByUserId() { return recordedByUserId; }
  public void setRecordedByUserId(Long recordedByUserId) { this.recordedByUserId = recordedByUserId; }
}
