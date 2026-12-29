package com.yourco.agro.planting;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;

import static com.yourco.agro.planting.ResowingDtos.*;

@RestController
@RequestMapping("/api/v1/planting")
public class ResowingController {
  private final ResowingService resowings;

  public ResowingController(ResowingService resowings) {
    this.resowings = resowings;
  }

  @PostMapping("/establishment-checks/{checkId}/resowings")
  @Operation(summary = "Programar una resiembra y reservar material para un control de mortalidad",
    description = "Un control localizado en surco admite una sola tarea. Repetir los mismos datos devuelve esa resiembra.",
    responses = @ApiResponse(responseCode = "201", description = "Resiembra con su URL en Location"))
  public ResponseEntity<Resowing> schedule(@PathVariable long checkId, @Valid @RequestBody ScheduleRequest request) {
    var resowing = resowings.schedule(checkId, request);
    return ResponseEntity.created(URI.create("/api/v1/planting/resowings/" + resowing.id())).body(resowing);
  }

  @GetMapping("/resowings/{id}")
  @Operation(summary = "Consultar el estado de una resiembra de la finca")
  public Resowing get(@PathVariable long id) {
    return resowings.get(id);
  }

  @PostMapping("/resowings/{id}/execution")
  @Operation(summary = "Registrar las plantas resembradas", description = "Consume el material utilizado, libera el sobrante "
    + "y envía la tarea a revisión. Un reintento idéntico conserva el registro. Si el lote dejó de ser compatible "
    + "o el ciclo se cerró, una ejecución nueva devuelve 409.")
  public Resowing execute(@PathVariable long id, @Valid @RequestBody ExecutionRequest request) {
    return resowings.execute(id, request);
  }

  @PostMapping("/resowings/{id}/verification")
  @Operation(summary = "Verificar cuántas plantas prendieron", description = "Admite desde cero hasta la cantidad resembrada y completa la tarea. Un reintento idéntico conserva el resultado.")
  public Resowing verify(@PathVariable long id, @Valid @RequestBody VerificationRequest request) {
    return resowings.verify(id, request);
  }
}
