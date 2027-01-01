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
  // About 17 centimeters. Two outlines rounded to six decimals can be up to 1.42e-6 degrees apart on the same border.
  private static final double BORDER_TOLERANCE_DEGREES = 1.5e-6;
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

  /** The new outline of a parent leaves out a larger part of the shape than the previous one. */
  static boolean leavesOutMore(Geometry outline, Geometry previousOutline, Geometry shape) {
    return !isInside(shape, outline) && grows(measureOutside(shape, outline), measureOutside(shape, previousOutline));
  }

  /** The new shape leaves a larger part outside its parent than the previous one. */
  static boolean isFurtherOutside(Geometry shape, Geometry previousShape, Geometry parent) {
    return !isInside(shape, parent) && grows(measureOutside(shape, parent), measureOutside(previousShape, parent));
  }

  static boolean overlapsMore(Geometry shape, Geometry previousShape, Geometry neighbor) {
    return overlaps(shape, neighbor) && grows(measureOverlap(shape, neighbor), measureOverlap(previousShape, neighbor));
  }

  private static double measureOutside(Geometry shape, Geometry parent) {
    var outside = repair(shape).difference(repair(parent).buffer(BORDER_TOLERANCE_DEGREES));
    return shape.getDimension() == 1 ? outside.getLength() : outside.getArea();
  }

  private static double measureOverlap(Geometry shape, Geometry neighbor) {
    return repair(shape).buffer(-BORDER_TOLERANCE_DEGREES).intersection(repair(neighbor)).getArea();
  }

  // The same part measured over two outlines can differ in its last decimals.
  private static boolean grows(double measure, double previousMeasure) {
    return measure > previousMeasure * 1.000001;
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
