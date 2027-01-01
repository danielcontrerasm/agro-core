package com.yourco.agro.analytics;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class BlockSheetDtos {
  private BlockSheetDtos() {}

  /** The current state of a block. The soil analysis is the latest one, or null without samples. */
  public record BlockSheet(long farmId, BlockProfile block, String healthStatus, List<SectorMoisture> irrigationSectors,
                           List<Cycle> cycles, SoilSample soilAnalysis) {}

  /** The estimate of plants adds the rows and is null when none has it. The area is in hectares. */
  public record BlockProfile(Long blockId, String blockCode, String fieldName, String crop, String variety, Double areaHa,
                             Long rows, Long plantsEstimated) {}

  /** The newest cycle goes first. The row is null when the cycle covers the whole block. */
  public record Cycle(Long id, String code, String crop, String variety, String status, String currentStage, String rowCode,
                      LocalDate plannedPlantingFrom, LocalDate plannedPlantingTo, LocalDate plantedOn,
                      LocalDate expectedHarvestOn, LocalDate closedOn) {}

  public record SectorMoisture(long id, String name, String condition, Moisture latest) {}

  public record Moisture(BigDecimal value, String unit, Instant recordedAt) {}

  public record SoilSample(long id, LocalDate sampledOn, String laboratory, String reference, BigDecimal depthCm,
                           List<SoilResult> results, List<SoilInterpretation> interpretations) {}

  public record SoilResult(String nutrient, BigDecimal value, String unit, String method) {}

  public record SoilInterpretation(String nutrient, String status, String label) {}
}
