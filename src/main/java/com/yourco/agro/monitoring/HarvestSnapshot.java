package com.yourco.agro.monitoring;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.Instant;
import java.time.LocalDate;

/** The values of a harvest at one version. Stored as JSON, so fields may be added but not renamed. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record HarvestSnapshot(
  Long fieldId, Long blockId, Long rowId, Long cropCycleId,
  @JsonFormat(shape = JsonFormat.Shape.STRING) Instant recordedAt,
  @JsonFormat(shape = JsonFormat.Shape.STRING) LocalDate actualHarvestDate,
  @JsonFormat(shape = JsonFormat.Shape.STRING) LocalDate expectedHarvestDate,
  @JsonFormat(shape = JsonFormat.Shape.STRING) LocalDate plantingDate,
  String growthStage, String crop, String variety,
  Double harvestedAreaHa, Double estimatedYield, Double harvestedQuantity, String yieldUnit, String qualityGrade,
  Double rejectedQuantity, String rejectedReason, String notes
) {
  static HarvestSnapshot of(CropMonitoringRecord record) {
    return new HarvestSnapshot(record.getFieldId(), record.getBlockId(), record.getRowId(), record.getCropCycleId(),
      record.getRecordedAt(), record.getActualHarvestDate(), record.getExpectedHarvestDate(), record.getPlantingDate(),
      record.getGrowthStage(), record.getCrop(), record.getVariety(), record.getHarvestedAreaHa(),
      record.getEstimatedYield(), record.getHarvestedQuantity(), record.getYieldUnit(), record.getQualityGrade(),
      record.getRejectedQuantity(), record.getRejectedReason(), record.getNotes());
  }
}
