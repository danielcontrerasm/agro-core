package com.yourco.agro.inspections;

import java.time.Instant;
import java.util.List;

public final class InspectionPhotoDatasetDtos {
  private InspectionPhotoDatasetDtos() {}

  /**
   * A photo from a reviewed visit. CONFIRMED means the agronomist confirmed problemCode in that visit. DISCARDED
   * means the agronomist ruled problemCode out; it is a negative example for that problem, not proof of a healthy
   * plant. Visits are grouped by farm, field, block and row so that evaluation can hold out whole farms.
   * rowId, variety, contentType, sizeBytes, parentInspectionId, severityPercent and severityMethod may be null.
   * Instants are ISO-8601 UTC; severityPercent is the visual severity in percent.
   */
  public record LabeledPhoto(String photoId, String contentUrl, String contentType, Integer sizeBytes,
                             Instant uploadedAt, Long inspectionId, Long parentInspectionId, Long farmId,
                             Long fieldId, Long blockId, Long rowId, String crop, String variety,
                             String problemCode, String problemName, String problemCategory,
                             InspectionDtos.AssessmentStatus assessmentStatus, Instant inspectedAt,
                             Instant reviewedAt, Integer inspectedPlants, Integer affectedPlants,
                             Double severityPercent, String severityMethod) {}

  /** One page in a stable order: visit date, visit and upload. hasMore is true while another page follows. */
  public record LabeledPhotoPage(List<LabeledPhoto> photos, int page, int size, boolean hasMore) {}
}
