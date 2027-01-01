package com.yourco.agro.planting;

import com.yourco.agro.auth.FarmAccess;
import com.yourco.agro.farm.FarmBusinessDate;
import com.yourco.agro.catalog.CropCatalogService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import static com.yourco.agro.planting.PlantingCalendarDtos.*;

@Service
public class PlantingCalendarService {
  private final PlantingCalendarRepository calendars;
  private final PlantingSiteRepository sites;
  private final FarmAccess access;
  private final CropCatalogService catalog;

  public PlantingCalendarService(PlantingCalendarRepository calendars, PlantingSiteRepository sites,
                                 FarmAccess access, CropCatalogService catalog) {
    this.calendars = calendars;
    this.sites = sites;
    this.access = access;
    this.catalog = catalog;
  }

  public List<CalendarRule> list(long farmId) {
    access.require(farmId, false);
    return calendars.findFarmRules(farmId).stream().map(this::toRule).toList();
  }

  public List<Suggestion> suggestions(long farmId, long cropId, Long varietyId, Integer year) {
    access.require(farmId, false);
    var selection = catalog.resolve(farmId, cropId, varietyId);
    String region = findFarmRegion(farmId);
    if (region == null || region.isBlank()) return List.of();
    int selectedYear = year == null ? FarmBusinessDate.today().getYear() : year;
    if (selectedYear < 1900 || selectedYear > 2200) throw bad("El año de consulta no es válido");
    return matchingRules(farmId, region, selection.cropId(), selection.varietyId()).stream()
      .filter(CalendarRule::active)
      .map(rule -> suggestion(rule, selectedYear))
      .toList();
  }

  @Transactional
  public CalendarRule create(CalendarRequest request) {
    access.requireAgronomic(request.farmId());
    validateWindow(request);
    var selection = catalog.resolve(request.farmId(), request.cropId(), request.varietyId());
    ensureUnique(request, null);
    var rule = new PlantingCalendar();
    rule.setFarmId(request.farmId());
    rule.setRegion(normalizeRegion(request.region()));
    rule.setCropCatalogId(selection.cropId());
    rule.setVarietyId(selection.varietyId());
    rule.setSeasonName(request.seasonName().trim());
    rule.setWindowFromMonth(toShort(request.windowFromMonth()));
    rule.setWindowFromDay(toShort(request.windowFromDay()));
    rule.setWindowToMonth(toShort(request.windowToMonth()));
    rule.setWindowToDay(toShort(request.windowToDay()));
    rule.setPerennial(request.perennial());
    rule.setPreparationLeadDays(request.preparationLeadDays());
    rule.setNotes(request.notes());
    rule.setCreatedBy(access.userId());
    return get(calendars.saveAndFlush(rule).getId());
  }

  @Transactional
  public CalendarRule update(long id, CalendarRequest request) {
    long farmId = requireFarmId(id);
    access.requireAgronomic(farmId);
    if (farmId != request.farmId()) throw bad("La regla no puede cambiar de finca");
    validateWindow(request);
    var selection = catalog.resolve(farmId, request.cropId(), request.varietyId());
    ensureUnique(request, id);
    calendars.updateRule(id, normalizeRegion(request.region()), selection.cropId(), selection.varietyId(),
      request.seasonName().trim(), toShort(request.windowFromMonth()), toShort(request.windowFromDay()),
      toShort(request.windowToMonth()), toShort(request.windowToDay()), request.perennial(),
      request.preparationLeadDays(), request.notes());
    return get(id);
  }

  @Transactional
  public void deactivate(long id) {
    access.requireAgronomic(requireFarmId(id));
    calendars.deactivate(id);
  }

  public void validateCycleWindow(long farmId, Long cropId, Long varietyId, LocalDate from, LocalDate to) {
    if (cropId == null) return;
    if (to.isBefore(from)) throw bad("La ventana de siembra es inválida");
    var selection = catalog.resolve(farmId, cropId, varietyId);
    String region = findFarmRegion(farmId);
    if (region == null || region.isBlank()) return;
    var rules = matchingRules(farmId, region, selection.cropId(), selection.varietyId()).stream()
      .filter(CalendarRule::active).toList();
    if (rules.isEmpty() || rules.stream().anyMatch(CalendarRule::perennial)) return;
    if (rules.stream().noneMatch(rule -> coveredByRule(rule, from, to))) {
      throw bad("La ventana del ciclo está fuera del calendario regional configurado");
    }
  }

  /** Active rules whose window covers the planned planting dates of the cycle, the most specific first. */
  List<CalendarRule> findCycleRules(long farmId, CropCycle cycle) {
    LocalDate from = cycle.getPlannedPlantingFrom();
    LocalDate to = cycle.getPlannedPlantingTo();
    String region = findFarmRegion(farmId);
    if (cycle.getCropCatalogId() == null || from == null || to == null || region == null || region.isBlank()) {
      return List.of();
    }
    return matchingRules(farmId, region, cycle.getCropCatalogId(), cycle.getVarietyId()).stream()
      .filter(CalendarRule::active)
      .filter(rule -> rule.perennial() || coveredByRule(rule, from, to))
      .toList();
  }

  private boolean coveredByRule(CalendarRule rule, LocalDate from, LocalDate to) {
    for (int year = from.getYear() - 1; year <= to.getYear() + 1; year++) {
      LocalDate windowFrom = recurringDate(year, rule.windowFromMonth(), rule.windowFromDay());
      int endYear = windowEndsNextYear(rule) ? year + 1 : year;
      LocalDate windowTo = recurringDate(endYear, rule.windowToMonth(), rule.windowToDay());
      if (!from.isBefore(windowFrom) && !to.isAfter(windowTo)) return true;
    }
    return false;
  }

  private boolean windowEndsNextYear(CalendarRule rule) {
    return rule.windowToMonth() < rule.windowFromMonth()
      || (rule.windowToMonth().equals(rule.windowFromMonth()) && rule.windowToDay() < rule.windowFromDay());
  }

  private Suggestion suggestion(CalendarRule rule, int year) {
    if (rule.perennial()) {
      return new Suggestion(rule.id(), rule.farmId(), rule.region(), rule.cropId(), rule.varietyId(), rule.crop(),
        rule.variety(), rule.seasonName(), null, null, true, rule.preparationLeadDays(), rule.notes());
    }
    LocalDate from = recurringDate(year, rule.windowFromMonth(), rule.windowFromDay());
    LocalDate to = recurringDate(windowEndsNextYear(rule) ? year + 1 : year, rule.windowToMonth(), rule.windowToDay());
    return new Suggestion(rule.id(), rule.farmId(), rule.region(), rule.cropId(), rule.varietyId(), rule.crop(),
      rule.variety(), rule.seasonName(), from, to, false, rule.preparationLeadDays(), rule.notes());
  }

  private LocalDate recurringDate(int year, Integer month, Integer day) {
    YearMonth yearMonth = YearMonth.of(year, month);
    return yearMonth.atDay(Math.min(day, yearMonth.lengthOfMonth()));
  }

  private List<CalendarRule> matchingRules(long farmId, String region, long cropId, Long varietyId) {
    var rules = varietyId == null
      ? calendars.findCropRules(farmId, region, cropId)
      : calendars.findVarietyRules(farmId, region, cropId, varietyId);
    return rules.stream().map(this::toRule).toList();
  }

  private void ensureUnique(CalendarRequest request, Long ignoredId) {
    String region = normalizeRegion(request.region());
    String seasonName = request.seasonName().trim();
    long duplicates = request.varietyId() == null
      ? calendars.countCropRules(request.farmId(), region, request.cropId(), seasonName, ignoredId)
      : calendars.countVarietyRules(request.farmId(), region, request.cropId(), seasonName, request.varietyId(), ignoredId);
    if (duplicates > 0) throw conflict("Ya existe una regla con ese nombre para la región y cultivo");
  }

  private void validateWindow(CalendarRequest request) {
    if (Boolean.TRUE.equals(request.perennial())) return;
    try {
      LocalDate from = LocalDate.of(2024, request.windowFromMonth(), request.windowFromDay());
      LocalDate to = LocalDate.of(2024, request.windowToMonth(), request.windowToDay());
      if (from.equals(to)) throw bad("La ventana anual debe tener una duración mayor a cero");
    } catch (RuntimeException exception) {
      if (exception instanceof ResponseStatusException response) throw response;
      throw bad("La ventana anual contiene una fecha inválida");
    }
  }

  private CalendarRule get(long id) {
    return calendars.findRule(id).map(this::toRule)
      .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Regla de calendario no encontrada"));
  }

  private long requireFarmId(long id) {
    return calendars.findFarmId(id)
      .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Regla de calendario no encontrada"));
  }

  private String findFarmRegion(long farmId) {
    return sites.findFarmRegion(farmId).orElse(null);
  }

  private CalendarRule toRule(PlantingCalendarRepository.CalendarView view) {
    return new CalendarRule(view.id(), view.farmId(), view.region(), view.cropId(), view.varietyId(), view.crop(),
      view.variety(), view.seasonName(), toInteger(view.windowFromMonth()), toInteger(view.windowFromDay()),
      toInteger(view.windowToMonth()), toInteger(view.windowToDay()), Boolean.TRUE.equals(view.perennial()),
      view.preparationLeadDays(), view.notes(), Boolean.TRUE.equals(view.active()));
  }

  private static Integer toInteger(Short value) {
    return value == null ? null : value.intValue();
  }

  private static Short toShort(Integer value) {
    return value == null ? null : value.shortValue();
  }

  private String normalizeRegion(String value) { return value.trim(); }
  private ResponseStatusException bad(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, message); }
  private ResponseStatusException conflict(String message) { return new ResponseStatusException(HttpStatus.CONFLICT, message); }
}
