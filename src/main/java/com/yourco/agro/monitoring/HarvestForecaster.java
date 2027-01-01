package com.yourco.agro.monitoring;

import com.yourco.agro.monitoring.HarvestForecastResponse.Method;
import com.yourco.agro.monitoring.HarvestForecastResponse.Week;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

final class HarvestForecaster {
  // Stored with every issued forecast. Change it whenever a change here can alter the results.
  static final String VERSION = "selector-1";

  private static final int WINDOW = 4;
  private static final int HORIZONS = 7;
  private static final int MIN_VALIDATION_WEEKS = 8;
  private static final int SEASON_WEEKS = 52;
  private static final int SEASON_RADIUS = 2;
  private static final int MIN_TRAINING_PAIRS = 8;
  private static final int NEIGHBORS = 3;

  private HarvestForecaster() {}

  static HarvestForecastResponse forecast(long farmId, String crop, String yieldUnit,
                                          LocalDate historyThrough, Map<LocalDate, Double> weeklyTotals) {
    var firstMonday = historyThrough.plusDays(1);
    var history = new ArrayList<Double>();
    // A missing record breaks the series. An explicit zero is an observed harvest.
    for (var monday = firstMonday.minusWeeks(1); weeklyTotals.containsKey(monday); monday = monday.minusWeeks(1)) {
      history.add(weeklyTotals.get(monday));
    }
    Collections.reverse(history);

    var weeks = new ArrayList<Week>();
    if (history.size() >= WINDOW) {
      for (int horizon = 1; horizon <= HORIZONS; horizon++) {
        var monday = firstMonday.plusWeeks(horizon - 1);
        weeks.add(projectWeek(history, horizon, monday));
      }
    }
    return new HarvestForecastResponse(farmId, crop, yieldUnit, historyThrough, history.size(), WINDOW,
      history.size() < WINDOW ? null : movingAverage(history), List.copyOf(weeks));
  }

  private static Week projectWeek(List<Double> history, int horizon, LocalDate monday) {
    // With a full season, compare over every common target to reduce short-term selection noise.
    int seasonalTargets = history.size() - SEASON_WEEKS - SEASON_RADIUS;
    int validationWeeks = Math.max(MIN_VALIDATION_WEEKS, seasonalTargets);
    int firstOrigin = history.size() - validationWeeks - horizon + 1;
    if (firstOrigin < WINDOW) {
      return new Week(monday, monday.plusDays(6), movingAverage(history), Method.MOVING_AVERAGE, null, 0);
    }

    var best = Method.MOVING_AVERAGE;
    double bestError = Double.POSITIVE_INFINITY;
    for (var method : Method.values()) {
      // All candidates must be trainable at the earliest evaluation origin.
      if (method == Method.KNN && firstOrigin - WINDOW - horizon + 1 < MIN_TRAINING_PAIRS) {
        continue;
      }
      if (method == Method.SEASONAL_AVERAGE && seasonalTargets < MIN_VALIDATION_WEEKS) {
        continue;
      }
      double error = 0;
      for (int origin = firstOrigin; origin < firstOrigin + validationWeeks; origin++) {
        var known = history.subList(0, origin);
        double actual = history.get(origin + horizon - 1);
        error += Math.abs(predict(method, known, horizon) - actual) / validationWeeks;
      }
      if (error < bestError) {
        best = method;
        bestError = error;
      }
    }
    return new Week(monday, monday.plusDays(6), predict(best, history, horizon), best, bestError, validationWeeks);
  }

  private static double predict(Method method, List<Double> history, int horizon) {
    return switch (method) {
      case MOVING_AVERAGE -> movingAverage(history);
      case LAST_WEEK -> history.get(history.size() - 1);
      case SEASONAL_AVERAGE -> seasonalAverage(history, horizon);
      case KNN -> nearestNeighbors(history, horizon);
    };
  }

  private static double seasonalAverage(List<Double> history, int horizon) {
    int center = history.size() + horizon - 1 - SEASON_WEEKS;
    double average = 0;
    for (int i = center - SEASON_RADIUS; i <= center + SEASON_RADIUS; i++) {
      average += history.get(i) / (2 * SEASON_RADIUS + 1);
    }
    return average;
  }

  private static double movingAverage(List<Double> history) {
    double average = 0;
    for (int i = history.size() - WINDOW; i < history.size(); i++) {
      average += history.get(i) / WINDOW;
    }
    return average;
  }

  private record Neighbor(double distance, double quantity) {}

  private static double nearestNeighbors(List<Double> history, int horizon) {
    var neighbors = new ArrayList<Neighbor>();
    // Only windows with an already observed target at this horizon are eligible.
    for (int end = WINDOW; end + horizon <= history.size(); end++) {
      double distance = 0;
      for (int lag = 1; lag <= WINDOW; lag++) {
        distance = Math.hypot(distance, history.get(end - lag) - history.get(history.size() - lag));
      }
      neighbors.add(new Neighbor(distance, history.get(end + horizon - 1)));
    }
    neighbors.sort(Comparator.comparingDouble(Neighbor::distance));
    double average = 0;
    for (int i = 0; i < NEIGHBORS; i++) {
      average += neighbors.get(i).quantity() / NEIGHBORS;
    }
    return average;
  }
}
