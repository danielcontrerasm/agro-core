package com.yourco.agro.finances;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;
import java.time.LocalDate;

/** The values of an expense or income at one version. Stored as JSON, so fields may be added but not renamed. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record FinancialEntrySnapshot(
  @JsonFormat(shape = JsonFormat.Shape.STRING) LocalDate entryDate, FinanceDtos.EntryType type, FinanceDtos.Category category,
  BigDecimal amount, String description, Long fieldId, String fieldName, Long blockId, String blockCode
) {
  static FinancialEntrySnapshot of(FinanceDtos.Entry entry) {
    return new FinancialEntrySnapshot(entry.entryDate(), entry.type(), entry.category(), entry.amount(), entry.description(),
      entry.fieldId(), entry.fieldName(), entry.blockId(), entry.blockCode());
  }

  FinancialEntrySnapshot withAmount(BigDecimal otherAmount) {
    return new FinancialEntrySnapshot(entryDate, type, category, otherAmount, description, fieldId, fieldName, blockId, blockCode);
  }
}
