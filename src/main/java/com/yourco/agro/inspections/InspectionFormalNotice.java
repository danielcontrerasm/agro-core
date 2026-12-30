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
@Table(name = "inspection_formal_notice")
@DynamicInsert
public class InspectionFormalNotice {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "focus_id", nullable = false)
  private Long focusId;

  @Column(name = "inspection_id", nullable = false)
  private Long inspectionId;

  @Column(name = "request_id", nullable = false)
  private UUID requestId;

  @Column(name = "block_id", nullable = false)
  private Long blockId;

  @Column(name = "row_id")
  private Long rowId;

  @Column(name = "problem_code", nullable = false, length = 40)
  private String problemCode;

  @Column(name = "focus_revision_version")
  private Long focusRevisionVersion;

  @Column(name = "cause", nullable = false, length = 2000)
  private String cause;

  @Column(name = "authority", nullable = false, length = 250)
  private String authority;

  @Column(name = "protocol", nullable = false, length = 250)
  private String protocol;

  @Column(name = "protocol_version", nullable = false, length = 100)
  private String protocolVersion;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "created_by_user_id", nullable = false)
  private Long createdByUserId;

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getFocusId() { return focusId; }
  public void setFocusId(Long focusId) { this.focusId = focusId; }

  public Long getInspectionId() { return inspectionId; }
  public void setInspectionId(Long inspectionId) { this.inspectionId = inspectionId; }

  public UUID getRequestId() { return requestId; }
  public void setRequestId(UUID requestId) { this.requestId = requestId; }

  public Long getBlockId() { return blockId; }
  public void setBlockId(Long blockId) { this.blockId = blockId; }

  public Long getRowId() { return rowId; }
  public void setRowId(Long rowId) { this.rowId = rowId; }

  public String getProblemCode() { return problemCode; }
  public void setProblemCode(String problemCode) { this.problemCode = problemCode; }

  public Long getFocusRevisionVersion() { return focusRevisionVersion; }
  public void setFocusRevisionVersion(Long focusRevisionVersion) { this.focusRevisionVersion = focusRevisionVersion; }

  public String getCause() { return cause; }
  public void setCause(String cause) { this.cause = cause; }

  public String getAuthority() { return authority; }
  public void setAuthority(String authority) { this.authority = authority; }

  public String getProtocol() { return protocol; }
  public void setProtocol(String protocol) { this.protocol = protocol; }

  public String getProtocolVersion() { return protocolVersion; }
  public void setProtocolVersion(String protocolVersion) { this.protocolVersion = protocolVersion; }

  public Instant getCreatedAt() { return createdAt; }
  public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

  public Long getCreatedByUserId() { return createdByUserId; }
  public void setCreatedByUserId(Long createdByUserId) { this.createdByUserId = createdByUserId; }
}
