package com.yourco.agro.fertilization;

import com.yourco.agro.events.entity.FieldEvent;
import org.springframework.data.repository.Repository;

/** Records the field events created by fertilizer applications. */
interface FertilizationEventRepository extends Repository<FieldEvent, Long> {
  FieldEvent saveAndFlush(FieldEvent event);
}
