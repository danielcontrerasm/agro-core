package com.yourco.agro.finances;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

interface FarmFinancialEntryCorrectionRepository extends Repository<FarmFinancialEntryCorrection, Long> {
  FarmFinancialEntryCorrection save(FarmFinancialEntryCorrection correction);

  @Query("""
    select new com.yourco.agro.finances.FinanceDtos$Correction(
      c.id, c.correctedAt, c.correctedBy, u.name, c.reason, c.previousValues, c.newValues)
    from FarmFinancialEntryCorrection c join AppUser u on u.id = c.correctedBy
    where c.entryId = :entryId order by c.entryVersion desc
    """)
  List<FinanceDtos.Correction> findByEntry(@Param("entryId") Long entryId);

  // Fertilization keeps the corrections of its applications, including the cost that each one changed.
  @Query("""
    select new com.yourco.agro.finances.FarmFinancialEntryCorrectionRepository$ApplicationCostChange(
      c.id, c.correctedAt, c.correctedBy, u.name, c.reason, c.previousCostCop, c.costCop)
    from FertilizationApplicationCorrection c join AppUser u on u.id = c.correctedBy
    where c.applicationId = :applicationId and c.previousCostCop <> c.costCop order by c.id desc
    """)
  List<ApplicationCostChange> findByFertilizationApplication(@Param("applicationId") Long applicationId);

  record ApplicationCostChange(Long id, Instant correctedAt, Long correctedByUserId, String correctedByName, String reason,
                               BigDecimal previousAmount, BigDecimal amount) {
    FinanceDtos.Correction toCorrection(FinancialEntrySnapshot entry) {
      return new FinanceDtos.Correction(id, correctedAt, correctedByUserId, correctedByName, reason,
        entry.withAmount(previousAmount), entry.withAmount(amount));
    }
  }
}
