package com.yourco.agro.analytics;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yourco.agro.analytics.InputReportDtos.*;
import com.yourco.agro.analytics.InputReportRepository.*;
import com.yourco.agro.farm.FarmBusinessDate;
import com.yourco.agro.farm.ReportPeriod;
import com.yourco.agro.fertilization.FertilizationDtos.DoseUnit;
import com.yourco.agro.fertilization.FertilizationService;
import com.yourco.agro.inventory.InventoryDtos.Direction;
import com.yourco.agro.inventory.InventoryService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class InputReportService {
  private final ReportAccess access;
  private final InputReportRepository records;
  private final InventoryService inventory;
  private final ObjectMapper json;

  public InputReportService(ReportAccess access, InputReportRepository records, InventoryService inventory, ObjectMapper json) {
    this.access = access;
    this.records = records;
    this.inventory = inventory;
    this.json = json;
  }

  @Transactional(readOnly = true)
  public NutritionReport nutrition(Long farmId, LocalDate from, LocalDate until, Long fieldId, Long blockId) {
    access.require(farmId, fieldId, blockId);
    var period = ReportPeriod.of(from, until);
    var previous = period.previous();
    var applications = records.findApplications(farmId, fieldId, blockId, previous.start(), period.end()).stream()
      .map(this::application).toList();

    var byProduct = new LinkedHashMap<ProductKey, List<Application>>();
    var byBlock = new LinkedHashMap<BlockKey, List<Application>>();
    for (var application : applications) {
      byProduct.computeIfAbsent(application.key(), ignored -> new ArrayList<>()).add(application);
      if (period.contains(application.date())) {
        byBlock.computeIfAbsent(new BlockKey(application.row().blockId(), application.key()), ignored -> new ArrayList<>()).add(application);
      }
    }
    var byNameAndUnit = Comparator.comparing(ProductKey::name).thenComparing(ProductKey::unit, Comparator.nullsLast(Comparator.naturalOrder()));
    var products = byProduct.entrySet().stream().sorted(Map.Entry.comparingByKey(byNameAndUnit))
      .map(entry -> new ProductUse(entry.getValue().get(0).product(), entry.getKey().unit(), use(entry.getValue(), period),
        use(entry.getValue(), previous))).toList();
    var blocks = byBlock.values().stream().map(uses -> {
      var first = uses.get(0);
      return new BlockUse(first.row().blockId(), first.row().blockCode(), first.row().fieldName(), first.product(),
        first.key().unit(), use(uses, period));
    }).sorted(Comparator.comparing(BlockUse::fieldName).thenComparing(BlockUse::blockCode)
      .thenComparing(row -> productKey(row.product())).thenComparing(BlockUse::unit, Comparator.nullsLast(Comparator.naturalOrder()))).toList();
    return new NutritionReport(farmId, period.from(), period.until(), previous.from(), previous.until(), products, blocks);
  }

  @Transactional(readOnly = true)
  public InventoryReport inventory(Long farmId, LocalDate from, LocalDate until) {
    access.require(farmId, null, null);
    var period = ReportPeriod.of(from, until);
    var previous = period.previous();
    var current = movements(farmId, period);
    var former = movements(farmId, previous);
    var products = inventory.productStock(farmId).stream().map(product -> new ProductFlow(product.id(), product.code(),
      product.name(), product.category(), product.unit(), total(current, product.id(), Direction.IN), total(current, product.id(), Direction.OUT),
      total(former, product.id(), Direction.IN), total(former, product.id(), Direction.OUT),
      product.available(), product.minimum(), product.lowStock())).toList();
    return new InventoryReport(farmId, period.from(), period.until(), previous.from(), previous.until(), products);
  }

  private Map<MovementKey, BigDecimal> movements(Long farmId, ReportPeriod period) {
    return records.sumMovements(farmId, period.from(), period.until(), period.start(), period.end()).stream()
      .collect(Collectors.toMap(row -> new MovementKey(row.productId(), Direction.valueOf(row.direction())), MovementTotal::quantity));
  }

  private static BigDecimal total(Map<MovementKey, BigDecimal> movements, long productId, Direction direction) {
    return movements.getOrDefault(new MovementKey(productId, direction), BigDecimal.ZERO);
  }

  private Application application(ApplicationRow row) {
    try {
      var plan = json.readValue(row.planDetails(), PlanProduct.class);
      String product = plan.product() == null ? "" : plan.product().strip();
      String unit = plan.doseUnit() == null ? null : FertilizationService.quantityUnit(plan.doseUnit());
      return new Application(row, product, new ProductKey(productKey(product), unit), FarmBusinessDate.from(row.occurredAt()));
    } catch (JsonProcessingException failure) {
      throw new IllegalStateException("A fertilization plan has unreadable details", failure);
    }
  }

  private static String productKey(String product) {
    return product.replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
  }

  private static Use use(List<Application> applications, ReportPeriod period) {
    var quantities = applications.stream().filter(row -> period.contains(row.date())).map(row -> row.row().quantity()).toList();
    return new Use(quantities.size(), quantities.stream().reduce(BigDecimal.ZERO, BigDecimal::add));
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  private record PlanProduct(String product, DoseUnit doseUnit) {}

  private record Application(ApplicationRow row, String product, ProductKey key, LocalDate date) {}

  private record ProductKey(String name, String unit) {}

  private record BlockKey(Long blockId, ProductKey product) {}

  private record MovementKey(long productId, Direction direction) {}
}
