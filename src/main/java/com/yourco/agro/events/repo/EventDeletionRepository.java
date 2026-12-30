package com.yourco.agro.events.repo;

import com.yourco.agro.events.entity.FieldEvent;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

/** Locks a field event and reads the records that keep it from being deleted. */
public interface EventDeletionRepository extends Repository<FieldEvent, Long> {
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select e.legacyObservationVersion from FieldEvent e where e.id = :eventId")
  Optional<Long> lockObservationVersion(@Param("eventId") Long eventId);

  @Query("select count(*) from IrrigationExecution x where x.eventId = :eventId")
  long countIrrigationExecutions(@Param("eventId") Long eventId);

  @Query("select count(*) from FertilizationApplication a where a.eventId = :eventId")
  long countFertilizationApplications(@Param("eventId") Long eventId);
}
