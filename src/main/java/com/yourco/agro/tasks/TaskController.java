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
}
