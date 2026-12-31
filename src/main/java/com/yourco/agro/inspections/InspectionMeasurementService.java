package com.yourco.agro.inspections;

import com.yourco.agro.auth.FarmAccess;
import com.yourco.agro.inspections.InspectionMeasurementDtos.Measurement;
import com.yourco.agro.inspections.InspectionMeasurementDtos.RecordMeasurement;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class InspectionMeasurementService {
  private final InspectionMeasurementRepository measurements;
  private final PhytosanitaryInspectionRepository visits;
  private final InspectionService inspections;
  private final FarmAccess access;

  InspectionMeasurementService(InspectionMeasurementRepository measurements, PhytosanitaryInspectionRepository visits,
                               InspectionService inspections, FarmAccess access) {
    this.measurements = measurements;
    this.visits = visits;
    this.inspections = inspections;
    this.access = access;
  }

  @Transactional(readOnly = true)
  public List<Measurement> list(long inspectionId) {
    inspections.get(inspectionId);
    return findAll(inspectionId);
  }

  @Transactional(readOnly = true)
  public Measurement get(long inspectionId, long measurementId) {
    return list(inspectionId).stream().filter(item -> item.id() == measurementId).findFirst()
      .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Medición no encontrada"));
  }

  @Transactional
  public Measurement record(long inspectionId, RecordMeasurement request) {
    var inspection = inspections.lockedInspection(inspectionId);
    long userId = access.userId();
    String method = request.method().strip();
    var previous = findAll(inspectionId).stream()
      .filter(item -> item.unit() == request.unit() && item.method().equals(method)).findFirst();
    if (previous.isPresent()) {
      var saved = previous.get();
      // A repeated submission returns the measurement it already created.
      if (saved.createdByUserId() == userId && sameAmount(saved.observedAmount(), request.observedAmount())
        && sameAmount(saved.evaluatedAmount(), request.evaluatedAmount())
        && Objects.equals(saved.pendingTraps(), request.pendingTraps())) {
        return saved;
      }
      throw new ResponseStatusException(HttpStatus.CONFLICT, "La visita ya tiene una medición con esa unidad y ese método");
    }
    inspections.requireWritable(inspection);
    switch (request.unit()) {
      case LEAVES -> {
        requireWholeAmounts(request);
        requireProportion(request);
      }
      case TRAPS -> {
        requireWholeAmounts(request);
        requireTrapReview(request);
      }
      case AREA -> {
        requireProportion(request);
        requireInspectedArea(inspection, request);
      }
    }
    long id = measurements.saveAndFlush(new InspectionMeasurement(inspectionId, request, method, userId)).getId();
    return get(inspectionId, id);
  }

  private List<Measurement> findAll(long inspectionId) {
    return measurements.findViews(inspectionId).stream()
      .map(InspectionMeasurementRepository.MeasurementView::toMeasurement).toList();
  }

  private static void requireProportion(RecordMeasurement request) {
    if (request.pendingTraps() != null) {
      throw invalid("Las trampas sin revisión solo se registran en mediciones de trampas");
    }
    if (request.observedAmount() == null) {
      throw invalid("Indica la cantidad afectada");
    }
    if (request.evaluatedAmount() != null && request.observedAmount().compareTo(request.evaluatedAmount()) > 0) {
      throw invalid("La cantidad afectada no puede superar la evaluada");
    }
  }

  private static void requireTrapReview(RecordMeasurement request) {
    if (request.evaluatedAmount() != null && request.observedAmount() == null) {
      throw invalid("Indica las capturas de las trampas revisadas, incluso si son cero");
    }
    if (request.observedAmount() == null && request.pendingTraps() == null) {
      throw invalid("Indica las capturas o las trampas sin revisión");
    }
  }

  private void requireInspectedArea(InspectionDtos.Inspection inspection, RecordMeasurement request) {
    if (inspection.affectedAreaHa() != null
      && measurableArea(inspection.affectedAreaHa()).compareTo(request.observedAmount()) != 0) {
      throw invalid("El área afectada debe coincidir con la registrada en la inspección");
    }
    var blockArea = visits.findBlockAreaHa(inspection.blockId()).orElse(null);
    var area = request.evaluatedAmount() == null ? request.observedAmount() : request.evaluatedAmount();
    if (blockArea != null && area.compareTo(measurableArea(blockArea)) > 0) {
      throw invalid("El área evaluada no puede superar el área del bloque");
    }
  }

  // Inspections and blocks store the area as DOUBLE PRECISION, and a measurement admits six decimals.
  private static BigDecimal measurableArea(double areaHa) {
    return BigDecimal.valueOf(areaHa).setScale(6, RoundingMode.HALF_UP);
  }

  private static void requireWholeAmounts(RecordMeasurement request) {
    if (hasFraction(request.observedAmount()) || hasFraction(request.evaluatedAmount())) {
      throw invalid("Las hojas, las capturas y las trampas se registran en números enteros");
    }
  }

  private static boolean hasFraction(BigDecimal amount) {
    return amount != null && amount.stripTrailingZeros().scale() > 0;
  }

  private static boolean sameAmount(BigDecimal saved, BigDecimal requested) {
    return saved == null ? requested == null : requested != null && saved.compareTo(requested) == 0;
  }

  private static ResponseStatusException invalid(String message) {
    return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
  }
}
