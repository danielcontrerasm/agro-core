package com.yourco.agro.inspections;

import com.yourco.agro.auth.FarmAccess;
import com.yourco.agro.inventory.InventoryService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;

import static com.yourco.agro.inspections.TreatmentFollowupDtos.*;

@Service
public class TreatmentFollowupService {
  private final InspectionTreatmentFollowupRepository followups;
  private final FarmAccess access;
  private final InspectionService inspections;
  private final InventoryService inventory;

  public TreatmentFollowupService(InspectionTreatmentFollowupRepository followups, FarmAccess access,
                                  InspectionService inspections, InventoryService inventory) {
    this.followups = followups;
    this.access = access;
    this.inspections = inspections;
    this.inventory = inventory;
  }

  @Transactional(readOnly = true)
  public List<Followup> list(long inspectionId) {
    inspections.get(inspectionId);
    return followups.findViews(inspectionId).stream()
      .map(InspectionTreatmentFollowupRepository.FollowupView::toFollowup).toList();
  }

  @Transactional
  public Followup authorize(long inspectionId, Authorize request) {
    var inspection = inspections.writable(inspectionId);
    access.requireAgronomic(inspection.farmId());
    String description = request.description().strip();
    String product = optionalText(request.product());
    Long requestedProductId = request.inventoryProductId();
    long author = access.userId();
    if (request.requestId() != null) {
      var existing = followups.findRequest(inspectionId, request.requestId());
      if (existing.isPresent()) {
        var previous = existing.get();
        boolean sameProduct = requestedProductId == null ? Objects.equals(product, previous.product())
          : requestedProductId.equals(previous.inventoryProductId());
        if (author == previous.authorizedByUserId() && description.equals(previous.description()) && sameProduct) return previous;
        throw conflict("El identificador de solicitud ya corresponde a otra autorización");
      }
    }
    var inventoryProduct = inventory.findApplicationProduct(inspection.farmId(), requestedProductId,
      requestedProductId == null ? product : null, null);
    Long inventoryProductId = inventoryProduct == null ? null : inventoryProduct.id();
    if (requestedProductId != null) product = inventoryProduct.name();
    var followup = new InspectionTreatmentFollowup();
    followup.setInspectionId(inspectionId);
    followup.setRequestId(request.requestId());
    followup.setDescription(description);
    followup.setProduct(product);
    followup.setAuthorizedByUserId(author);
    followup.setAuthorizedAt(Instant.now());
    followup.setInventoryProductId(inventoryProductId);
    long id = followups.saveAndFlush(followup).getId();
    return get(inspectionId, id);
  }

  @Transactional
  public Followup execute(long inspectionId, long id, Execute request) {
    var inspection = inspections.lockedInspection(inspectionId);
    var followup = get(inspectionId, id);
    var application = new InspectionDtos.TreatmentRequest(request.occurredAt(), followup.description(), null,
      request.quantity(), request.unit(), request.inventoryLotId(), request.operationId());
    if (optionalText(request.productLot()) == null && inspections.replayedTreatment(inspectionId, application, id) != null) {
      return followup;
    }
    inspections.requireWritable(inspection);
    requireTransition(followup, request.version(), Status.AUTHORIZED);
    if (request.occurredAt().isBefore(followup.authorizedAt().truncatedTo(ChronoUnit.MINUTES))) {
      throw badRequest("La ejecución no puede ser anterior a la autorización");
    }
    if (optionalText(request.productLot()) != null) throw badRequest("Selecciona el lote del producto en el inventario");
    if (followup.product() != null && request.inventoryLotId() == null) throw badRequest("Selecciona el lote del producto autorizado");
    if (followup.product() == null && request.inventoryLotId() != null) throw badRequest("El lote debe corresponder a un producto autorizado");
    Long productId = followup.inventoryProductId();
    if (followup.product() != null && productId == null) {
      var inventoryProduct = inventory.findApplicationProduct(inspection.farmId(), null, followup.product(), null);
      if (inventoryProduct == null) throw conflict("No se encontró en inventario el producto autorizado.");
      productId = inventoryProduct.id();
    }
    var treatment = inspections.createTreatment(inspection, application, id, productId);
    followups.recordExecution(id, treatment.id(), treatment.inventoryLotCode(), productId);
    return get(inspectionId, id);
  }

  @Transactional
  public Followup verify(long inspectionId, long id, Verify request) {
    var inspection = inspections.writable(inspectionId);
    access.requireAgronomic(inspection.farmId());
    var followup = get(inspectionId, id);
    requireTransition(followup, request.version(), Status.EXECUTED);
    if (request.verifiedAt().isBefore(followup.executedAt().truncatedTo(ChronoUnit.MINUTES))) {
      throw badRequest("La verificación no puede ser anterior a la ejecución");
    }
    followups.recordVerification(id, access.userId(), request.verifiedAt(), request.outcome().name(),
      request.notes().strip());
    return get(inspectionId, id);
  }

  private Followup get(long inspectionId, long id) {
    return followups.findFollowup(inspectionId, id)
      .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Seguimiento de tratamiento no encontrado"));
  }

  private void requireTransition(Followup followup, long version, Status expected) {
    if (followup.version() != version) throw conflict("El tratamiento cambió; actualiza su seguimiento");
    if (followup.status() != expected) throw conflict("El estado del tratamiento no permite esta acción");
  }

  private static String optionalText(String value) {
    return value == null || value.isBlank() ? null : value.strip();
  }

  private static ResponseStatusException badRequest(String message) {
    return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
  }

  private static ResponseStatusException conflict(String message) {
    return new ResponseStatusException(HttpStatus.CONFLICT, message);
  }
}
