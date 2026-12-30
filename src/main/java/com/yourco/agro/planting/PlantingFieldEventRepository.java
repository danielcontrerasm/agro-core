package com.yourco.agro.planting;

import com.yourco.agro.events.entity.FieldEvent;
import org.springframework.data.repository.Repository;

/** Records the field event that documents each planting workday. */
interface PlantingFieldEventRepository extends Repository<FieldEvent, Long> {
  FieldEvent saveAndFlush(FieldEvent event);
}
