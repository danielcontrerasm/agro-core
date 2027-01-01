package com.yourco.agro.analytics;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class InputReportDtos {
  private InputReportDtos() {}

  /** Fertilizer applied in the period, by product and unit. The unit is kg or L, or null for plans without a dose unit. */
  public record NutritionReport(long farmId, LocalDate from, LocalDate until, LocalDate previousFrom, LocalDate previousUntil,
                                List<ProductUse> products, List<BlockUse> blocks) {}

  public record ProductUse(String product, String unit, Use current, Use previous) {}

  public record BlockUse(Long blockId, String blockCode, String fieldName, String product, String unit, Use use) {}

  public record Use(long applications, BigDecimal quantity) {}

  /** Movements of the period and the stock of today for every product of the farm. */
  public record InventoryReport(long farmId, LocalDate from, LocalDate until, LocalDate previousFrom, LocalDate previousUntil,
                                List<ProductFlow> products) {}

  /** Quantities are in the unit of the product. The available stock leaves out the expired lots. */
  public record ProductFlow(long productId, String code, String name, String category, String unit,
                            BigDecimal entries, BigDecimal exits, BigDecimal previousEntries, BigDecimal previousExits,
                            BigDecimal available, BigDecimal minimum, boolean lowStock) {}
}
