package com.yourco.agro.finances;

import com.yourco.agro.auth.FarmAccess;
import com.yourco.agro.farm.ReportPeriod;
import com.yourco.agro.farm.repo.FarmRepository;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

import static com.yourco.agro.finances.FinanceDtos.*;

@Service
public class FinanceService {
  private static final Balance ZERO = new Balance(BigDecimal.ZERO, BigDecimal.ZERO);
  private static final BigDecimal AMOUNT_LIMIT = new BigDecimal("1000000000000");

  private final FarmFinancialEntryRepository entries;
  private final FarmFinancialEntryCorrectionRepository corrections;
  private final FarmMonthlyBudgetRepository budgets;
  private final FarmAccess access;
  private final FarmRepository farms;

  public FinanceService(FarmFinancialEntryRepository entries, FarmFinancialEntryCorrectionRepository corrections,
                        FarmMonthlyBudgetRepository budgets, FarmAccess access, FarmRepository farms) {
    this.entries = entries;
    this.corrections = corrections;
    this.budgets = budgets;
    this.access = access;
    this.farms = farms;
  }

  @Transactional(readOnly = true)
  public Month month(long farmId, String period) {
    access.requireAdmin(farmId);
    var month = parseMonth(period);
    var monthEntries = entries.findEntries(farmId, month.atDay(1), month.plusMonths(1).atDay(1)).stream()
      .map(FarmFinancialEntryRepository.EntryView::toEntry).toList();
    return new Month(farmId, period, "COP", totals(monthEntries), budget(farmId, month), expensesByCategory(monthEntries),
      blockMargins(monthEntries), monthEntries);
  }

  @Transactional(readOnly = true)
  public PeriodReport report(long farmId, LocalDate from, LocalDate until, Long fieldId, Long blockId) {
    access.requireAdmin(farmId);
    requireFarmLocation(farmId, fieldId, blockId);
    var period = ReportPeriod.of(from, until);
    var previous = period.previous();
    var firstMonth = YearMonth.from(period.from());
    var lastMonth = YearMonth.from(period.until());
    var historyStart = previous.from().isBefore(firstMonth.atDay(1)) ? previous.from() : firstMonth.atDay(1);
    var history = entries.findEntries(farmId, historyStart, lastMonth.plusMonths(1).atDay(1)).stream()
      .map(FarmFinancialEntryRepository.EntryView::toEntry)
      .filter(entry -> fieldId == null || fieldId.equals(entry.fieldId()))
      .filter(entry -> blockId == null || blockId.equals(entry.blockId())).toList();
    var current = history.stream().filter(entry -> period.contains(entry.entryDate())).toList();
    var former = history.stream().filter(entry -> previous.contains(entry.entryDate())).toList();
    var unassigned = current.stream().filter(entry -> entry.blockId() == null).toList();

    boolean wholeFarm = fieldId == null && blockId == null;
    Map<YearMonth, BigDecimal> budgetByMonth = !wholeFarm ? Map.of()
      : budgets.findByFarmIdAndPeriodStartBetween(farmId, firstMonth.atDay(1), lastMonth.atDay(1)).stream()
        .collect(Collectors.toMap(item -> YearMonth.from(item.getPeriodStart()), FarmMonthlyBudget::getAmount));
    var entriesByMonth = history.stream().collect(Collectors.groupingBy(entry -> YearMonth.from(entry.entryDate())));
    var months = new ArrayList<MonthBalance>();
    for (var month = firstMonth; !month.isAfter(lastMonth); month = month.plusMonths(1)) {
      var balance = totals(entriesByMonth.getOrDefault(month, List.of()));
      months.add(new MonthBalance(month.toString(), balance.expenses(), balance.income(), balance.margin(),
        budgetByMonth.get(month)));
    }
    return new PeriodReport(farmId, period.from(), period.until(), "COP", totals(current), totals(former),
      totals(unassigned), expensesByCategory(current), blockMargins(current), months);
  }

  private void requireFarmLocation(long farmId, Long fieldId, Long blockId) {
    boolean foreignField = fieldId != null && entries.findFieldId(farmId, fieldId).isEmpty();
    boolean foreignBlock = blockId != null && entries.findBlockFieldId(farmId, blockId).isEmpty();
    if (foreignField || foreignBlock) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Campo o bloque no encontrado.");
  }

  private static Totals totals(List<Entry> entries) {
    var balance = ZERO;
    for (var entry : entries) balance = balance.add(entry);
    return new Totals(balance.expenses(), balance.income(), balance.margin(), entries.size());
  }

  private static List<CategoryTotal> expensesByCategory(List<Entry> entries) {
    var categories = new EnumMap<Category, BigDecimal>(Category.class);
    for (var entry : entries) {
      if (entry.type() == EntryType.EXPENSE) categories.merge(entry.category(), entry.amount(), BigDecimal::add);
    }
    return categories.entrySet().stream().map(item -> new CategoryTotal(item.getKey(), item.getValue())).toList();
  }

  private static List<BlockMargin> blockMargins(List<Entry> entries) {
    var blocks = new LinkedHashMap<BlockRef, Balance>();
    for (var entry : entries) {
      if (entry.blockId() == null) continue;
      var block = new BlockRef(entry.blockId(), entry.blockCode(), entry.fieldName());
      blocks.compute(block, (key, value) -> (value == null ? ZERO : value).add(entry));
    }
    return blocks.entrySet().stream().map(item -> {
      var block = item.getKey();
      var balance = item.getValue();
      return new BlockMargin(block.id(), block.code(), block.fieldName(), balance.expenses(), balance.income(), balance.margin());
    }).toList();
  }

  @Transactional
  public Entry createEntry(CreateEntry request) {
    long farmId = request.farmId();
    access.requireAdmin(farmId);
    lockFarmForAdmin(farmId);
    var entry = request.entry();
    var fieldId = validateEntry(farmId, entry);
    var previous = entries.findByOperation(farmId, request.operationId());
    if (previous.isPresent()) {
      var saved = previous.get().toEntry();
      if (saved.sourceType() != null || !sameEntry(saved, entry, fieldId)) {
        throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya se registró un movimiento con este envío. Actualiza el periodo para consultar el movimiento guardado.");
      }
      return saved;
    }

    var saved = newEntry(farmId, fieldId, entry.blockId(), request.operationId(), entry);
    return entry(farmId, entries.saveAndFlush(saved).getId());
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public long recordApplicationExpense(long farmId, long blockId, UUID operationId, LocalDate appliedOn, Category category,
                                       BigDecimal amount, String description, String sourceType, long sourceId) {
    access.require(farmId, false);
    boolean validSource = ("FERTILIZATION_APPLICATION".equals(sourceType) && category == Category.FERTILIZERS)
      || ("PHYTOSANITARY_TREATMENT".equals(sourceType) && category == Category.PHYTOSANITARY);
    if (!validSource || sourceId <= 0 || operationId == null) throw badRequest("El gasto requiere una aplicación válida.");
    if (amount == null || amount.signum() < 0 || amount.stripTrailingZeros().scale() > 2 || amount.compareTo(AMOUNT_LIMIT) >= 0) {
      throw badRequest("El costo de la aplicación está fuera del rango permitido.");
    }
    if (appliedOn == null || description == null || description.isBlank() || description.length() > 300) {
      throw badRequest("Completa la fecha y la descripción del gasto de la aplicación.");
    }

    var data = new EntryData(appliedOn, EntryType.EXPENSE, category, amount, description, null, blockId);
    Long fieldId = validateEntry(farmId, data);
    var previous = entries.findByOperation(farmId, operationId).map(FarmFinancialEntryRepository.EntryView::toEntry);
    if (previous.isPresent()) {
      var saved = previous.get();
      if (sourceType.equals(saved.sourceType()) && Objects.equals(saved.sourceId(), sourceId) && sameEntry(saved, data, fieldId)) return saved.id();
      throw applicationExpenseConflict();
    }

    var expense = newEntry(farmId, fieldId, blockId, operationId, data);
    expense.setSourceType(sourceType);
    expense.setSourceId(sourceId);
    try {
      return entries.saveAndFlush(expense).getId();
    } catch (DataIntegrityViolationException failure) {
      if (isUniqueViolation(failure)) throw applicationExpenseConflict();
      throw failure;
    }
  }

  /** The caller keeps the previous amount and the reason with the correction of the application. */
  @Transactional(propagation = Propagation.MANDATORY)
  public void correctApplicationExpense(long farmId, long entryId, String sourceType, long sourceId, BigDecimal amount) {
    access.require(farmId, true);
    if (amount.signum() < 0 || amount.compareTo(AMOUNT_LIMIT) >= 0) {
      throw badRequest("El costo de la aplicación está fuera del rango permitido.");
    }
    if (entries.updateApplicationAmount(farmId, entryId, sourceType, sourceId, amount, access.userId()) == 0) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, "No se encontró el gasto de la aplicación.");
    }
  }

  @Transactional
  public Entry updateEntry(long id, UpdateEntry request) {
    long farmId = request.farmId();
    access.requireAdmin(farmId);
    if (request.reason() != null && request.reason().isBlank()) throw badRequest("Indica el motivo de la corrección.");
    var entry = request.entry();
    var fieldId = validateEntry(farmId, entry);
    // The update only succeeds on the requested version, so these are the values it replaces.
    var previous = entry(farmId, id);
    if (previous.sourceType() != null) throw new ResponseStatusException(HttpStatus.CONFLICT, "Los gastos generados por aplicaciones conservan su costo registrado y su origen.");
    int updated = entries.updateManualEntry(farmId, id, request.version(), fieldId, entry.blockId(), entry.entryDate(),
      entry.type().name(), entry.category().name(), entry.amount(), entry.description().trim(), access.userId());
    if (updated == 0) throw new ResponseStatusException(HttpStatus.CONFLICT, "El movimiento cambió. Cierra el formulario y actualiza el periodo antes de editarlo de nuevo.");
    var saved = entry(farmId, id);
    recordCorrection(previous, saved, request.reason());
    return saved;
  }

  private void recordCorrection(Entry previous, Entry saved, String reason) {
    var previousValues = FinancialEntrySnapshot.of(previous);
    var newValues = FinancialEntrySnapshot.of(saved);
    if (newValues.equals(previousValues)) return;
    corrections.save(new FarmFinancialEntryCorrection(saved, previousValues, newValues, reason == null ? null : reason.strip(),
      access.userId()));
  }

  @Transactional(readOnly = true)
  public List<Correction> findCorrections(long farmId, long id) {
    access.requireAdmin(farmId);
    var entry = entry(farmId, id);
    if (!"FERTILIZATION_APPLICATION".equals(entry.sourceType())) return corrections.findByEntry(id);
    var currentValues = FinancialEntrySnapshot.of(entry);
    return corrections.findByFertilizationApplication(entry.sourceId()).stream()
      .map(change -> change.toCorrection(currentValues)).toList();
  }

  @Transactional
  public Budget saveBudget(SaveBudget request) {
    long farmId = request.farmId();
    access.requireAdmin(farmId);
    var month = parseMonth(request.month());
    var start = month.atDay(1);
    lockFarmForAdmin(farmId);
    long userId = access.userId();
    int updated = budgets.updateBudget(farmId, start, request.amount(), userId);
    if (updated == 0) {
      budgets.insertBudget(farmId, start, request.amount(), userId);
    }
    return budget(farmId, month);
  }

  private Long validateEntry(long farmId, EntryData entry) {
    if (entry.entryDate().getYear() < 1 || entry.entryDate().getYear() > 9999) {
      throw badRequest("La fecha del movimiento es inválida.");
    }
    if (!entry.category().allows(entry.type())) throw badRequest("La categoría no corresponde al tipo de movimiento.");

    Long fieldId = entry.fieldId();
    if (entry.blockId() != null) {
      Long blockFieldId = entries.findBlockFieldId(farmId, entry.blockId())
        .orElseThrow(() -> badRequest("Selecciona un bloque de esta finca."));
      if (fieldId != null && !fieldId.equals(blockFieldId)) throw badRequest("El bloque no pertenece al campo seleccionado.");
      return blockFieldId;
    }
    if (fieldId != null && entries.findFieldId(farmId, fieldId).isEmpty()) {
      throw badRequest("Selecciona un campo de esta finca.");
    }
    return fieldId;
  }

  private void lockFarmForAdmin(long farmId) {
    if (farms.lockIdForUpdate(farmId).isEmpty()) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Finca no encontrada.");
    }
    access.requireAdmin(farmId);
  }

  private Entry entry(long farmId, long id) {
    return entries.findEntry(farmId, id).map(FarmFinancialEntryRepository.EntryView::toEntry).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Movimiento no encontrado."));
  }

  private Budget budget(long farmId, YearMonth month) {
    return budgets.findBudget(farmId, month.atDay(1)).orElse(null);
  }

  private FarmFinancialEntry newEntry(long farmId, Long fieldId, Long blockId, UUID operationId, EntryData data) {
    long userId = access.userId();
    var entry = new FarmFinancialEntry();
    entry.setFarmId(farmId);
    entry.setFieldId(fieldId);
    entry.setBlockId(blockId);
    entry.setOperationId(operationId);
    entry.setEntryDate(data.entryDate());
    entry.setEntryType(data.type().name());
    entry.setCategory(data.category().name());
    entry.setAmount(data.amount());
    entry.setDescription(data.description().trim());
    entry.setCreatedBy(userId);
    entry.setUpdatedBy(userId);
    return entry;
  }

  private static boolean isUniqueViolation(DataIntegrityViolationException failure) {
    return failure.getCause() instanceof ConstraintViolationException constraint && "23505".equals(constraint.getSQLState());
  }

  private static boolean sameEntry(Entry saved, EntryData request, Long fieldId) {
    return saved.entryDate().equals(request.entryDate()) && saved.type() == request.type() && saved.category() == request.category()
      && saved.amount().compareTo(request.amount()) == 0 && saved.description().equals(request.description().trim())
      && Objects.equals(saved.fieldId(), fieldId) && Objects.equals(saved.blockId(), request.blockId());
  }

  private static YearMonth parseMonth(String month) {
    if (!month.matches("[0-9]{4}-(0[1-9]|1[0-2])") || month.startsWith("0000")) {
      throw badRequest("Indica un periodo mensual válido.");
    }
    return YearMonth.parse(month);
  }

  private static ResponseStatusException badRequest(String reason) {
    return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
  }

  private static ResponseStatusException applicationExpenseConflict() {
    return new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe un gasto para esta aplicación o identificador de envío.");
  }

  private record BlockRef(long id, String code, String fieldName) {}

  private record Balance(BigDecimal expenses, BigDecimal income) {
    private Balance add(Entry entry) {
      return entry.type() == EntryType.EXPENSE ? new Balance(expenses.add(entry.amount()), income)
        : new Balance(expenses, income.add(entry.amount()));
    }

    private BigDecimal margin() { return income.subtract(expenses); }
  }
}
