package com.yourco.agro.irrigation;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

interface IrrigationMeasurementRepository extends JpaRepository<IrrigationMeasurement, Long>,
  InsertedRecordReload<IrrigationMeasurement> {
  List<IrrigationMeasurement> findBySectorIdOrderByRecordedAtDescIdDesc(Long sectorId, Limit limit);
}
