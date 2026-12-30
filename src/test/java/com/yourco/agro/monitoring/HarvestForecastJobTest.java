package com.yourco.agro.monitoring;

import org.junit.jupiter.api.Test;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;

import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class HarvestForecastJobTest {
  @Test
  void issueForecastsContinuesWithTheNextSeriesAfterAFailure() {
    var service = mock(HarvestForecastService.class);
    var failing = new HarvestSeries(1L, HarvestCrop.BANANA, "kg");
    var healthy = new HarvestSeries(2L, HarvestCrop.PLANTAIN, "cajas");
    when(service.findSeriesHarvestedLastWeek()).thenReturn(new LinkedHashSet<>(List.of(failing, healthy)));
    when(service.issueForecast(failing)).thenThrow(new IllegalStateException("fallo de prueba"));

    new HarvestForecastJob(service).issueForecasts();

    verify(service).issueForecast(healthy);
  }

  @Test
  void defaultScheduleSkipsMondayAndRetriesUntilSunday() throws NoSuchMethodException {
    var schedule = HarvestForecastJob.class.getMethod("issueForecasts").getAnnotation(Scheduled.class);
    var cron = CronExpression.parse(new StandardEnvironment().resolveRequiredPlaceholders(schedule.cron()));
    var sunday = LocalDateTime.of(2026, 1, 4, 2, 30);

    var tuesday = cron.next(sunday);
    assertThat(tuesday).isEqualTo(sunday.plusDays(2));
    assertThat(cron.next(tuesday)).isEqualTo(sunday.plusDays(3));
    assertThat(cron.next(sunday.plusDays(6))).isEqualTo(sunday.plusDays(7));
    assertThat(schedule.zone()).isEqualTo("America/Bogota");
  }
}
