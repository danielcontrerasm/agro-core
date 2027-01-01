package com.yourco.agro.planting;

import io.swagger.v3.oas.annotations.Operation;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/planting/cycles")
public class CycleTimelineController {
  private final CycleTimelineService timelines;

  public CycleTimelineController(CycleTimelineService timelines) {
    this.timelines = timelines;
  }

  @GetMapping("/{id}/timeline")
  @Operation(summary = "Consultar el historial de un ciclo", description = "Reúne cambios, aprobaciones, decisiones y "
    + "trabajo de campo desde los registros existentes, del más reciente al más antiguo según su momento de registro. "
    + "Los pasos de resiembra que solo conservan su fecha de campo se ubican al final de ese día.")
  public List<CycleTimelineDtos.TimelineEntry> timeline(@PathVariable long id) {
    return timelines.findTimeline(id);
  }
}
