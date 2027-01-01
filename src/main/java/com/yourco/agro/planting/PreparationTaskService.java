package com.yourco.agro.planting;

import com.yourco.agro.auth.FarmAccess;
import com.yourco.agro.tasks.TaskDtos;
import com.yourco.agro.tasks.TaskService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Set;

import static com.yourco.agro.planting.PreparationDtos.*;

/** Schedules the land preparation of a cycle from the lead days of its regional calendar. */
@Service
public class PreparationTaskService {
  private final FarmAccess access;
  private final CropCycleRepository cycles;
  private final PlantingCalendarService calendars;
  private final PreparationTaskRepository preparations;
  private final TaskService tasks;

  PreparationTaskService(FarmAccess access, CropCycleRepository cycles, PlantingCalendarService calendars,
                         PreparationTaskRepository preparations, TaskService tasks) {
    this.access = access;
    this.cycles = cycles;
    this.calendars = calendars;
    this.preparations = preparations;
    this.tasks = tasks;
  }

  @Transactional(readOnly = true)
  public Preparation findPreparation(long cycleId) {
    long farmId = requireFarmId(cycleId);
    access.require(farmId, false);
    var cycle = cycles.findById(cycleId).orElseThrow(this::notFound);
    return new Preparation(preparations.findCycleTask(cycleId).orElse(null), findOptions(farmId, cycle));
  }

  @Transactional
  public PreparationTask schedule(long cycleId, PreparationRequest request) {
    long farmId = requireFarmId(cycleId);
    access.requireAgronomic(farmId);
    var cycle = cycles.lockCycle(cycleId).orElseThrow(this::notFound);
    var existing = preparations.findCycleTask(cycleId);
    if (existing.isPresent()) {
      var task = existing.get();
      if (!request.calendarId().equals(task.calendarId()) || request.responsibleId() != task.responsibleId()) {
        throw conflict("El ciclo ya tiene una tarea de preparación con otros datos");
      }
      return task;
    }
    if (Set.of("CLOSED", "CANCELED").contains(cycle.getStatus())) {
      throw conflict("El ciclo de siembra está cerrado o cancelado");
    }
    if (cycle.getPlantedOn() != null) {
      throw conflict("La siembra del ciclo ya comenzó");
    }
    var option = findOptions(farmId, cycle).stream().filter(item -> item.calendarId() == request.calendarId()).findFirst()
      .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
        "La regla del calendario no aplica al ciclo o no define días de preparación"));
    String plantingStart = cycle.getPlannedPlantingFrom().format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
    var task = tasks.create(new TaskDtos.CreateRequest(farmId, null, cycle.getBlockId(), request.responsibleId(),
      "Preparación del lote · " + cycle.getCode(), TaskDtos.Activity.planting, option.scheduledOn(), LocalTime.of(7, 0),
      TaskDtos.Priority.Media, "Preparar el lote para el ciclo " + cycle.getCode() + ". La siembra está prevista desde el "
      + plantingStart + ". La fecha sale del calendario «" + option.seasonName() + "», con "
      + option.preparationLeadDays() + " días de preparación."));
    preparations.saveAndFlush(new PlantingPreparationTask(cycleId, Long.valueOf(task.id()), option.calendarId(),
      option.seasonName(), option.preparationLeadDays(), cycle.getPlannedPlantingFrom(), access.userId()));
    return preparations.findCycleTask(cycleId).orElseThrow();
  }

  private List<PreparationOption> findOptions(long farmId, CropCycle cycle) {
    return calendars.findCycleRules(farmId, cycle).stream()
      .filter(rule -> rule.preparationLeadDays() > 0)
      .map(rule -> new PreparationOption(rule.id(), rule.seasonName(), rule.preparationLeadDays(),
        cycle.getPlannedPlantingFrom().minusDays(rule.preparationLeadDays())))
      .toList();
  }

  private long requireFarmId(long cycleId) {
    return access.blockFarm(cycles.findBlockId(cycleId).orElseThrow(this::notFound));
  }

  private ResponseStatusException notFound() {
    return new ResponseStatusException(HttpStatus.NOT_FOUND, "Registro no encontrado");
  }

  private ResponseStatusException conflict(String message) {
    return new ResponseStatusException(HttpStatus.CONFLICT, message);
  }
}
