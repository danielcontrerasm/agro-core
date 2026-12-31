package com.yourco.agro.monitoring;

import com.yourco.agro.farm.FarmBusinessDate;
import com.yourco.agro.persistence.JpaSql;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mockStatic;

@SpringBootTest
@Transactional
class HarvestForecastIssuePostgresTest {
  private static final LocalDate MONDAY = LocalDate.of(2026, 1, 5);

  @Autowired JpaSql queries;
  @Autowired HarvestForecastService service;
  private long farmId;
  private long fieldId;

  @BeforeEach
  void createFarm() {
    farmId = queries.insert("INSERT INTO farm(name) VALUES ('Finca con pronósticos')");
    fieldId = queries.insert("""
      INSERT INTO field(farm_id, name, geom)
      VALUES (?, 'Campo QA', ST_MakeEnvelope(-74.11, 10.5, -74.1, 10.51, 4326))
      """, farmId);
  }

  @Test
  void issueForecastStoresSevenWeeksWithoutASessionAndLeavesMissingValidationNull() {
    harvestWeeks(40, 80, 120, 160);

    assertThat(issueOn(MONDAY.plusDays(2))).isEqualTo(7);

    var weeks = storedWeeks();
    assertThat(weeks).extracting(week -> week.get("horizon")).containsExactly(1, 2, 3, 4, 5, 6, 7);
    assertThat(weeks).allSatisfy(week -> {
      assertThat(week.get("quantity")).isEqualTo(100.0);
      assertThat(week.get("method")).isEqualTo("MOVING_AVERAGE");
      assertThat(week.get("selection_mae")).isNull();
      assertThat(week.get("validation_weeks")).isEqualTo(0);
      assertThat(week.get("consecutive_weeks")).isEqualTo(4);
      assertThat(week.get("forecaster_version")).isEqualTo(HarvestForecaster.VERSION);
      assertThat(JpaSql.convert(week.get("history_through"), LocalDate.class)).isEqualTo(MONDAY.minusDays(1));
      assertThat(week.get("issued_at")).isNotNull();
    });
  }

  @Test
  void issueForecastStoresTheSelectionErrorOnlyForHorizonsWithValidation() {
    harvestWeeks(10, 10, 10, 10, 10, 10, 10, 10, 10, 10, 10, 10);

    issueOn(MONDAY);

    var weeks = storedWeeks();
    assertThat(weeks.get(0).get("selection_mae")).isEqualTo(0.0);
    assertThat(weeks.get(0).get("validation_weeks")).isEqualTo(8);
    assertThat(weeks.get(1).get("selection_mae")).isNull();
    assertThat(weeks.get(1).get("validation_weeks")).isEqualTo(0);
  }

  @Test
  void issueForecastKeepsTheFirstIssueAfterALateHarvestAndIssuesAgainNextWeek() {
    harvestWeeks(40, 80, 120, 160);
    issueOn(MONDAY);
    harvest("Banano", "kg", MONDAY.minusDays(2), 400);

    assertThat(issueOn(MONDAY.plusDays(1))).isZero();
    assertThat(storedWeeks()).hasSize(7).allSatisfy(week -> assertThat(week.get("quantity")).isEqualTo(100.0));

    harvest("Banano", "kg", MONDAY, 200);
    assertThat(issueOn(MONDAY.plusWeeks(1))).isEqualTo(7);
    assertThat(storedWeeks()).hasSize(14);
  }

  @Test
  void issueForecastStoresNothingWithoutFourConsecutiveWeeks() {
    harvestWeeks(80, 120, 160);

    assertThat(issueOn(MONDAY)).isZero();
    assertThat(storedWeeks()).isEmpty();
  }

  @Test
  void issueForecastIgnoresTheUnfinishedWeekAndLaterHarvests() {
    harvestWeeks(40, 80, 120, 160);
    harvest("Banano", "kg", MONDAY, 5);
    harvest("Banano", "kg", MONDAY.plusWeeks(1), 900);

    assertThat(issueOn(MONDAY.plusDays(6))).isEqualTo(7);

    assertThat(storedWeeks()).allSatisfy(week -> {
      assertThat(week.get("quantity")).isEqualTo(100.0);
      assertThat(week.get("consecutive_weeks")).isEqualTo(4);
      assertThat(JpaSql.convert(week.get("history_through"), LocalDate.class)).isEqualTo(MONDAY.minusDays(1));
    });
  }

  @Test
  void findSeriesGroupsSpellingsAndSkipsUnknownCropsAndOlderHarvests() {
    var lastWeek = MONDAY.minusDays(1);
    harvest("Banano", "kg", lastWeek, 10);
    harvest(" BANANA ", "KG", lastWeek, 10);
    harvest("platano", "cajas", MONDAY.minusWeeks(1), 0);
    harvest("Piña", "kg", lastWeek, 10);
    harvest("Banano", "t", MONDAY.minusWeeks(1).minusDays(1), 10);
    harvest("Banano", "lb", MONDAY, 10);

    var series = on(MONDAY, service::findSeriesHarvestedLastWeek);

    assertThat(series).filteredOn(item -> item.farmId() == farmId).containsExactlyInAnyOrder(
      new HarvestSeries(farmId, HarvestCrop.BANANA, "kg"), new HarvestSeries(farmId, HarvestCrop.PLANTAIN, "cajas"));
  }

  @Test
  void deletingAFarmDeletesItsIssuedForecasts() {
    harvestWeeks(40, 80, 120, 160);
    issueOn(MONDAY);

    queries.execute("DELETE FROM farm WHERE id = ?", farmId);

    assertThat(storedWeeks()).isEmpty();
  }

  @Test
  void databaseRejectsAForecastThatDoesNotEndOnSunday() {
    assertThatThrownBy(() -> insertForecast(MONDAY, 10.0, null, 0))
      .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("history_through_check");
  }

  @Test
  void databaseRejectsAnUndefinedQuantity() {
    assertThatThrownBy(() -> insertForecast(MONDAY.minusDays(1), Double.NaN, null, 0))
      .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("quantity_check");
  }

  @Test
  void databaseRejectsAnErrorWithoutValidationWeeks() {
    assertThatThrownBy(() -> insertForecast(MONDAY.minusDays(1), 10.0, 0.0, 0))
      .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("harvest_forecast_check");
  }

  private void insertForecast(LocalDate historyThrough, double quantity, Double mae, int validationWeeks) {
    queries.execute("""
      INSERT INTO harvest_forecast(farm_id, crop, yield_unit, history_through, horizon, quantity, method,
        selection_mae, validation_weeks, consecutive_weeks, forecaster_version)
      VALUES (?, 'BANANA', 'kg', ?, 1, ?, 'MOVING_AVERAGE', ?, ?, 4, 'qa')
      """, farmId, historyThrough, quantity, mae, validationWeeks);
  }

  private int issueOn(LocalDate today) {
    return on(today, () -> service.issueForecast(new HarvestSeries(farmId, HarvestCrop.BANANA, "kg")));
  }

  private static <T> T on(LocalDate today, Supplier<T> action) {
    try (var calendar = mockStatic(FarmBusinessDate.class)) {
      calendar.when(FarmBusinessDate::today).thenReturn(today);
      return action.get();
    }
  }

  /** One harvest per closed week, oldest first. */
  private void harvestWeeks(double... quantities) {
    for (int i = 0; i < quantities.length; i++) {
      harvest("Banano", "kg", MONDAY.minusWeeks(quantities.length - i), quantities[i]);
    }
  }

  private void harvest(String crop, String unit, LocalDate date, double quantity) {
    queries.execute("""
      INSERT INTO crop_monitoring_record
        (field_id, record_type, recorded_at, created_by_user_id, actual_harvest_date, crop, yield_unit, harvested_quantity)
      VALUES (?, 'HARVEST', now(), 1, ?, ?, ?, ?)
      """, fieldId, date, crop, unit, quantity);
  }

  private List<Map<String, Object>> storedWeeks() {
    return queries.rows("SELECT * FROM harvest_forecast WHERE farm_id = ? ORDER BY history_through, horizon", farmId);
  }
}
