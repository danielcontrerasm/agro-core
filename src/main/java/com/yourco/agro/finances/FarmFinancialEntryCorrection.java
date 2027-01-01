package com.yourco.agro.finances;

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
@Table(name = "farm_financial_entry_correction")
public class FarmFinancialEntryCorrection {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(name = "entry_id", nullable = false)
  private Long entryId;

  @Column(name = "entry_version", nullable = false)
  private Long entryVersion;

  @Column(name = "reason", length = 1000)
  private String reason;

  @Column(name = "corrected_by", nullable = false)
  private Long correctedBy;

  @Column(name = "corrected_at", nullable = false)
  private Instant correctedAt;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "previous_values", nullable = false, columnDefinition = "jsonb")
  private FinancialEntrySnapshot previousValues;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "new_values", nullable = false, columnDefinition = "jsonb")
  private FinancialEntrySnapshot newValues;

  protected FarmFinancialEntryCorrection() {}

  FarmFinancialEntryCorrection(FinanceDtos.Entry corrected, FinancialEntrySnapshot previousValues,
                               FinancialEntrySnapshot newValues, String reason, Long correctedBy) {
    this.entryId = corrected.id();
    this.entryVersion = corrected.version();
    this.previousValues = previousValues;
    this.newValues = newValues;
    this.reason = reason;
    this.correctedBy = correctedBy;
    this.correctedAt = Instant.now();
  }
}
