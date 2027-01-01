package com.yourco.agro.inventory;

import com.yourco.agro.auth.FarmAccess;
import com.yourco.agro.farm.FarmBusinessDate;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

import static com.yourco.agro.inventory.InventoryDtos.*;

@Service
public class InventoryService {
  private static final int MOVEMENT_PAGE_SIZE = 50;
  private static final int EXPIRY_NOTICE_DAYS = 30;
  private static final BigDecimal BALANCE_LIMIT = new BigDecimal("10000000000000");
  private static final BigDecimal COST_LIMIT = new BigDecimal("1000000000000");

  private final FarmAccess access;
  private final InventoryProductRepository products;
  private final InventoryLotRepository lots;
  private final InventoryMovementRepository movements;

  public InventoryService(FarmAccess access, InventoryProductRepository products, InventoryLotRepository lots,
                          InventoryMovementRepository movements) {
    this.access = access;
    this.products = products;
    this.lots = lots;
    this.movements = movements;
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Overview overview(long farmId) {
    access.require(farmId, false);
    boolean viewCosts = access.canManage(farmId);
    LocalDate today = FarmBusinessDate.today();
    var productStock = productStock(farmId);
    var farmLots = lots.findLots(farmId).stream().map(lot -> lot(lot, today, viewCosts)).toList();
    return new Overview(productStock, farmLots, movementPage(farmId, null, viewCosts));
  }

  /** Every product of the farm with its stock of today. */
  @Transactional(readOnly = true)
  public List<Product> productStock(long farmId) {
    access.require(farmId, false);
    return products.findProductStock(farmId, FarmBusinessDate.today()).stream().map(InventoryService::product).toList();
  }

  public MovementPage movements(long farmId, Long beforeId) {
    access.require(farmId, false);
    return movementPage(farmId, beforeId, access.canManage(farmId));
  }

  @Transactional
  public Product createProduct(CreateProduct request) {
    access.require(request.farmId(), true);
    String code = normalizeCode(request.code(), 60);
    String name = request.name().strip();
    String category = request.category().strip();
    String unit = request.unit().strip();
    var product = new InventoryProduct();
    product.setFarmId(request.farmId());
    product.setCode(code);
    product.setName(name);
    product.setCategory(category);
    product.setUnit(unit);
    product.setMinimum(request.minimum());
    try {
      long id = products.saveAndFlush(product).getId();
      return new Product(id, code, name, category, unit, request.minimum(), BigDecimal.ZERO, BigDecimal.ZERO, request.minimum().signum() > 0);
    } catch (DataIntegrityViolationException failure) {
      throw uniqueViolation(failure, "Ya existe un producto con ese código en la finca.");
    }
  }

  @Transactional
  public Lot createLot(CreateLot request) {
    access.require(request.farmId(), true);
    Long productId = products.findProductId(request.farmId(), request.productId())
      .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No se encontró el producto en la finca."));
    String code = normalizeCode(request.code(), 80);
    var lot = new InventoryLot();
    lot.setFarmId(request.farmId());
    lot.setProductId(productId);
    lot.setCode(code);
    lot.setExpiresOn(request.expiresOn());
    lot.setUnitCostCop(request.unitCostCop());
    try {
      long id = lots.saveAndFlush(lot).getId();
      return new Lot(id, productId, code, request.expiresOn(), BigDecimal.ZERO, LotStatus.EMPTY,
        request.unitCostCop() != null, request.unitCostCop(), request.unitCostCop() != null ? BigDecimal.ZERO : null);
    } catch (DataIntegrityViolationException failure) {
      throw uniqueViolation(failure, "Ya existe un lote con ese código para el producto.");
    }
  }

  @Transactional
  public Lot updateLotCost(long lotId, UpdateLotCost request) {
    access.require(request.farmId(), true);
    int changed = lots.updateUnitCost(request.farmId(), lotId, request.unitCostCop());
    if (changed == 0) throw missingLot();
    return lot(lots.findLot(request.farmId(), lotId).orElseThrow(), FarmBusinessDate.today(), true);
  }

  @Transactional
  public Movement createMovement(CreateMovement request) {
    access.require(request.farmId(), true);
    var lot = lockLot(request.farmId(), request.lotId());
    return writeMovement(request, lot, null, null);
  }

  @Transactional
  public Movement createAdjustment(CreateAdjustment request) {
    access.require(request.farmId(), true);
    // @NotBlank accepts Unicode spaces that strip() removes.
    if (request.reason().isBlank()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Indica el motivo del ajuste.");
    var lot = lockLot(request.farmId(), request.lotId());
    // A retry of a saved adjustment finds the balance that the adjustment itself changed.
    boolean isRetry = movements.findByRequest(request.farmId(), request.requestId()).isPresent();
    if (!isRetry && lot.balance().compareTo(request.expectedBalance()) != 0) {
      throw conflict("El saldo del lote cambió mientras preparabas el ajuste. Cierra el formulario y revisa el saldo actual antes de ajustarlo.");
    }
    var movement = new CreateMovement(request.farmId(), request.lotId(), request.requestId(), request.direction(),
      request.quantity(), null, null);
    return writeMovement(movement, lot, null, request.reason().strip());
  }

  @Transactional(readOnly = true)
  public ApplicationProduct findApplicationProduct(long farmId, Long productId, String productName, String expectedUnit) {
    access.require(farmId, false);
    if (productId != null) {
      var product = products.findApplicationProduct(farmId, productId)
        .map(InventoryProductRepository.ApplicationProductView::toProduct)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No se encontró el producto en la finca."));
      if (productName != null && !textKey(productName).equals(textKey(product.name()))) {
        throw conflict("El producto de inventario no coincide con el producto del catálogo.");
      }
      if (expectedUnit != null && !unitKey(expectedUnit).equals(unitKey(product.unit()))) {
        throw conflict("La unidad del producto de inventario no coincide con la unidad aplicada.");
      }
      return product;
    }
    if (productName == null) return null;

    String nameKey = textKey(productName);
    String expectedUnitKey = expectedUnit == null ? null : unitKey(expectedUnit);
    var matches = products.findApplicationProducts(farmId).stream()
      .map(InventoryProductRepository.ApplicationProductView::toProduct)
      .filter(product -> nameKey.equals(textKey(product.name())))
      .filter(product -> expectedUnitKey == null || expectedUnitKey.equals(unitKey(product.unit())))
      .limit(2).toList();
    if (matches.size() > 1) throw conflict("Hay más de un producto compatible en el inventario. Selecciona el producto por su código.");
    return matches.isEmpty() ? null : matches.get(0);
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public ApplicationConsumption consumeForApplication(long farmId, long lotId, UUID operationId, BigDecimal quantity,
                                                       Long expectedProductId, LocalDate appliedOn, String reference) {
    access.require(farmId, false);
    if (quantity == null || quantity.signum() <= 0 || quantity.compareTo(BALANCE_LIMIT) >= 0 || quantity.stripTrailingZeros().scale() > 6) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Indica una cantidad aplicada positiva con hasta seis decimales.");
    }
    if (operationId == null || appliedOn == null || appliedOn.getYear() < 1 || appliedOn.getYear() > 9999) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Indica la fecha y el identificador de la aplicación.");
    }
    if (reference != null && reference.strip().length() > 180) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La referencia de la aplicación es demasiado larga.");
    }

    var lot = lockLot(farmId, lotId);
    if (expectedProductId != null && expectedProductId != lot.productId()) {
      throw conflict("El producto del lote no coincide con el producto de la aplicación.");
    }
    var product = products.findApplicationProduct(farmId, lot.productId()).orElseThrow().toProduct();

    var request = new CreateMovement(farmId, lotId, operationId, Direction.OUT, quantity, reference, null);
    var saved = writeMovement(request, lot, appliedOn, null);
    return new ApplicationConsumption(saved.id(), product.name(), product.unit(), lot.code(), saved.unitCostCop(), saved.costCop());
  }

  private Lot lockLot(long farmId, long lotId) {
    LocalDate today = FarmBusinessDate.today();
    return lots.lockLot(farmId, lotId).map(lot -> lot(lot, today, true)).orElseThrow(InventoryService::missingLot);
  }

  private Movement writeMovement(CreateMovement request, Lot lot, LocalDate appliedOn, String adjustmentReason) {
    String reference = optionalText(request.reference());
    String notes = optionalText(request.notes());
    long author = access.userId();
    var alreadyRecorded = movements.findByRequest(request.farmId(), request.requestId()).map(row -> movement(row, true));
    if (alreadyRecorded.isPresent()) {
      Movement existing = alreadyRecorded.get();
      if (existing.lotId() == request.lotId() && existing.direction() == request.direction()
          && existing.createdByUserId() == author && existing.quantity().compareTo(request.quantity()) == 0
          && Objects.equals(existing.reference(), reference) && Objects.equals(existing.notes(), notes)
          && Objects.equals(existing.appliedOn(), appliedOn)
          && Objects.equals(existing.adjustmentReason(), adjustmentReason)) return existing;
      throw conflict("El identificador de solicitud ya corresponde a otro movimiento.");
    }

    BigDecimal updatedBalance = request.direction() == Direction.IN ? lot.balance().add(request.quantity()) : lot.balance().subtract(request.quantity());
    if (updatedBalance.signum() < 0) throw conflict("La cantidad supera las existencias del lote.");
    if (updatedBalance.compareTo(BALANCE_LIMIT) >= 0) throw conflict("La cantidad supera el saldo máximo del lote.");
    BigDecimal unitCost = null;
    BigDecimal cost = null;
    if (appliedOn != null) {
      if (lot.expiresOn() != null && lot.expiresOn().isBefore(appliedOn)) throw conflict("El lote estaba vencido en la fecha de la aplicación.");
      unitCost = lot.unitCostCop();
      if (unitCost == null) throw conflict("El lote no tiene costo unitario. Pide a un administrador o supervisor que lo registre en Inventario.");
      cost = unitCost.multiply(request.quantity()).setScale(2, RoundingMode.HALF_UP);
      if (cost.compareTo(COST_LIMIT) >= 0) throw conflict("El costo de la aplicación supera el valor máximo permitido.");
    }
    var movement = new InventoryMovement();
    movement.setFarmId(request.farmId());
    movement.setLotId(request.lotId());
    movement.setRequestId(request.requestId());
    movement.setDirection(request.direction().name());
    movement.setQuantity(request.quantity());
    movement.setBalanceAfter(updatedBalance);
    movement.setReferenceLabel(reference);
    movement.setNotes(notes);
    movement.setCreatedByUserId(author);
    movement.setAppliedOn(appliedOn);
    movement.setUnitCostCop(unitCost);
    movement.setCostCop(cost);
    movement.setAdjustmentReason(adjustmentReason);
    long id;
    try {
      id = movements.saveAndFlush(movement).getId();
    } catch (DataIntegrityViolationException failure) {
      throw uniqueViolation(failure, "El identificador de solicitud ya corresponde a otro movimiento.");
    }
    lots.updateBalance(request.farmId(), request.lotId(), updatedBalance);
    return movement(movements.findMovement(request.farmId(), id).orElseThrow(), true);
  }

  private MovementPage movementPage(long farmId, Long beforeId, boolean viewCosts) {
    var rows = beforeId == null
      ? movements.findLatest(farmId, MOVEMENT_PAGE_SIZE + 1)
      : movements.findBefore(farmId, beforeId, MOVEMENT_PAGE_SIZE + 1);
    var entries = rows.stream().map(row -> movement(row, viewCosts)).toList();
    if (entries.size() <= MOVEMENT_PAGE_SIZE) return new MovementPage(entries, null);
    List<Movement> page = entries.subList(0, MOVEMENT_PAGE_SIZE);
    return new MovementPage(page, page.get(page.size() - 1).id());
  }

  private static Product product(InventoryProductRepository.ProductStock row) {
    return new Product(row.id(), row.code(), row.name(), row.category(), row.unit(), row.minimum(), row.available(),
      row.balance(), row.available().compareTo(row.minimum()) < 0);
  }

  private static Lot lot(InventoryLotRepository.LotView row, LocalDate today, boolean viewCosts) {
    BigDecimal balance = row.balance();
    LocalDate expiresOn = row.expiresOn();
    LotStatus status = LotStatus.AVAILABLE;
    if (balance.signum() == 0) status = LotStatus.EMPTY;
    else if (expiresOn != null) {
      if (expiresOn.isBefore(today)) status = LotStatus.EXPIRED;
      else if (!expiresOn.isAfter(today.plusDays(EXPIRY_NOTICE_DAYS))) status = LotStatus.EXPIRING;
    }
    BigDecimal unitCost = row.unitCostCop();
    return new Lot(row.id(), row.productId(), row.code(), expiresOn, balance, status,
      unitCost != null, viewCosts ? unitCost : null,
      viewCosts && unitCost != null ? balance.multiply(unitCost).setScale(2, RoundingMode.HALF_UP) : null);
  }

  private static Movement movement(InventoryMovementRepository.MovementView row, boolean viewCosts) {
    return new Movement(row.id(), row.lotId(), Direction.valueOf(row.direction()), row.quantity(), row.balanceAfter(),
      row.reference(), row.notes(), row.createdAt(), row.createdByUserId(), row.createdBy(), row.appliedOn(),
      viewCosts ? row.unitCostCop() : null, viewCosts ? row.costCop() : null,
      row.adjustmentReason());
  }

  private static String textKey(String value) { return value.strip().replaceAll("(?U)\\s+", " ").toLowerCase(Locale.ROOT); }

  private static String unitKey(String value) {
    String key = textKey(value);
    return switch (key) {
      case "kg", "kgs", "kilogramo", "kilogramos" -> "kg";
      case "l", "lt", "lts", "litro", "litros" -> "l";
      default -> key;
    };
  }

  private static String normalizeCode(String code, int maximumLength) {
    String normalized = code.strip().toUpperCase(Locale.ROOT);
    if (normalized.isEmpty() || normalized.length() > maximumLength) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El código no tiene una longitud válida.");
    }
    return normalized;
  }

  private static String optionalText(String text) {
    if (text == null || text.isBlank()) return null;
    return text.strip();
  }

  private static ResponseStatusException conflict(String reason) {
    return new ResponseStatusException(HttpStatus.CONFLICT, reason);
  }

  // Only a unique violation is a duplicate; any other integrity failure stays a server error.
  private static RuntimeException uniqueViolation(DataIntegrityViolationException failure, String reason) {
    if (failure.getCause() instanceof ConstraintViolationException constraint && "23505".equals(constraint.getSQLState())) {
      return conflict(reason);
    }
    return failure;
  }

  private static ResponseStatusException missingLot() {
    return new ResponseStatusException(HttpStatus.NOT_FOUND, "No se encontró el lote en la finca.");
  }

}
