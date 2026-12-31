package com.yourco.agro.planting;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import static com.yourco.agro.planting.PreparationDtos.*;

@RestController
@RequestMapping("/api/v1/planting/cycles/{id}/preparation-task")
public class PreparationTaskController {
  private final PreparationTaskService preparations;

  public PreparationTaskController(PreparationTaskService preparations) {
    this.preparations = preparations;
  }

  @GetMapping
  @Operation(summary = "Consultar la tarea de preparación de un ciclo y las reglas del calendario que pueden fijarla")
  public Preparation preparation(@PathVariable long id) {
    return preparations.findPreparation(id);
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "Generar la tarea de preparación desde el calendario", description = "Requiere ADMIN, SUPERVISOR "
    + "o AGRONOMIST. Un ciclo admite una sola tarea. Repetir los mismos datos la devuelve y otros datos devuelven 409. "
    + "Un ciclo cerrado, cancelado o con siembra iniciada también devuelve 409.")
  public PreparationTask schedule(@PathVariable long id, @Valid @RequestBody PreparationRequest request) {
    return preparations.schedule(id, request);
  }
}
