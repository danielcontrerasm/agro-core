package com.yourco.agro.auth;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/farms/{farmId}/members")
public class MembershipController {
  private final MembershipService memberships;

  public MembershipController(MembershipService memberships) {
    this.memberships = memberships;
  }

  @Operation(summary = "Consultar el equipo de la finca", description = "Entrega a las personas con acceso activo. "
    + "Con includeSuspended=true agrega a las suspendidas.")
  @GetMapping
  public List<AuthDtos.Member> list(@PathVariable Long farmId,
                                    @RequestParam(defaultValue = "false") boolean includeSuspended) {
    return memberships.list(farmId, includeSuspended);
  }

  @Operation(summary = "Consultar quién cambió los permisos del equipo y cuándo", description = "Requiere administrador. "
    + "Entrega los cambios del más reciente al más antiguo en páginas de 30. Con beforeId continúa desde nextBeforeId. "
    + "previousRole es nulo cuando la persona no tenía acceso a la finca.")
  @GetMapping("/changes")
  public AuthDtos.MemberChangePage listChanges(@PathVariable Long farmId, @RequestParam(required = false) Long beforeId) {
    return memberships.listChanges(farmId, beforeId);
  }

  @PutMapping
  public AuthDtos.Member assign(@PathVariable Long farmId, @Valid @RequestBody AuthDtos.MemberRequest request) {
    return memberships.assign(farmId, request);
  }

  @Operation(summary = "Suspender el acceso de un miembro", description = "Requiere administrador y se aplica desde la "
    + "siguiente solicitud de la persona, que conserva su rol. Repetirla no cambia nada. Responde 400 sobre el propio "
    + "acceso, 404 si la persona no pertenece a la finca y 409 si su acceso está revocado.")
  @PostMapping("/{userId}/suspend")
  public AuthDtos.Member suspend(@PathVariable Long farmId, @PathVariable Long userId) {
    return memberships.suspend(farmId, userId);
  }

  @Operation(summary = "Restaurar el acceso de un miembro suspendido", description = "Requiere administrador. Repetirla "
    + "no cambia nada. Responde 409 si el acceso está revocado: en ese caso se asigna un rol de nuevo.")
  @PostMapping("/{userId}/restore")
  public AuthDtos.Member restore(@PathVariable Long farmId, @PathVariable Long userId) {
    return memberships.restore(farmId, userId);
  }

  @Operation(summary = "Revocar el acceso de un miembro", description = "Requiere administrador y se aplica desde la "
    + "siguiente solicitud de la persona. Conserva sus registros y tareas. Repetirla no cambia nada.")
  @PostMapping("/{userId}/revoke")
  public AuthDtos.Member revoke(@PathVariable Long farmId, @PathVariable Long userId) {
    return memberships.revoke(farmId, userId);
  }
}
