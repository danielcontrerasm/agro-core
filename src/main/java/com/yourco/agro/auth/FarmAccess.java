package com.yourco.agro.auth;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;
import java.util.Set;

@Service
public class FarmAccess {
  private static final Set<String> MANAGER_ROLES = Set.of("ADMIN", "SUPERVISOR");
  private final FarmMembershipRepository memberships;
  private final FarmScopeRepository scopes;

  public FarmAccess(FarmMembershipRepository memberships, FarmScopeRepository scopes) {
    this.memberships = memberships;
    this.scopes = scopes;
  }

  public Long userId() {
    return ((AuthDtos.User) SecurityContextHolder.getContext().getAuthentication().getPrincipal()).id();
  }

  public List<Long> farmIds() {
    return memberships.findFarmIds(userId());
  }

  public void require(Long farmId, boolean manage) {
    requireRole(farmId, manage);
  }

  public boolean canManage(long farmId) {
    return memberships.findRole(farmId, userId()).filter(MANAGER_ROLES::contains).isPresent();
  }

  public void requireAgronomic(Long farmId) {
    var role = memberships.findRole(farmId, userId());
    if (role.isEmpty() || !Set.of("ADMIN", "SUPERVISOR", "AGRONOMIST").contains(role.get())) {
      throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Agronomic access required");
    }
  }

  private String requireRole(Long farmId, boolean manage) {
    var role = memberships.findRole(farmId, userId());
    if (role.isEmpty() || (manage && !MANAGER_ROLES.contains(role.get()))) {
      throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Farm access denied");
    }
    return role.get();
  }

  public void requireAdmin(Long farmId) {
    if (!"ADMIN".equals(requireRole(farmId, true))) {
      throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Administrator required");
    }
  }

  public Long fieldFarm(Long fieldId) {
    return requireFarm(scopes.findFieldFarmId(fieldId));
  }

  public Long blockFarm(Long blockId) {
    return requireFarm(scopes.findBlockFarmId(blockId));
  }

  public Long rowFarm(Long rowId) {
    return requireFarm(scopes.findRowFarmId(rowId));
  }

  public Long eventFarm(Long eventId) {
    return requireFarm(scopes.findEventFarmId(eventId));
  }

  public Long monitoringRecordFarm(Long recordId) {
    return requireFarm(scopes.findMonitoringRecordFarmId(recordId));
  }

  private Long requireFarm(Optional<Long> farmId) {
    return farmId.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Resource not found"));
  }
}
