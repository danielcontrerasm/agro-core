package com.yourco.agro.auth;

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

  @PutMapping
  public AuthDtos.Member assign(@PathVariable Long farmId, @Valid @RequestBody AuthDtos.MemberRequest request) {
    return memberships.assign(farmId, request);
  }
}
