package com.yourco.agro.monitoring;

import com.yourco.agro.persistence.JpaSql;
import org.springframework.stereotype.Repository;

@Repository
public class HarvestForecastRepository {
  private final JpaSql queries;

  public HarvestForecastRepository(JpaSql queries) {
    this.queries = queries;
  }

  /** Stores the weeks not issued yet and returns how many were added. Issued rows are left untouched. */
  int saveIfAbsent(HarvestSeries series, HarvestForecastResponse forecast, String forecasterVersion) {
    int saved = 0;
    for (int i = 0; i < forecast.weeks().size(); i++) {
      var week = forecast.weeks().get(i);
      saved += queries.execute("""
        INSERT INTO harvest_forecast(farm_id, crop, yield_unit, history_through, horizon, quantity, method,
          selection_mae, validation_weeks, consecutive_weeks, forecaster_version)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        ON CONFLICT (farm_id, crop, yield_unit, history_through, horizon, forecaster_version) DO NOTHING
        """, series.farmId(), series.crop().name(), series.yieldUnit(), forecast.historyThrough(), i + 1,
        week.quantity(), week.method().name(), week.mae(), week.validationWeeks(), forecast.consecutiveWeeks(),
        forecasterVersion);
    }
    return saved;
  }
}
