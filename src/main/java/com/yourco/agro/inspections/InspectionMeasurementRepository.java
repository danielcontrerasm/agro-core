package com.yourco.agro.inspections;

import com.yourco.agro.inspections.InspectionMeasurementDtos.Measurement;
import com.yourco.agro.inspections.InspectionMeasurementDtos.ObservationUnit;
import com.yourco.agro.inspections.InspectionMeasurementDtos.ValueUnit;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface InspectionMeasurementRepository extends JpaRepository<InspectionMeasurement, Long> {
  @Query("""
    select new com.yourco.agro.inspections.InspectionMeasurementRepository$MeasurementView(m.id, m.inspectionId,
      m.unit, m.observedAmount, m.evaluatedAmount, m.pendingTraps, m.method, i.inspectedAt, m.createdByUserId, u.name)
    from InspectionMeasurement m join PhytosanitaryInspection i on i.id = m.inspectionId
    join AppUser u on u.id = m.createdByUserId
    where m.inspectionId = :inspectionId order by m.id
    """)
  List<MeasurementView> findViews(@Param("inspectionId") Long inspectionId);

  record MeasurementView(Long id, Long inspectionId, ObservationUnit unit, BigDecimal observedAmount,
                         BigDecimal evaluatedAmount, Integer pendingTraps, String method, Instant measuredAt,
                         Long createdByUserId, String authorName) {
    Measurement toMeasurement() {
      boolean isTrap = unit == ObservationUnit.TRAPS;
      Double value = null;
      if (observedAmount != null && evaluatedAmount != null) {
        value = observedAmount.doubleValue() * (isTrap ? 1 : 100) / evaluatedAmount.doubleValue();
      }
      return new Measurement(id, inspectionId, unit, observedAmount, evaluatedAmount, pendingTraps, value,
        isTrap ? ValueUnit.CAPTURES_PER_TRAP : ValueUnit.PERCENT, method, measuredAt, createdByUserId, authorName);
    }
  }
}
