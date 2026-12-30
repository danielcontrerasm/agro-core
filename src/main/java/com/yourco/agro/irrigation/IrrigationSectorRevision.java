package com.yourco.agro.irrigation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.DynamicInsert;

@Entity
@Table(name = "irrigation_sector_revision")
@DynamicInsert
public class IrrigationSectorRevision {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "sector_id", nullable = false)
  private Long sectorId;

  @Column(name = "details", nullable = false)
  private String details;

  @Column(name = "reason", nullable = false, length = 2000)
  private String reason;

  @Column(name = "created_by", nullable = false)
  private Long createdBy;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt = Instant.now();

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getSectorId() { return sectorId; }
  public void setSectorId(Long sectorId) { this.sectorId = sectorId; }

  public String getDetails() { return details; }
  public void setDetails(String details) { this.details = details; }

  public String getReason() { return reason; }
  public void setReason(String reason) { this.reason = reason; }

  public Long getCreatedBy() { return createdBy; }
  public void setCreatedBy(Long createdBy) { this.createdBy = createdBy; }

  public Instant getCreatedAt() { return createdAt; }
  public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
