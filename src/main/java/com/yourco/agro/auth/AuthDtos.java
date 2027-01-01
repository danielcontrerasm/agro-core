package com.yourco.agro.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

public class AuthDtos {
  public record RegisterRequest(
    @NotBlank @Size(max = 150) String name,
    @NotBlank @Email @Size(max = 254) String email,
    @NotBlank @Size(min = 12, max = 64) String password
  ) {}

  public record LoginRequest(
    @NotBlank @Email String email,
    @NotBlank @Size(max = 64) String password
  ) {}

  public record PasswordChange(
    @NotBlank @Size(max = 64) String currentPassword,
    @NotBlank @Size(min = 12, max = 64) String newPassword
  ) {}

  public enum Role { ADMIN, SUPERVISOR, AGRONOMIST, WORKER }

  public record MemberRequest(@NotBlank @Email String email, @NotNull Role role) {}
  public record User(Long id, String name, String email) {}
  public record Membership(Long farmId, String farmName, Role role) {}
  public record Profile(User user, List<Membership> memberships) {}
  public enum MemberStatus { ACTIVE, SUSPENDED, REVOKED }
  public enum MemberAction { ASSIGN, SUSPEND, RESTORE, REVOKE }
  public record Member(Long userId, String name, String email, Role role, MemberStatus status) {}

  /** previousRole is null when the person had no access to the farm. */
  public record MemberChange(Long id, Long userId, String userName, MemberAction action, Role previousRole, Role role,
                             String changedByName, Instant changedAt) {}

  /** nextBeforeId asks for the older changes and is null on the last page. */
  public record MemberChangePage(List<MemberChange> entries, Long nextBeforeId) {}
}
