package com.yourco.agro.monitoring;

import com.yourco.agro.auth.FarmAccess;
import com.yourco.agro.farm.FarmBusinessDate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Set;

import static java.time.DayOfWeek.MONDAY;
import static java.time.temporal.TemporalAdjusters.previousOrSame;

@Service
public class HarvestForecastService {
  private static final int HISTORY_WEEKS = 104;
  private final FarmAccess access;
  private final CropMonitoringRecordRepository records;
  private final HarvestForecastRepository forecasts;

  public HarvestForecastService(FarmAccess access, CropMonitoringRecordRepository records,
                                HarvestForecastRepository forecasts) {
    this.access = access;
    this.records = records;
    this.forecasts = forecasts;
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
    for (var row : records.findHarvestSeries(currentMonday.minusWeeks(1), currentMonday.minusDays(1))) {
      // Several spellings of the same crop belong to one series.
      HarvestCrop.find(row.getCrop())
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
    var dailyHarvest = records.findDailyHarvest(series.farmId(), series.crop().names, series.yieldUnit(),
      currentMonday.minusWeeks(HISTORY_WEEKS), historyThrough);

    var weeklyTotals = new HashMap<LocalDate, Double>();
    for (var day : dailyHarvest) {
      var monday = day.getHarvestDate().with(previousOrSame(MONDAY));
      weeklyTotals.merge(monday, day.getQuantity(), Double::sum);
    }
    return HarvestForecaster.forecast(series.farmId(), series.crop().label, series.yieldUnit(),
      historyThrough, weeklyTotals);
  }
}
