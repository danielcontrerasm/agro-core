package com.yourco.agro.auth;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
  private final UserService users;
  private final UserSessions sessions;

  public AuthController(UserService users, UserSessions sessions) {
    this.users = users;
    this.sessions = sessions;
  }

  @GetMapping("/csrf")
  public CsrfToken csrf(CsrfToken token) { return token; }

  @PostMapping("/register")
  @ResponseStatus(HttpStatus.CREATED)
  public AuthDtos.User register(@Valid @RequestBody AuthDtos.RegisterRequest request) {
    return users.register(request);
  }

  @PostMapping("/login")
  public AuthDtos.Profile login(@Valid @RequestBody AuthDtos.LoginRequest credentials,
                               HttpServletRequest request, HttpServletResponse response) {
    var account = users.authenticate(credentials);
    var user = account.toDto();
    if (request.getSession(false) != null) request.changeSessionId();
    var context = SecurityContextHolder.createEmptyContext();
    context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, List.of()));
    rotateCsrfToken(context.getAuthentication(), request, response);
    SecurityContextHolder.setContext(context);
    new HttpSessionSecurityContextRepository().saveContext(context, request, response);
    sessions.add(user.id(), request.getSession());
    try {
      // From here a password change closes this session, so checking again leaves no gap between both.
      users.requireCurrentPassword(account);
    } catch (ResponseStatusException exception) {
      SecurityContextHolder.clearContext();
      request.getSession().invalidate();
      throw exception;
    }
    return users.profile(user);
  }

  @Operation(summary = "Cambiar la contraseña propia", description = "Pide la contraseña actual y cierra las demás "
    + "sesiones de la persona. Renueva el identificador de esta sesión y su token CSRF. Responde 400 si la contraseña "
    + "actual no es correcta o la nueva no es válida, y 409 si otra sesión la cambió a la vez.")
  @PutMapping("/password")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void changePassword(@AuthenticationPrincipal AuthDtos.User user, @Valid @RequestBody AuthDtos.PasswordChange change,
                             HttpServletRequest request, HttpServletResponse response) {
    users.changePassword(user.id(), change);
    sessions.closeOthers(user.id(), request.getSession());
    request.changeSessionId();
    rotateCsrfToken(SecurityContextHolder.getContext().getAuthentication(), request, response);
  }

  @GetMapping("/me")
  public AuthDtos.Profile me(@AuthenticationPrincipal AuthDtos.User user) {
    return users.profile(user);
  }

  private static void rotateCsrfToken(Authentication authentication, HttpServletRequest request,
                                      HttpServletResponse response) {
    new CsrfAuthenticationStrategy(new HttpSessionCsrfTokenRepository())
      .onAuthentication(authentication, request, response);
  }
}
