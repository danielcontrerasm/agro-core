package com.yourco.agro.monitoring;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;

interface HarvestForecastRepository extends Repository<HarvestForecast, Long> {
  /** Stores the weeks not issued yet and returns how many were added. Issued rows are left untouched. */
  default int saveIfAbsent(HarvestSeries series, HarvestForecastResponse forecast, String forecasterVersion) {
    int saved = 0;
    for (int i = 0; i < forecast.weeks().size(); i++) {
      var week = forecast.weeks().get(i);
      saved += insertIfAbsent(series.farmId(), series.crop().name(), series.yieldUnit(), forecast.historyThrough(), i + 1,
        week.quantity(), week.method().name(), week.mae(), week.validationWeeks(), forecast.consecutiveWeeks(),
        forecasterVersion);
    }
    return saved;
  }

  @Modifying
  @Query("""
    insert into HarvestForecast (farmId, crop, yieldUnit, historyThrough, horizon, quantity, method,
      selectionMae, validationWeeks, consecutiveWeeks, forecasterVersion)
    values (:farmId, :crop, :yieldUnit, :historyThrough, :horizon, :quantity, :method,
      :selectionMae, :validationWeeks, :consecutiveWeeks, :forecasterVersion)
    on conflict (farmId, crop, yieldUnit, historyThrough, horizon, forecasterVersion) do nothing
    """)
  int insertIfAbsent(@Param("farmId") Long farmId, @Param("crop") String crop, @Param("yieldUnit") String yieldUnit,
                     @Param("historyThrough") LocalDate historyThrough, @Param("horizon") Integer horizon,
                     @Param("quantity") Double quantity, @Param("method") String method,
                     @Param("selectionMae") Double selectionMae, @Param("validationWeeks") Integer validationWeeks,
                     @Param("consecutiveWeeks") Integer consecutiveWeeks,
                     @Param("forecasterVersion") String forecasterVersion);
}
