package com.yourco.agro.analytics;

import com.yourco.agro.monitoring.CropMonitoringRecord;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.List;

interface FertilizerUsageRepository extends Repository<CropMonitoringRecord, Long> {
  // PostgreSQL casts DOUBLE PRECISION to NUMERIC through 15 significant digits (DBL_DIG).
  MathContext DOUBLE_TO_NUMERIC = new MathContext(15, RoundingMode.HALF_EVEN);

  @Query("""
    select r.quantity from CropMonitoringRecord r
    left join r.block b join Field f on f.id = coalesce(b.field.id, r.field.id)
    where f.farm.id = :farmId
      and r.recordType = com.yourco.agro.monitoring.MonitoringRecordType.FERTILIZER_APPLICATION
    """)
  List<Double> findMonitoredQuantities(@Param("farmId") Long farmId);

  @Query("""
    select coalesce(sum(a.quantity), 0) from FertilizationApplication a
    join FertilizationPlan p on p.id = a.planId join Block b on b.id = p.blockId join b.field f
    where f.farm.id = :farmId
    """)
  BigDecimal sumPlannedApplicationQuantity(@Param("farmId") Long farmId);

  /**
   * Adds monitoring records and plan applications as exact decimals. Each monitoring quantity is converted
   * the way PostgreSQL casts it to NUMERIC, so the total keeps the value and scale of the former SQL sum.
   */
  default BigDecimal sumAppliedQuantity(long farmId) {
    BigDecimal total = sumPlannedApplicationQuantity(farmId);
    for (Double quantity : findMonitoredQuantities(farmId)) {
      if (quantity != null) {
        total = total.add(toNumeric(quantity));
      }
    }
    return total;
  }

  private static BigDecimal toNumeric(double quantity) {
    BigDecimal value = new BigDecimal(quantity).round(DOUBLE_TO_NUMERIC).stripTrailingZeros();
    return value.scale() < 0 ? value.setScale(0) : value;
  }
}
