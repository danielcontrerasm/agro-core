package com.yourco.agro.auth;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

@Service
public class UserService {
  private final AppUserRepository users;
  private final FarmMembershipRepository memberships;
  private final PasswordEncoder passwords;
  private final String dummyHash;

  public UserService(AppUserRepository users, FarmMembershipRepository memberships, PasswordEncoder passwords) {
    this.users = users;
    this.memberships = memberships;
    this.passwords = passwords;
    this.dummyHash = passwords.encode("unused-password-for-timing");
  }

  public AuthDtos.User register(AuthDtos.RegisterRequest request) {
    String email = normalizeEmail(request.email());
    requireHashable(request.password());
    try {
      return users.saveAndFlush(new AppUser(request.name().trim(), email, passwords.encode(request.password()))).toDto();
    } catch (DataIntegrityViolationException exception) {
      if (exception.getCause() instanceof ConstraintViolationException constraint && "23505".equals(constraint.getSQLState())) {
        throw new ResponseStatusException(HttpStatus.CONFLICT, "Email is already registered");
      }
      throw exception;
    }
  }

  public AppUser authenticate(AuthDtos.LoginRequest request) {
    var user = users.findByEmail(normalizeEmail(request.email()));
    boolean valid = passwords.matches(request.password(), user.map(AppUser::passwordHash).orElse(dummyHash));
    if (!valid || user.isEmpty()) {
      throw invalidCredentials();
    }
    return user.orElseThrow();
  }

  /** Rejects a login that checked a password which was replaced before its session existed. */
  void requireCurrentPassword(AppUser user) {
    if (users.findPasswordHash(user.id()).filter(user.passwordHash()::equals).isEmpty()) {
      throw invalidCredentials();
    }
  }

  @Transactional
  public void changePassword(Long userId, AuthDtos.PasswordChange request) {
    requireHashable(request.newPassword());
    String currentHash = users.findPasswordHash(userId)
      .filter(hash -> passwords.matches(request.currentPassword(), hash))
      .orElseThrow(() -> new AccessRuleException(HttpStatus.BAD_REQUEST, "La contraseña actual no es correcta"));
    if (request.newPassword().equals(request.currentPassword())) {
      throw new AccessRuleException(HttpStatus.BAD_REQUEST, "La contraseña nueva debe ser distinta de la actual");
    }
    if (users.replacePasswordHash(userId, currentHash, passwords.encode(request.newPassword())) == 0) {
      throw new AccessRuleException(HttpStatus.CONFLICT, "La contraseña cambió desde otra sesión");
    }
  }

  public AuthDtos.User findByEmail(String email) {
    return users.findByEmail(normalizeEmail(email)).map(AppUser::toDto)
      .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
  }

  public AuthDtos.Profile profile(AuthDtos.User user) {
    var farmRoles = memberships.findFarmRoles(user.id()).stream()
      .map(row -> new AuthDtos.Membership(row.farmId(), row.farmName(), AuthDtos.Role.valueOf(row.role())))
      .toList();
    return new AuthDtos.Profile(user, farmRoles);
  }

  private static void requireHashable(String password) {
    if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password exceeds 72 UTF-8 bytes");
    }
  }

  private static ResponseStatusException invalidCredentials() {
    return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password");
  }

  private String normalizeEmail(String email) {
    return email.trim().toLowerCase(Locale.ROOT);
  }
}
