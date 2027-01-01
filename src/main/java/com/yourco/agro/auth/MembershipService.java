package com.yourco.agro.auth;

import com.yourco.agro.auth.AuthDtos.MemberAction;
import com.yourco.agro.auth.AuthDtos.MemberStatus;
import com.yourco.agro.auth.FarmMembershipRepository.MemberRow;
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
  public List<AuthDtos.Member> list(Long farmId, boolean includeSuspended) {
    access.require(farmId, true);
    var statuses = includeSuspended ? List.of(MemberStatus.ACTIVE.name(), MemberStatus.SUSPENDED.name())
      : List.of(MemberStatus.ACTIVE.name());
    return memberships.findMembers(farmId, statuses).stream().map(MembershipService::present).toList();
  }

  @Transactional(readOnly = true)
  public AuthDtos.MemberChangePage listChanges(Long farmId, Long beforeId) {
    access.requireAdmin(farmId);
    var rows = changes.findBefore(farmId, beforeId == null ? Long.MAX_VALUE : beforeId, Limit.of(CHANGE_PAGE_SIZE + 1));
    var entries = rows.stream().limit(CHANGE_PAGE_SIZE).map(row -> new AuthDtos.MemberChange(row.id(), row.userId(),
      row.userName(), MemberAction.valueOf(row.action()), row.previousRole() == null ? null : AuthDtos.Role.valueOf(row.previousRole()),
      AuthDtos.Role.valueOf(row.role()), row.changedByName(), row.changedAt())).toList();
    boolean hasOlder = rows.size() > CHANGE_PAGE_SIZE;
    return new AuthDtos.MemberChangePage(entries, hasOlder ? entries.get(entries.size() - 1).id() : null);
  }

  /** A suspended person keeps the suspension with the new role. A revoked one is active again. */
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public AuthDtos.Member assign(Long farmId, AuthDtos.MemberRequest request) {
    access.requireAdmin(farmId);
    var user = users.findByEmail(request.email());
    if (user.id().equals(access.userId()) && request.role() != AuthDtos.Role.ADMIN) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cannot demote yourself");
    }

    lockFarmAsAdmin(farmId);
    String role = request.role().name();
    var current = memberships.findMember(farmId, user.id());
    boolean wasRevoked = current.filter(member -> isIn(member, MemberStatus.REVOKED)).isPresent();
    String previousRole = wasRevoked ? null : current.map(MemberRow::role).orElse(null);
    memberships.upsertRole(farmId, user.id(), role);
    if (wasRevoked) memberships.updateStatus(farmId, user.id(), MemberStatus.ACTIVE.name());
    if (!role.equals(previousRole)) {
      recordChange(farmId, user.id(), MemberAction.ASSIGN, previousRole, role);
    }
    return requireMember(farmId, user.id());
  }

  @Transactional(isolation = Isolation.READ_COMMITTED)
  public AuthDtos.Member suspend(Long farmId, Long userId) {
    return changeStatus(farmId, userId, MemberAction.SUSPEND, MemberStatus.SUSPENDED);
  }

  @Transactional(isolation = Isolation.READ_COMMITTED)
  public AuthDtos.Member restore(Long farmId, Long userId) {
    return changeStatus(farmId, userId, MemberAction.RESTORE, MemberStatus.ACTIVE);
  }

  @Transactional(isolation = Isolation.READ_COMMITTED)
  public AuthDtos.Member revoke(Long farmId, Long userId) {
    return changeStatus(farmId, userId, MemberAction.REVOKE, MemberStatus.REVOKED);
  }

  private AuthDtos.Member changeStatus(Long farmId, Long userId, MemberAction action, MemberStatus status) {
    access.requireAdmin(farmId);
    // The caller stays an active administrator, so the farm always keeps at least one.
    if (userId.equals(access.userId())) {
      throw new AccessRuleException(HttpStatus.BAD_REQUEST, "No puedes cambiar tu propio acceso a la finca");
    }
    lockFarmAsAdmin(farmId);
    var member = memberships.findMember(farmId, userId)
      .orElseThrow(() -> new AccessRuleException(HttpStatus.NOT_FOUND, "La persona no pertenece a la finca"));
    if (isIn(member, status)) return present(member);
    if (isIn(member, MemberStatus.REVOKED)) {
      throw new AccessRuleException(HttpStatus.CONFLICT,
        "El acceso de esta persona fue revocado. Asígnale un rol para que vuelva a entrar");
    }
    memberships.updateStatus(farmId, userId, status.name());
    recordChange(farmId, userId, action, member.role(), member.role());
    return requireMember(farmId, userId);
  }

  private void lockFarmAsAdmin(Long farmId) {
    if (farms.lockIdForUpdate(farmId).isEmpty()) {
      throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Farm access denied");
    }
    // A different admin may have removed the caller's permission while we waited for the farm lock.
    access.requireAdmin(farmId);
  }

  private void recordChange(Long farmId, Long userId, MemberAction action, String previousRole, String role) {
    changes.save(new FarmMembershipChange(farmId, userId, action.name(), previousRole, role, access.userId()));
  }

  private AuthDtos.Member requireMember(Long farmId, Long userId) {
    return present(memberships.findMember(farmId, userId).orElseThrow());
  }

  private static boolean isIn(MemberRow member, MemberStatus status) {
    return status.name().equals(member.status());
  }

  private static AuthDtos.Member present(MemberRow row) {
    return new AuthDtos.Member(row.id(), row.name(), row.email(), AuthDtos.Role.valueOf(row.role()),
      MemberStatus.valueOf(row.status()));
  }
}
