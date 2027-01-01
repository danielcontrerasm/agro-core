package com.yourco.agro.auth;

import com.yourco.agro.farm.repo.FarmRepository;
import org.springframework.data.domain.Limit;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
public class MembershipService {
  private static final int CHANGE_PAGE_SIZE = 30;
  private final FarmAccess access;
  private final FarmRepository farms;
  private final UserService users;
  private final FarmMembershipRepository memberships;
  private final FarmMembershipChangeRepository changes;

  public MembershipService(FarmAccess access, FarmRepository farms, UserService users,
                           FarmMembershipRepository memberships, FarmMembershipChangeRepository changes) {
    this.access = access;
    this.farms = farms;
    this.users = users;
    this.memberships = memberships;
    this.changes = changes;
  }

  @Transactional(readOnly = true)
  public List<AuthDtos.Member> list(Long farmId) {
    access.require(farmId, true);
    return memberships.findMembers(farmId).stream()
      .map(row -> new AuthDtos.Member(row.id(), row.name(), row.email(), AuthDtos.Role.valueOf(row.role())))
      .toList();
  }

  @Transactional(readOnly = true)
  public AuthDtos.MemberChangePage listChanges(Long farmId, Long beforeId) {
    access.requireAdmin(farmId);
    var rows = changes.findBefore(farmId, beforeId == null ? Long.MAX_VALUE : beforeId, Limit.of(CHANGE_PAGE_SIZE + 1));
    var entries = rows.stream().limit(CHANGE_PAGE_SIZE).map(row -> new AuthDtos.MemberChange(row.id(), row.userId(),
      row.userName(), row.previousRole() == null ? null : AuthDtos.Role.valueOf(row.previousRole()),
      AuthDtos.Role.valueOf(row.role()), row.changedByName(), row.changedAt())).toList();
    boolean hasOlder = rows.size() > CHANGE_PAGE_SIZE;
    return new AuthDtos.MemberChangePage(entries, hasOlder ? entries.get(entries.size() - 1).id() : null);
  }

  @Transactional(isolation = Isolation.READ_COMMITTED)
  public AuthDtos.Member assign(Long farmId, AuthDtos.MemberRequest request) {
    access.requireAdmin(farmId);
    var user = users.findByEmail(request.email());
    if (user.id().equals(access.userId()) && request.role() != AuthDtos.Role.ADMIN) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cannot demote yourself");
    }

    if (farms.lockIdForUpdate(farmId).isEmpty()) {
      throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Farm access denied");
    }
    // A different admin may have demoted the caller while we waited for the farm lock.
    access.requireAdmin(farmId);
    String role = request.role().name();
    String previousRole = memberships.findRole(farmId, user.id()).orElse(null);
    memberships.upsertRole(farmId, user.id(), role);
    if (!role.equals(previousRole)) {
      changes.save(new FarmMembershipChange(farmId, user.id(), previousRole, role, access.userId()));
    }
    return new AuthDtos.Member(user.id(), user.name(), user.email(), request.role());
  }
}
