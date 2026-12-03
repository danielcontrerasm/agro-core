package com.yourco.agro.inspections;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class InspectionFocusDtos {
  private InspectionFocusDtos() {}

  @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
  @JsonSubTypes({
    @JsonSubTypes.Type(value = FocusPoint.class, name = "Point"),
    @JsonSubTypes.Type(value = FocusPolygon.class, name = "Polygon")
  })
  @Schema(description = "Geometría GeoJSON 2D EPSG:4326, en orden longitud, latitud.",
    oneOf = {FocusPoint.class, FocusPolygon.class}, discriminatorProperty = "type")
  public sealed interface FocusGeometry permits FocusPoint, FocusPolygon {
    @JsonSetter("crs")
    default void rejectCustomCrs(Object crs) {
      if (crs != null) {
        throw new IllegalArgumentException("El foco debe usar GeoJSON en EPSG:4326 sin un CRS alternativo");
      }
    }
  }

  public record FocusPoint(@NotNull @Size(min = 2, max = 2) List<Double> coordinates) implements FocusGeometry {}

  public record FocusPolygon(@NotNull @Size(min = 1, max = 16)
    List<List<List<Double>>> coordinates) implements FocusGeometry {}

  public record RecordRevision(@NotNull @Valid FocusGeometry geometry,
    @NotBlank @Size(max = 250) String captureMethod,
    @Schema(description = "Precisión opcional de la captura en metros")
    @Positive @Digits(integer = 8, fraction = 3) BigDecimal accuracyMeters,
    @Schema(description = "Última versión consultada del foco, cero para la primera delimitación")
    @NotNull @Min(0) Long version, @NotNull UUID requestId) {}

  public record FocusRevision(long id, long focusId, long inspectionId, long blockId, Long rowId,
    String problemCode, long version, FocusGeometry geometry, String captureMethod, BigDecimal accuracyMeters,
    Instant recordedAt, long recordedByUserId, String recordedByName) {}

  public record FocusHistory(long focusId, List<FocusRevision> revisions) {}

  public record FocusEvolution(long focusId, List<EvolutionVisit> visits) {}

  public record EvolutionVisit(long inspectionId, Long parentInspectionId, Instant inspectedAt,
    int inspectedPlants, int affectedPlants, double incidencePercent, double severityPercent, String severityMethod,
    @Schema(description = "Superficie afectada en hectáreas. Null indica que la visita histórica carece de medición.")
    Double affectedAreaHa, InspectionDtos.AssessmentStatus assessmentStatus, boolean resolved, Instant canceledAt,
    List<EvolutionSample> samples, List<EvolutionTreatment> treatments) {}

  public record EvolutionSample(long id, String reference, String matrix, Instant collectedAt) {}

  public record EvolutionTreatment(long id, Instant occurredAt, String description, String product) {}
}
