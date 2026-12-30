package com.yourco.agro.planting;

import com.yourco.agro.auth.FarmAccess;
import com.yourco.agro.tasks.TaskDtos;
import com.yourco.agro.tasks.TaskService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.Optional;
import java.util.Set;

import static com.yourco.agro.planting.ResowingDtos.*;

@Service
public class ResowingService {
  private final ResowingRepository resowings;
  private final PlantingEstablishmentCheckRepository checks;
  private final CropCycleRepository cycles;
  private final PlantingMaterialLotRepository materialLots;
  private final PlantingTaskRepository farmTasks;
  private final FarmAccess access;
  private final TaskService tasks;

  ResowingService(ResowingRepository resowings, PlantingEstablishmentCheckRepository checks, CropCycleRepository cycles,
                  PlantingMaterialLotRepository materialLots, PlantingTaskRepository farmTasks, FarmAccess access,
                  TaskService tasks) {
    this.resowings = resowings;
    this.checks = checks;
    this.cycles = cycles;
    this.materialLots = materialLots;
    this.farmTasks = farmTasks;
    this.access = access;
    this.tasks = tasks;
  }

  @Transactional
  public Resowing schedule(long checkId, ScheduleRequest request) {
    var check = requireCheck(checkId);
    access.requireAgronomic(check.farmId());
    var cycle = lockCycle(check.cycleId());
    var existing = resowings.findByCheck(checkId);
    if (existing.isPresent()) {
      var previous = existing.get().toResowing();
      if (previous.materialLotId() != request.materialLotId() || previous.plannedPlants() != request.plannedPlants()
        || previous.responsibleId() != request.responsibleId() || !previous.scheduledOn().equals(request.scheduledOn())) {
        throw conflict("El control ya tiene una tarea de resiembra con otros datos");
      }
      return previous;
    }
    requireOpenCycle(cycle.status());
    if (check.rowId() == null) {
      throw bad("El control de mortalidad debe identificar un surco");
    }
    if (request.scheduledOn().isBefore(check.checkedOn())) {
      throw bad("La fecha prevista de resiembra debe ser igual o posterior al control");
    }
    if (request.plannedPlants() > check.deadPlants() - check.replacedPlants()) {
      throw bad("La cantidad prevista supera las plantas muertas pendientes de reposición en el control");
    }
    var lot = lockFarmLot(request.materialLotId(), check.farmId());
    if (lot.isEmpty() || !lot.get().canUseFor(check.farmId(), cycle)) {
      throw bad("El lote de material debe estar aceptado, pertenecer a la finca y corresponder al cultivo y variedad del ciclo");
    }
    var balance = requireBalance(request.materialLotId());
    if (balance.available().compareTo(BigDecimal.valueOf(request.plannedPlants())) < 0) {
      throw conflict("El saldo libre del lote es insuficiente para programar la resiembra");
    }
    String rowLabel = check.rowCode().length() <= 120 ? check.rowCode() : "#" + check.rowId();
    var task = tasks.create(new TaskDtos.CreateRequest(check.farmId(), null, check.blockId(), request.responsibleId(),
      "Resiembra · surco " + rowLabel, TaskDtos.Activity.planting, request.scheduledOn(), LocalTime.of(7, 0),
      TaskDtos.Priority.Media, "Reponer " + request.plannedPlants() + " plantas en el surco " + rowLabel
      + " con el lote de material #" + request.materialLotId() + ". Control de mortalidad #" + checkId + "."));
    var resowing = new PlantingResowing();
    resowing.setCheckId(checkId);
    resowing.setTaskId(Long.parseLong(task.id()));
    resowing.setMaterialLotId(request.materialLotId());
    resowing.setPlannedPlants(request.plannedPlants());
    resowing.setStatus(Status.SCHEDULED.name());
    resowing.setCreatedBy(access.userId());
    return requireResowing(resowings.saveAndFlush(resowing).getId());
  }

  @Transactional
  public Resowing execute(long id, ExecutionRequest request) {
    var check = requireResowingCheck(id);
    access.require(check.farmId(), false);
    var cycle = lockCycle(check.cycleId());
    var resowing = requireResowing(id);
    if (resowing.responsibleId() != access.userId()) {
      access.requireAgronomic(check.farmId());
    }
    if (resowing.executedOn() != null) {
      if (!resowing.executedOn().equals(request.executedOn()) || !resowing.replantedPlants().equals(request.replantedPlants())) {
        throw conflict("La resiembra ya se ejecutó con otra fecha o cantidad");
      }
      return resowing;
    }
    requireOpenCycle(cycle.status());
    String taskStatus = farmTasks.lockStatus(resowing.taskId()).orElse(null);
    if (resowing.status() != Status.SCHEDULED || !Set.of("pending", "progress").contains(taskStatus)) {
      throw conflict("La tarea de resiembra debe estar pendiente o en progreso");
    }
    if (request.executedOn().isBefore(check.checkedOn())) {
      throw bad("La fecha de ejecución debe ser igual o posterior al control de mortalidad");
    }
    if (request.replantedPlants() > resowing.plannedPlants()) {
      throw bad("Las plantas resembradas no pueden superar la cantidad reservada");
    }
    var lot = lockFarmLot(resowing.materialLotId(), check.farmId());
    if (lot.isEmpty() || !lot.get().canUseFor(check.farmId(), cycle)) {
      throw conflict("El lote de material no está aceptado o no es compatible con el ciclo");
    }
    resowings.recordExecution(resowing.id(), request.executedOn(), request.replantedPlants(), access.userId());
    farmTasks.updateStatus(resowing.taskId(), "review");
    return requireResowing(id);
  }

  @Transactional(readOnly = true)
  public Resowing get(long id) {
    var check = requireResowingCheck(id);
    access.require(check.farmId(), false);
    return requireResowing(id);
  }

  @Transactional
  public Resowing verify(long id, VerificationRequest request) {
    var check = requireResowingCheck(id);
    access.requireAgronomic(check.farmId());
    cycles.lockCycleId(check.cycleId());
    var resowing = requireResowing(id);
    if (resowing.status() == Status.VERIFIED) {
      if (!resowing.verifiedOn().equals(request.verifiedOn()) || !resowing.establishedPlants().equals(request.establishedPlants())) {
        throw conflict("La resiembra ya se verificó con otra fecha o cantidad");
      }
      return resowing;
    }
    if (resowing.status() != Status.EXECUTED) {
      throw conflict("Registra la ejecución de la resiembra antes de verificar el prendimiento");
    }
    if (request.verifiedOn().isBefore(resowing.executedOn())) {
      throw bad("La fecha de verificación debe ser igual o posterior a la resiembra");
    }
    if (request.establishedPlants() > resowing.replantedPlants()) {
      throw bad("Las plantas que prendieron no pueden superar las plantas resembradas");
    }
    resowings.recordVerification(resowing.id(), request.verifiedOn(), request.establishedPlants(), access.userId());
    farmTasks.updateStatus(resowing.taskId(), "completed");
    return requireResowing(id);
  }

  private PlantingEstablishmentCheckRepository.MortalityCheck requireCheck(long checkId) {
    return checks.findMortalityCheck(checkId)
      .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Control de mortalidad no encontrado"));
  }

  private PlantingEstablishmentCheckRepository.MortalityCheck requireResowingCheck(long resowingId) {
    long checkId = resowings.findCheckId(resowingId)
      .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Resiembra no encontrada"));
    return requireCheck(checkId);
  }

  private Resowing requireResowing(long resowingId) {
    return resowings.findResowing(resowingId).orElseThrow().toResowing();
  }

  private PlantingMaterial.Cycle lockCycle(long cycleId) {
    return PlantingMaterial.Cycle.from(cycles.lockCycle(cycleId).orElseThrow());
  }

  private Optional<PlantingMaterial.Lot> lockFarmLot(long lotId, long farmId) {
    return materialLots.lockFarmLot(lotId, farmId).map(PlantingMaterial.Lot::from);
  }

  private PlantingMaterialLotRepository.MaterialBalance requireBalance(long lotId) {
    return materialLots.findBalance(lotId).orElseThrow().toBalance();
  }

  private void requireOpenCycle(String cycleStatus) {
    if (Set.of("CLOSED", "CANCELED").contains(cycleStatus)) {
      throw conflict("El ciclo de siembra está cerrado o cancelado");
    }
  }

  private ResponseStatusException bad(String message) {
    return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
  }

  private ResponseStatusException conflict(String message) {
    return new ResponseStatusException(HttpStatus.CONFLICT, message);
  }
}
