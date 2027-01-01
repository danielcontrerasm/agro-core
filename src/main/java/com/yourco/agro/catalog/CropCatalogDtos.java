package com.yourco.agro.catalog;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

public final class CropCatalogDtos {
  private CropCatalogDtos() {}

  public record Variety(Long id, Long cropId, String code, String name, boolean active, long revision) {}

  public record Crop(Long id, Long farmId, String code, String name, boolean active, long revision, List<Variety> varieties) {}

  public record CreateCrop(
    @NotNull Long farmId,
    @NotBlank @Size(max = 100) String code,
    @NotBlank @Size(max = 150) String name) {}

  public record CreateVariety(
    @NotBlank @Size(max = 100) String code,
    @NotBlank @Size(max = 150) String name) {}

  /** The code identifies saved records, so only the name and the state change. */
  public record UpdateEntry(
    @NotBlank @Size(max = 150) String name,
    @NotNull Boolean active,
    @NotNull Long revision) {}

  /** varietyId is null when the change belongs to the crop. */
  public record Change(Long id, Long varietyId, String previousName, String name, boolean previousActive, boolean active,
                       String changedBy, Instant changedAt) {}

  public record Selection(Long cropId, Long varietyId, String crop, String variety) {}
}
