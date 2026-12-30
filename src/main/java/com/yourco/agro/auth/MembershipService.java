package com.yourco.agro.auth;

import com.yourco.agro.farm.repo.FarmRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
public class MembershipService {
  private final FarmAccess access;
  private final FarmRepository farms;
  private final UserService users;
  private final FarmMembershipRepository memberships;

  public MembershipService(FarmAccess access, FarmRepository farms, UserService users,
                           FarmMembershipRepository memberships) {
    this.access = access;
    this.farms = farms;
    this.users = users;
    this.memberships = memberships;
  }

  @Transactional(readOnly = true)
  public List<AuthDtos.Member> list(Long farmId) {
    access.require(farmId, true);
    return memberships.findMembers(farmId).stream()
      .map(row -> new AuthDtos.Member(row.id(), row.name(), row.email(), AuthDtos.Role.valueOf(row.role())))
      .toList();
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
    memberships.upsertRole(farmId, user.id(), request.role().name());
    return new AuthDtos.Member(user.id(), user.name(), user.email(), request.role());
  }
}
