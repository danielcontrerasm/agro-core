package com.yourco.agro.fertilization;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yourco.agro.auth.FarmAccess;
import com.yourco.agro.fertilization.FertilizationDtos.CoverageGeometry;
import com.yourco.agro.fertilization.FertilizationDtos.CoveragePolygon;
import com.yourco.agro.fertilization.FertilizationDtos.PlanCoverage;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Service
public class FertilizationCoverageService {
  private static final int MAX_RINGS = 16;
  private static final int MAX_VERTICES = 1000;
  private static final BigDecimal MAX_LONGITUDE = BigDecimal.valueOf(180);
  private static final BigDecimal MAX_LATITUDE = BigDecimal.valueOf(90);

  private final FertilizationCoverageRepository coverage;
  private final FarmAccess access;
  private final ObjectMapper json;

  FertilizationCoverageService(FertilizationCoverageRepository coverage, FarmAccess access, ObjectMapper json) {
    this.coverage = coverage;
    this.access = access;
    this.json = json;
  }

  @Transactional(readOnly = true)
  public PlanCoverage getPlanCoverage(long planId, Long taskId) {
    long blockId = coverage.findBlockId(planId)
      .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Plan de fertilización no encontrado"));
    access.require(access.blockFarm(blockId), false);
    if (taskId != null && (taskId <= 0 || !coverage.hasTask(planId, taskId))) {
      throw invalid("La tarea no pertenece a la ocurrencia del plan");
    }
    var result = coverage.calculateCoverage(planId, taskId, blockId);
    return new PlanCoverage(planId, taskId, readGeometry(result.coveredGeoJson()), readGeometry(result.pendingGeoJson()),
      result.coveredHectares(), result.pendingHectares(), result.blockHectares(), result.unmappedApplicationCount(),
      result.usesPreviousOutline());
  }

  CoveragePolygon normalizePolygon(CoveragePolygon polygon) {
    if (polygon == null) {
      return null;
    }
    if (!"Polygon".equals(polygon.type()) || polygon.coordinates() == null || polygon.coordinates().isEmpty()
      || polygon.coordinates().size() > MAX_RINGS) {
      throw invalid("La zona de aplicación debe ser un polígono GeoJSON con hasta 16 anillos");
    }
    int vertices = 0;
    var rings = new ArrayList<List<List<BigDecimal>>>();
    for (var ring : polygon.coordinates()) {
      if (ring == null || ring.size() < 4) {
        throw invalid("Cada anillo de la zona debe tener al menos tres vértices y cerrar en el punto inicial");
      }
      if (ring.size() - 1 > MAX_VERTICES - vertices) {
        throw invalid("La zona de aplicación admite hasta 1000 vértices");
      }
      vertices += ring.size() - 1;
      var positions = ring.stream().map(this::normalizePosition).toList();
      if (!positions.get(0).equals(positions.get(positions.size() - 1))) {
        throw invalid("Cada anillo de la zona debe cerrar en el punto inicial");
      }
      rings.add(positions);
    }
    return new CoveragePolygon(polygon.type(), List.copyOf(rings));
  }

  void validateBlockContainment(long blockId, CoveragePolygon polygon) {
    if (polygon == null) {
      return;
    }
    String geoJson;
    try {
      geoJson = json.writeValueAsString(polygon);
    } catch (JsonProcessingException exception) {
      throw new IllegalStateException("No se pudo serializar la zona de aplicación", exception);
    }
    switch (coverage.validatePolygon(blockId, geoJson)) {
      case INVALID -> throw invalid("La zona de aplicación debe formar un polígono válido sin cruces");
      case OUTSIDE_BLOCK -> throw invalid("La zona de aplicación debe quedar dentro del bloque del plan");
      case VALID -> { }
    }
  }

  private List<BigDecimal> normalizePosition(List<BigDecimal> position) {
    if (position == null || position.size() != 2 || position.get(0) == null || position.get(1) == null
      || position.get(0).abs().compareTo(MAX_LONGITUDE) > 0 || position.get(1).abs().compareTo(MAX_LATITUDE) > 0) {
      throw invalid("Cada vértice debe indicar longitud y latitud válidas en EPSG:4326");
    }
    return List.of(position.get(0).stripTrailingZeros(), position.get(1).stripTrailingZeros());
  }

  private CoverageGeometry readGeometry(String geoJson) {
    if (geoJson == null) {
      return null;
    }
    try {
      return json.readValue(geoJson, CoverageGeometry.class);
    } catch (JsonProcessingException exception) {
      throw new IllegalStateException("No se pudo leer la geometría de cobertura", exception);
    }
  }

  private static ResponseStatusException invalid(String message) {
    return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
  }
}
