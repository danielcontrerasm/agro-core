package com.yourco.agro.farm.service;

import com.yourco.agro.geo.GeoDtos;
import com.yourco.agro.geo.GeoMapper;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.LineString;
import org.locationtech.jts.geom.Polygon;
import org.locationtech.jts.geom.util.GeometryFixer;

import java.util.List;

/** Reads the shape of a field, block or row and compares it with its parent and neighbors. */
final class LocationGeometry {
  // About two centimeters, like the inspection focuses. Shared borders rarely match to the last decimal.
  private static final double BORDER_TOLERANCE_DEGREES = 2e-7;
  private static final GeoMapper MAPPER = new GeoMapper();

  private LocationGeometry() {}

  static Polygon toPolygon(GeoDtos.PolygonDto request) {
    if (request.coordinates == null || request.coordinates.size() != 1) {
      throw LocationRejectedException.invalid("El polígono debe tener un solo contorno exterior.");
    }
    requirePoints(request.coordinates.get(0), 3);
    var polygon = MAPPER.toPolygon(request);
    if (!polygon.isValid()) {
      throw LocationRejectedException.invalid("El contorno del polígono se cruza o no encierra un área.");
    }
    return polygon;
  }

  static LineString toLine(GeoDtos.LineStringDto request) {
    requirePoints(request.coordinates, 2);
    var line = MAPPER.toLineString(request);
    if (!line.isValid()) {
      throw LocationRejectedException.invalid("La línea del surco debe unir al menos dos puntos distintos.");
    }
    return line;
  }

  static boolean isInside(Geometry shape, Geometry parent) {
    return repair(parent).buffer(BORDER_TOLERANCE_DEGREES).covers(repair(shape));
  }

  static boolean overlaps(Geometry shape, Geometry neighbor) {
    return repair(shape).buffer(-BORDER_TOLERANCE_DEGREES).intersects(repair(neighbor));
  }

  // Shapes saved before these rules can cross themselves.
  private static Geometry repair(Geometry shape) {
    return shape.isValid() ? shape : GeometryFixer.fix(shape);
  }

  private static void requirePoints(List<List<Double>> points, int minimum) {
    if (points == null || points.size() < minimum) {
      throw LocationRejectedException.invalid("Las coordenadas deben incluir al menos " + minimum + " puntos.");
    }
    for (var point : points) {
      if (point == null || point.size() < 2 || !isWithin(point.get(0), 180) || !isWithin(point.get(1), 90)) {
        throw LocationRejectedException.invalid("Cada punto debe indicar una longitud entre -180 y 180 y una latitud entre -90 y 90.");
      }
    }
  }

  private static boolean isWithin(Double degrees, double limit) {
    return degrees != null && Math.abs(degrees) <= limit;
  }
}
