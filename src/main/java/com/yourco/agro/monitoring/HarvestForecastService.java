package com.yourco.agro.monitoring;

import com.yourco.agro.auth.FarmAccess;
import com.yourco.agro.catalog.CropCatalogChangeRepository;
import com.yourco.agro.catalog.CropNames;
import com.yourco.agro.farm.FarmBusinessDate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static java.time.DayOfWeek.MONDAY;
import static java.time.temporal.TemporalAdjusters.previousOrSame;

@Service
public class HarvestForecastService {
  private static final int HISTORY_WEEKS = 104;
  private final FarmAccess access;
  private final CropMonitoringRecordRepository records;
  private final HarvestForecastRepository forecasts;
  private final CropCatalogChangeRepository cropChanges;

  public HarvestForecastService(FarmAccess access, CropMonitoringRecordRepository records,
                                HarvestForecastRepository forecasts, CropCatalogChangeRepository cropChanges) {
    this.access = access;
    this.records = records;
    this.forecasts = forecasts;
    this.cropChanges = cropChanges;
  }

  @Transactional(readOnly = true)
  public HarvestForecastResponse forecast(long farmId, String crop, String yieldUnit) {
    access.require(farmId, false);
    return calculate(new HarvestSeries(farmId, HarvestCrop.require(crop), ProductionRecordRules.unit(yieldUnit)));
  }

  /** A series without harvests in the last closed week cannot be forecast, so it is left out. */
  @Transactional(readOnly = true)
  public Set<HarvestSeries> findSeriesHarvestedLastWeek() {
    var currentMonday = FarmBusinessDate.today().with(previousOrSame(MONDAY));
    var series = new LinkedHashSet<HarvestSeries>();
    Map<Long, CropNames> namesByFarm = new HashMap<>();
    for (var row : records.findHarvestSeries(currentMonday.minusWeeks(1), currentMonday.minusDays(1))) {
      var names = namesByFarm.computeIfAbsent(row.getFarmId(), this::findNames);
      // Several spellings of the same crop belong to one series.
      findCrop(row.getCrop(), names)
        .filter(crop -> ProductionRecordRules.YIELD_UNITS.contains(row.getYieldUnit()))
        .ifPresent(crop -> series.add(new HarvestSeries(row.getFarmId(), crop, row.getYieldUnit())));
    }
    return series;
  }

  /** Stores the forecast for the current week without a user session. Returns the number of new weeks. */
  @Transactional
  public int issueForecast(HarvestSeries series) {
    return forecasts.saveIfAbsent(series, calculate(series), HarvestForecaster.VERSION);
  }

  private HarvestForecastResponse calculate(HarvestSeries series) {
    var currentMonday = FarmBusinessDate.today().with(previousOrSame(MONDAY));
    var historyThrough = currentMonday.minusDays(1);
    var dailyHarvest = records.findDailyHarvest(series.farmId(), findSeriesNames(series), series.yieldUnit(),
      currentMonday.minusWeeks(HISTORY_WEEKS), historyThrough);

    var weeklyTotals = new HashMap<LocalDate, Double>();
    for (var day : dailyHarvest) {
      var monday = day.getHarvestDate().with(previousOrSame(MONDAY));
      weeklyTotals.merge(monday, day.getQuantity(), Double::sum);
    }
    return HarvestForecaster.forecast(series.farmId(), series.crop().label, series.yieldUnit(),
      historyThrough, weeklyTotals);
  }

  private CropNames findNames(long farmId) {
    return new CropNames(cropChanges.findRenames(farmId));
  }

  /** A renamed crop stays in the series of its last known name. */
  private static Optional<HarvestCrop> findCrop(String name, CropNames names) {
    return HarvestCrop.find(name).or(() -> names.findOtherCropNames(name).stream()
      .map(HarvestCrop::find).flatMap(Optional::stream).findFirst());
  }

  private List<String> findSeriesNames(HarvestSeries series) {
    var names = findNames(series.farmId());
    var seriesNames = new ArrayList<>(series.crop().names);
    names.findRenamedCropNames().stream()
      .filter(name -> !seriesNames.contains(name) && findCrop(name, names).filter(series.crop()::equals).isPresent())
      .forEach(seriesNames::add);
    return seriesNames;
  }
}
