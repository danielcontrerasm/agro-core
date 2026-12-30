package com.yourco.agro.monitoring;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class HarvestForecastJob {
  private static final Logger log = LoggerFactory.getLogger(HarvestForecastJob.class);
  private final HarvestForecastService service;

  public HarvestForecastJob(HarvestForecastService service) {
    this.service = service;
  }

  // Skips Monday so weekend harvests can still be entered. The other days recover an issue missed on Tuesday.
  @Scheduled(cron = "${agro.harvest.forecast.cron:0 30 2 * * TUE-SUN}", zone = "America/Bogota")
  public void issueForecasts() {
    int saved = 0;
    for (var series : service.findSeriesHarvestedLastWeek()) {
      try {
        saved += service.issueForecast(series);
      } catch (RuntimeException exception) {
        log.warn("No se pudo guardar el pronóstico de cosecha de {}", series, exception);
      }
    }
    if (saved > 0) {
      log.info("Pronósticos semanales de cosecha guardados: {}", saved);
    }
  }
}
