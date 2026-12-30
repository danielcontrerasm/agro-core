package com.yourco.agro.irrigation;

import com.yourco.agro.events.entity.FieldEvent;
import org.springframework.data.jpa.repository.JpaRepository;

interface IrrigationEventRepository extends JpaRepository<FieldEvent, Long> {
}
