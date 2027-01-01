package com.yourco.agro.auth;

import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Shows the reason of these failures only. Invalid credentials keep the same answer for every cause. */
@RestControllerAdvice(assignableTypes = {AuthController.class, MembershipController.class})
class AuthErrors {
  @ExceptionHandler
  ProblemDetail handleAccessRule(AccessRuleException exception) {
    return exception.getBody();
  }
}
