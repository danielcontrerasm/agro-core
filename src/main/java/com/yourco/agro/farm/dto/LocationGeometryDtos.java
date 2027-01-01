package com.yourco.agro.farm.dto;

import com.yourco.agro.geo.GeoDtos;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.locationtech.jts.geom.Geometry;

import java.time.Instant;

public final class LocationGeometryDtos {
  private LocationGeometryDtos() {}

  /** revision is the geometryRevision read with the location. */
  public record UpdatePolygon(
    @NotNull @Valid GeoDtos.PolygonDto polygon,
    @NotBlank @Size(max = 2000) String reason,
    @NotNull Long revision) {}

  public record UpdateLine(
    @NotNull @Valid GeoDtos.LineStringDto line,
    @NotBlank @Size(max = 2000) String reason,
    @NotNull Long revision) {}

  public record Shape(Long id, Geometry geom, long geometryRevision) {}

  public record Change(Long id, Geometry previousGeom, Geometry geom, String reason, String changedBy, Instant changedAt) {}
}
