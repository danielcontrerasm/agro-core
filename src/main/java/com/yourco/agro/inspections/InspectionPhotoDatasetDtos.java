package com.yourco.agro.inspections;

import java.time.Instant;
import java.util.List;

public final class InspectionPhotoDatasetDtos {
  private InspectionPhotoDatasetDtos() {}

  /** CYCLE: the crop cycle growing on the visit's block or row that day. BLOCK: the block's current crop. */
  public enum CropSource { CYCLE, BLOCK }

  /**
   * A photo the reviewer could see, from a visit that was confirmed or discarded. CONFIRMED means the agronomist
   * confirmed problemCode in that visit. DISCARDED means the agronomist ruled problemCode out; it is a negative
   * example for that problem, not proof of a healthy plant. Visits carry farm, field, block and row so that
   * evaluation can hold out whole farms. rowId, variety, contentType, sizeBytes, parentInspectionId,
   * severityPercent and severityMethod may be null. Instants are ISO-8601 UTC; severityPercent is the visual
   * severity in percent.
   */
  public record LabeledPhoto(String photoId, String contentUrl, String contentType, Integer sizeBytes,
                             Instant uploadedAt, Long inspectionId, Long parentInspectionId, Long farmId,
                             Long fieldId, Long blockId, Long rowId, String crop, String variety,
                             CropSource cropSource, String problemCode, String problemName, String problemCategory,
                             InspectionDtos.AssessmentStatus assessmentStatus, Instant inspectedAt,
                             Instant reviewedAt, Integer inspectedPlants, Integer affectedPlants,
                             Double severityPercent, String severityMethod) {}

  /**
   * Photos in review order. Pass nextCursor back as cursor to continue; it is null when no photo follows yet,
   * and the last cursor of a pass can be kept to fetch later reviews and re-reviews. A re-reviewed photo comes
   * again with its new assessment. Photos of a visit canceled after its review only drop out: a pass without
   * cursor rebuilds the full collection.
   */
  public record LabeledPhotoPage(List<LabeledPhoto> photos, String nextCursor) {}
}
