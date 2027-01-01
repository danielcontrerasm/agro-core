package com.yourco.agro.finances;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class FinanceDtos {
  private FinanceDtos() {}

  public enum EntryType { EXPENSE, INCOME }

  public enum Category {
    FERTILIZERS(EntryType.EXPENSE), PHYTOSANITARY(EntryType.EXPENSE), LABOR(EntryType.EXPENSE),
    IRRIGATION_ENERGY(EntryType.EXPENSE), MAINTENANCE(EntryType.EXPENSE), OTHER_EXPENSE(EntryType.EXPENSE),
    CROP_SALE(EntryType.INCOME), OTHER_INCOME(EntryType.INCOME);

    private final EntryType entryType;
    Category(EntryType entryType) { this.entryType = entryType; }
    public boolean allows(EntryType type) { return entryType == type; }
  }

  public record EntryData(@NotNull LocalDate entryDate, @NotNull EntryType type, @NotNull Category category,
                          @NotNull @Positive @Digits(integer = 12, fraction = 2) BigDecimal amount,
                          @NotBlank @Size(max = 300) String description, @Positive Long fieldId,
                          @Positive Long blockId) {}

  public record CreateEntry(@NotNull @Positive Long farmId, @NotNull UUID operationId,
                            @NotNull @Valid EntryData entry) {}

  public record UpdateEntry(@NotNull @Positive Long farmId, @NotNull @PositiveOrZero Long version,
                            @NotNull @Valid EntryData entry,
                            @Schema(description = "Motivo de la corrección. Si falta, la corrección se guarda sin motivo", nullable = true)
                            @Size(max = 1000) String reason) {}

  public record SaveBudget(@NotNull @Positive Long farmId, @NotBlank String month,
                           @NotNull @PositiveOrZero @Digits(integer = 12, fraction = 2) BigDecimal amount) {}

  public record Entry(long id, long farmId, LocalDate entryDate, EntryType type, Category category,
                      BigDecimal amount, String description, Long fieldId, String fieldName, Long blockId,
                      String blockCode, long version, String sourceType, Long sourceId) {}

  public record Correction(long id, Instant correctedAt, long correctedByUserId, String correctedByName,
                           @Schema(description = "Nulo si el cliente no lo envió", nullable = true) String reason,
                           FinancialEntrySnapshot before, FinancialEntrySnapshot after) {}

  public record Budget(BigDecimal amount, Instant updatedAt) {}

  public record Totals(BigDecimal expenses, BigDecimal income, BigDecimal margin, int entryCount) {}

  public record CategoryTotal(Category category, BigDecimal amount) {}

  public record BlockMargin(long blockId, String blockCode, String fieldName, BigDecimal expenses,
                            BigDecimal income, BigDecimal margin) {}

  public record Month(long farmId, String month, String currency, Totals totals, Budget budget,
                      List<CategoryTotal> expensesByCategory, List<BlockMargin> blockMargins, List<Entry> entries) {}

  /** A whole calendar month. The budget covers the farm, so it is null when the report is limited to a location. */
  public record MonthBalance(String month, BigDecimal expenses, BigDecimal income, BigDecimal margin, BigDecimal budget) {}

  /** Unassigned totals belong to entries without a block. Months are complete even if the period starts or ends inside one. */
  public record PeriodReport(long farmId, LocalDate from, LocalDate until, String currency, Totals totals,
                             Totals previousTotals, Totals unassignedTotals, List<CategoryTotal> expensesByCategory,
                             List<BlockMargin> blockMargins, List<MonthBalance> months) {}
}
