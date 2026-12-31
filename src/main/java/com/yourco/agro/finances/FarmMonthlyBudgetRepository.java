package com.yourco.agro.finances;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

interface FarmMonthlyBudgetRepository extends JpaRepository<FarmMonthlyBudget, FarmMonthlyBudget.Key> {
  @Query("""
    select new com.yourco.agro.finances.FinanceDtos$Budget(b.amount, b.updatedAt)
    from FarmMonthlyBudget b where b.farmId = :farmId and b.periodStart = :periodStart
    """)
  Optional<FinanceDtos.Budget> findBudget(@Param("farmId") Long farmId, @Param("periodStart") LocalDate periodStart);

  List<FarmMonthlyBudget> findByFarmIdAndPeriodStartBetween(Long farmId, LocalDate from, LocalDate through);

  @Modifying(flushAutomatically = true)
  @Query("""
    update FarmMonthlyBudget b set b.amount = :amount, b.updatedBy = :updatedBy, b.updatedAt = instant
    where b.farmId = :farmId and b.periodStart = :periodStart
    """)
  int updateBudget(@Param("farmId") Long farmId, @Param("periodStart") LocalDate periodStart,
                   @Param("amount") BigDecimal amount, @Param("updatedBy") Long updatedBy);

  // The column default records when the budget was created.
  @Modifying(flushAutomatically = true)
  @Query("""
    insert into FarmMonthlyBudget (farmId, periodStart, amount, updatedBy)
    values (:farmId, :periodStart, :amount, :updatedBy)
    """)
  int insertBudget(@Param("farmId") Long farmId, @Param("periodStart") LocalDate periodStart,
                   @Param("amount") BigDecimal amount, @Param("updatedBy") Long updatedBy);
}
