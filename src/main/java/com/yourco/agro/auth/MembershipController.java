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

  @GetMapping
  public List<AuthDtos.Member> list(@PathVariable Long farmId) {
    return memberships.list(farmId);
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
}
