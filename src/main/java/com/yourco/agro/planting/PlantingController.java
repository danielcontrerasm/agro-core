package com.yourco.agro.planting;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

import static com.yourco.agro.planting.PlantingDtos.*;

@RestController
@RequestMapping("/api/v1/planting")
public class PlantingController {
  private final PlantingService service;

  public PlantingController(PlantingService service) { this.service = service; }

  @GetMapping
  @Operation(summary = "Consultar los ciclos de una finca y su balance de siembra",
    description = "Cada ciclo incluye summary con área en hectáreas y plantas del plan aprobado, ejecución acumulada, "
      + "saldo por ejecutar y última muestra de establecimiento. Los lotes informan cantidades reservada, "
      + "consumida, física restante y disponible para otros planes.")
  public Map<String, Object> list(@RequestParam long farmId) { return service.list(farmId); }

  @PostMapping("/cycles")
  @ResponseStatus(HttpStatus.CREATED)
  public Map<String, Object> cycle(@Valid @RequestBody CycleRequest request) { return service.createCycle(request); }

  @PostMapping("/cycles/{id}/site-assessment")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "Evaluar el lote", description = "Requiere un ciclo abierto. Un ciclo cerrado o cancelado devuelve 409.")
  public Map<String, Object> siteAssessment(@PathVariable long id, @Valid @RequestBody SiteAssessmentRequest request) {
    return service.createSiteAssessment(id, request);
  }

  @PostMapping("/cycles/{id}/site-assessment/approve")
  @Operation(summary = "Aprobar la evaluación", description = "Un ciclo cerrado o cancelado devuelve 409.")
  public Map<String, Object> approveSite(@PathVariable long id, @Valid @RequestBody Decision request) {
    return service.decideSite(id, request, true);
  }

  @PostMapping("/cycles/{id}/site-assessment/reject")
  @Operation(summary = "Rechazar la evaluación", description = "Un ciclo cerrado o cancelado devuelve 409.")
  public Map<String, Object> rejectSite(@PathVariable long id, @Valid @RequestBody Decision request) {
    return service.decideSite(id, request, false);
  }

  @PostMapping("/material-lots")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "Recibir material vegetal", description = "Indica la variedad real del lote. Sin varietyId "
    + "se conserva el texto indicado. Un ciclo vinculado debe estar abierto y ser de la misma finca y cultivo. "
    + "Si el ciclo especifica variedad debe coincidir. Datos incompatibles devuelven 400 y un ciclo cerrado, 409.")
  public Map<String, Object> materialLot(@Valid @RequestBody MaterialLotRequest request) { return service.createMaterialLot(request); }

  @PostMapping("/material-lots/{id}/decision")
  @Operation(summary = "Decidir sobre material vegetal", description = "Si hay un ciclo vinculado y está cerrado o cancelado, devuelve 409.")
  public Map<String, Object> materialDecision(@PathVariable long id, @Valid @RequestBody MaterialDecision request) {
    return service.decideMaterial(id, request);
  }

  @PostMapping("/plans")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "Crear un plan de siembra", description = "El lote debe estar aceptado y corresponder a la "
    + "finca, al cultivo y, si está indicada, a la variedad del ciclo. Un lote incompatible devuelve 400.")
  public Map<String, Object> plan(@Valid @RequestBody PlanRequest request) { return service.createPlan(request); }

  @PostMapping("/plans/{id}/approve")
  @Operation(summary = "Aprobar el plan y reservar sus plantas objetivo",
    description = "Un lote incompatible, saldo insuficiente o ciclo cerrado devuelve 409 sin reservar material.")
  public Map<String, Object> approvePlan(@PathVariable long id, @Valid @RequestBody Decision request) {
    return service.decidePlan(id, request, true);
  }

  @PostMapping("/plans/{id}/cancel")
  public Map<String, Object> cancelPlan(@PathVariable long id, @Valid @RequestBody Decision request) {
    return service.decidePlan(id, request, false);
  }

  @PostMapping("/plans/{id}/task")
  @Operation(summary = "Generar la tarea de un plan aprobado", description = "Repetir devuelve el plan con su "
    + "tarea existente. Crear una tarea nueva tras el cierre o la cancelación devuelve 409.")
  public Map<String, Object> task(@PathVariable long id) { return service.createTask(id); }

  @PostMapping("/plans/{id}/executions")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "Registrar una jornada parcial de siembra",
    description = "Cada jornada consume del lote las plantas sembradas y las descartadas en campo. "
      + "Enviar el mismo requestId (UUID) y los mismos datos para el mismo plan devuelve la ejecución original. "
      + "Reutilizar el identificador con otros datos devuelve 409. Los clientes anteriores pueden omitir requestId, "
      + "en cuyo caso cada envío registra una jornada independiente. Si el ciclo está cerrado o el material "
      + "ya no es compatible, las jornadas nuevas devuelven 409 y los reintentos idénticos conservan su comprobante.")
  public ExecutionReceipt execution(@PathVariable long id, @Valid @RequestBody ExecutionRequest request) {
    return service.execute(id, request);
  }

  @PostMapping("/cycles/{id}/establishment-checks")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "Registrar un control de establecimiento", description = "Un ciclo cerrado o cancelado devuelve 409.")
  public Map<String, Object> establishment(@PathVariable long id, @Valid @RequestBody EstablishmentCheckRequest request) {
    return service.establishmentCheck(id, request);
  }

  @PostMapping("/cycles/{id}/stages")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "Registrar una etapa o cerrar el ciclo", description = "CLOSED requiere ADMIN, SUPERVISOR "
    + "o AGRONOMIST (403 en otro caso). Repetir el cierre efectivo con el mismo autor, fecha y notas devuelve "
    + "201 sin duplicarlo. Solo se admiten observaciones anteriores al cierre como historial. "
    + "Un cambio vigente tras cierre o cancelación devuelve 409.")
  public Map<String, Object> stage(@PathVariable long id, @Valid @RequestBody StageRequest request) {
    return service.observeStage(id, request);
  }
}
