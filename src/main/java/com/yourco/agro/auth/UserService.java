package com.yourco.agro.auth;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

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
    if (request.password().getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password exceeds 72 UTF-8 bytes");
    }
    try {
      return users.saveAndFlush(new AppUser(request.name().trim(), email, passwords.encode(request.password()))).toDto();
    } catch (DataIntegrityViolationException exception) {
      if (exception.getCause() instanceof ConstraintViolationException constraint && "23505".equals(constraint.getSQLState())) {
        throw new ResponseStatusException(HttpStatus.CONFLICT, "Email is already registered");
      }
      throw exception;
    }
  }

  public AuthDtos.User authenticate(AuthDtos.LoginRequest request) {
    var user = users.findByEmail(normalizeEmail(request.email()));
    boolean valid = passwords.matches(request.password(), user.map(AppUser::passwordHash).orElse(dummyHash));
    if (!valid || user.isEmpty()) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password");
    }
    return user.orElseThrow().toDto();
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

  private String normalizeEmail(String email) {
    return email.trim().toLowerCase(Locale.ROOT);
  }
}
