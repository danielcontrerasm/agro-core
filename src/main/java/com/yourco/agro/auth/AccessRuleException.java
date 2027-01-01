package com.yourco.agro.auth;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** A rejected change of password or membership whose reason the person can read and correct. */
class AccessRuleException extends ResponseStatusException {
  AccessRuleException(HttpStatus status, String reason) {
    super(status, reason);
  }
}
