package com.yourco.agro.tasks;

import jakarta.validation.Valid;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/v1/tasks")
public class TaskController {
  private final TaskService tasks;

  public TaskController(TaskService tasks) { this.tasks = tasks; }

  @GetMapping
  public List<TaskDtos.Task> list(@RequestParam(required = false) Long farmId) { return tasks.list(farmId); }

  @GetMapping("/assignees")
  @Operation(summary = "Listar los identificadores y nombres de posibles responsables en la finca")
  public List<TaskDtos.Assignee> listAssignees(@RequestParam long farmId) {
    return tasks.listAssignees(farmId);
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public TaskDtos.Task create(@Valid @RequestBody TaskDtos.CreateRequest request) { return tasks.create(request); }

  @PatchMapping("/{id}")
  @Operation(summary = "Actualizar una tarea", description = "Una tarea de plan de siembra requiere una jornada "
    + "antes de revisión o finalización. Tras el cierre solo se puede completar una revisión con jornada. "
    + "Las transiciones incompatibles con el plan devuelven 409.")
  public TaskDtos.Task update(@PathVariable Long id, @Valid @RequestBody TaskDtos.UpdateRequest request) {
    return tasks.update(id, request);
  }

  @GetMapping("/{id}/changes")
  @Operation(summary = "Consultar las reprogramaciones y la cancelación de una tarea")
  public TaskDtos.ChangeHistory listChanges(@PathVariable Long id) { return tasks.listChanges(id); }

  @PostMapping("/{id}/changes")
  @Operation(summary = "Cambiar fecha, hora, responsable o ubicación de una tarea", description = "Requiere un rol "
    + "agronómico, un motivo y una tarea pendiente, en curso o bloqueada. Una versión vencida, una tarea cancelada o "
    + "una que pertenece a un plan, una resiembra o una visita devuelve 409.")
  public TaskDtos.Task replan(@PathVariable Long id, @Valid @RequestBody TaskDtos.ReplanRequest request) {
    return tasks.replan(id, request);
  }

  @PostMapping("/{id}/cancel")
  @Operation(summary = "Cancelar una tarea con motivo", description = "Aplica las mismas condiciones que la "
    + "reprogramación. La cancelación es definitiva.")
  public TaskDtos.Task cancel(@PathVariable Long id, @Valid @RequestBody TaskDtos.CancelRequest request) {
    return tasks.cancel(id, request);
  }
}
