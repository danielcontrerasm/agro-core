package com.yourco.agro.inspections;

import com.yourco.agro.auth.FarmAccess;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

import static com.yourco.agro.inspections.InspectionFocusDtos.*;

@Service
public class InspectionFocusService {
  private final InspectionService inspections;
  private final InspectionFocusRepository focuses;
  private final FarmAccess access;

  InspectionFocusService(InspectionService inspections, InspectionFocusRepository focuses, FarmAccess access) {
    this.inspections = inspections;
    this.focuses = focuses;
    this.access = access;
  }

  @Transactional(readOnly = true)
  public FocusHistory getHistory(long inspectionId) {
    inspections.get(inspectionId);
    long focusId = focuses.findFocusId(inspectionId);
    return new FocusHistory(focusId, focuses.findHistory(focusId));
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public FocusEvolution getEvolution(long inspectionId) {
    var inspection = inspections.get(inspectionId);
    long focusId = focuses.findFocusId(inspectionId);
    return new FocusEvolution(focusId, focuses.findEvolutionVisits(focusId, inspection.blockId()));
  }

  @Transactional(readOnly = true)
  public FocusRevision getRevision(long inspectionId, long revisionId) {
    inspections.get(inspectionId);
    return focuses.findRevision(focuses.findFocusId(inspectionId), revisionId)
      .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Delimitación no encontrada"));
  }

  @Transactional(readOnly = true)
  public List<FocusRevision> listLatest(long farmId) {
    access.require(farmId, false);
    return focuses.findLatestForFarm(farmId);
  }

  @Transactional
  public FocusRevision recordRevision(long inspectionId, RecordRevision request) {
    var inspection = inspections.lockedInspection(inspectionId);
    long focusId = focuses.findFocusId(inspectionId);
    // Sibling visits share the same revision sequence, including the first delineation.
    if (focusId != inspectionId) {
      focuses.lockFocus(focusId);
    }
    validateGeometry(request.geometry());
    String geometryJson = focuses.writeGeometry(request.geometry());
    long userId = access.userId();
    var previous = focuses.findPrevious(focusId, request, geometryJson);
    if (previous.isPresent()) {
      var submission = previous.get();
      var saved = submission.revision();
      if (submission.sameGeometry() && saved.inspectionId() == inspectionId && saved.recordedByUserId() == userId
        && saved.version() - 1 == request.version() && saved.captureMethod().equals(request.captureMethod().strip())
        && sameAccuracy(saved.accuracyMeters(), request.accuracyMeters())) {
        return saved;
      }
      throw new ResponseStatusException(HttpStatus.CONFLICT, "El identificador de solicitud corresponde a otra delimitación");
    }

    inspections.requireWritable(inspection);
    if (focuses.latestVersion(focusId) != request.version()) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, "El foco cambió. Actualiza su historial antes de guardar");
    }
    switch (focuses.checkLocation(inspectionId, geometryJson)) {
      case INVALID -> throw invalid("La geometría del foco debe ser válida y sin cruces");
      case OUTSIDE_BLOCK -> throw invalid("El foco debe quedar dentro del bloque de la inspección");
      case OUTSIDE_ROW -> throw invalid("El punto debe estar sobre el surco o el polígono debe intersectarlo");
      case ACCEPTED -> { }
    }
    return focuses.append(focusId, inspectionId, userId, request, geometryJson);
  }

  private boolean sameAccuracy(BigDecimal saved, BigDecimal requested) {
    return saved == null ? requested == null : requested != null && saved.compareTo(requested) == 0;
  }

  private void validateGeometry(FocusGeometry geometry) {
    if (geometry instanceof FocusPoint point) {
      validatePosition(point.coordinates());
      return;
    }
    if (!(geometry instanceof FocusPolygon polygon) || polygon.coordinates() == null
      || polygon.coordinates().isEmpty() || polygon.coordinates().size() > 16) {
      throw invalid("El foco debe ser un punto o un polígono GeoJSON con hasta 16 anillos");
    }
    int vertices = 0;
    for (var ring : polygon.coordinates()) {
      if (ring == null || ring.size() < 4 || !Objects.equals(ring.get(0), ring.get(ring.size() - 1))) {
        throw invalid("Cada anillo debe tener al menos tres vértices y cerrar en el punto inicial");
      }
      if (ring.size() - 1 > 1000 - vertices) {
        throw invalid("El foco admite hasta 1000 vértices");
      }
      vertices += ring.size() - 1;
      ring.forEach(this::validatePosition);
    }
  }

  private void validatePosition(List<Double> position) {
    if (position == null || position.size() != 2 || position.get(0) == null || position.get(1) == null
      || !Double.isFinite(position.get(0)) || !Double.isFinite(position.get(1))
      || Math.abs(position.get(0)) > 180 || Math.abs(position.get(1)) > 90) {
      throw invalid("Cada posición debe indicar longitud y latitud válidas en EPSG:4326");
    }
  }

  private static ResponseStatusException invalid(String message) {
    return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
  }
}
