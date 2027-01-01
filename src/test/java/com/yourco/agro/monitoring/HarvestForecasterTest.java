package com.yourco.agro.monitoring;

import com.yourco.agro.monitoring.HarvestForecastResponse.Method;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.function.IntToDoubleFunction;

import static org.assertj.core.api.Assertions.assertThat;

class HarvestForecasterTest {
  private static final LocalDate MONDAY = LocalDate.of(2026, 12, 28);

  @Test
  void forecastStopsAtMissingWeekAndIgnoresCurrentAndOlderObservations() {
    var totals = weeklyTotals(40, index -> 10);
    totals.remove(MONDAY.minusWeeks(4));
    totals.put(MONDAY, 500.0);
    var response = forecast(totals);
    assertThat(response.consecutiveWeeks()).isEqualTo(3);
    assertThat(response.requiredWeeks()).isEqualTo(4);
    assertThat(response.recentWeeklyAverage()).isNull();
    assertThat(response.weeks()).isEmpty();

    totals.remove(MONDAY.minusWeeks(1));
    assertThat(forecast(totals).consecutiveWeeks()).isZero();
    assertThat(forecast(Map.of()).weeks()).isEmpty();
  }

  @Test
  void forecastIncludesExplicitZerosAndCrossesYearBoundaryWithoutUsingPartialWeek() {
    var totals = weeklyTotals(4, index -> index * 10);
    totals.put(MONDAY, 999.0);
    var response = forecast(totals);
    assertThat(response.historyThrough()).isEqualTo(LocalDate.of(2026, 12, 27));
    assertThat(response.recentWeeklyAverage()).isEqualTo(15.0);
    assertThat(response.weeks()).hasSize(7);
    for (int i = 0; i < 7; i++) {
      var week = response.weeks().get(i);
      assertThat(week.weekStart()).isEqualTo(MONDAY.plusWeeks(i));
      assertThat(week.weekEnd()).isEqualTo(MONDAY.plusWeeks(i).plusDays(6));
      assertThat(week.quantity()).isEqualTo(15.0);
      assertThat(week.method()).isEqualTo(Method.MOVING_AVERAGE);
      assertThat(week.mae()).isNull();
      assertThat(week.validationWeeks()).isZero();
    }
  }

  @Test
  void forecastEvaluatesEachHorizonWithOnlyEarlierData() {
    var weeks = forecast(weeklyTotals(104, index -> index)).weeks();
    for (int i = 0; i < 7; i++) {
      var week = weeks.get(i);
      assertThat(week.method()).isEqualTo(Method.LAST_WEEK);
      assertThat(week.quantity()).isEqualTo(103.0);
      assertThat(week.mae()).isCloseTo(i + 1.0, org.assertj.core.data.Offset.offset(1e-10));
      assertThat(week.validationWeeks()).isEqualTo(50);
    }
  }

  @Test
  void forecastRequiresEightComparableTargetsPerHorizonAndPrefersMeanOnTies() {
    var weeks = forecast(weeklyTotals(12, index -> 0)).weeks();
    assertThat(weeks.get(0).method()).isEqualTo(Method.MOVING_AVERAGE);
    assertThat(weeks.get(0).mae()).isZero();
    assertThat(weeks.get(1).mae()).isNull();
    assertThat(weeks.get(1).validationWeeks()).isZero();
  }

  @Test
  void forecastUsesSeasonalWindowOnlyWithEnoughHistoryForEveryValidationTarget() {
    var totals = weeklyTotals(62, index -> (index % 52) * 5);
    var weeks = forecast(totals).weeks();
    for (int i = 0; i < 7; i++) {
      var week = weeks.get(i);
      assertThat(week.method()).isEqualTo(Method.SEASONAL_AVERAGE);
      assertThat(week.mae()).isZero();
      assertThat(week.quantity()).isEqualTo(50.0 + 5 * i);
    }
    totals.remove(MONDAY.minusWeeks(62));
    assertThat(forecast(totals).weeks()).noneMatch(week -> week.method() == Method.SEASONAL_AVERAGE);
  }

  @Test
  void forecastLearnsRepeatingPatternsWithoutPredictingRecursively() {
    var totals = weeklyTotals(48, index -> (index % 3) * 30);
    var weeks = forecast(totals).weeks();
    for (int i = 0; i < 7; i++) {
      var week = weeks.get(i);
      assertThat(week.method()).isEqualTo(i % 3 == 2 ? Method.LAST_WEEK : Method.KNN);
      assertThat(week.mae()).isZero();
      assertThat(week.quantity()).isEqualTo((i % 3) * 30.0);
    }
    assertThat(forecast(totals).weeks()).isEqualTo(weeks);
  }

  private static HarvestForecastResponse forecast(Map<LocalDate, Double> totals) {
    return HarvestForecaster.forecast(1L, "Banano", "kg", MONDAY.minusDays(1), totals);
  }

  private static Map<LocalDate, Double> weeklyTotals(int count, IntToDoubleFunction quantity) {
    var totals = new HashMap<LocalDate, Double>();
    for (int i = 0; i < count; i++) {
      totals.put(MONDAY.minusWeeks(count - i), quantity.applyAsDouble(i));
    }
    return totals;
  }
}
