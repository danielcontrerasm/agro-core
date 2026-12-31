package com.yourco.agro.monitoring;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

@Entity
@Immutable
@Table(name = "harvest_correction")
public class HarvestCorrection {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(name = "record_id", nullable = false)
  private Long recordId;

  @Column(name = "record_version", nullable = false)
  private Long recordVersion;

  @Column(name = "reason", length = 1000)
  private String reason;

  @Column(name = "corrected_by_user_id", nullable = false)
  private Long correctedByUserId;

  @Column(name = "corrected_at", nullable = false)
  private Instant correctedAt;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "previous_values", nullable = false, columnDefinition = "jsonb")
  private HarvestSnapshot previousValues;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "new_values", nullable = false, columnDefinition = "jsonb")
  private HarvestSnapshot newValues;

  protected HarvestCorrection() {}

  HarvestCorrection(CropMonitoringRecord corrected, HarvestSnapshot previousValues, HarvestSnapshot newValues,
                    String reason, Long correctedByUserId) {
    this.recordId = corrected.getId();
    this.recordVersion = corrected.getVersion();
    this.previousValues = previousValues;
    this.newValues = newValues;
    this.reason = reason;
    this.correctedByUserId = correctedByUserId;
    this.correctedAt = Instant.now();
  }
}
