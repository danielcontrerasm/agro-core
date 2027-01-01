package com.yourco.agro.farm.service;

import org.springframework.http.HttpStatus;

/** A field, block or row cannot be saved with the shape or code that was sent. */
public class LocationRejectedException extends RuntimeException {
  private final HttpStatus status;

  private LocationRejectedException(HttpStatus status, String message) {
    super(message);
    this.status = status;
  }

  static LocationRejectedException invalid(String message) {
    return new LocationRejectedException(HttpStatus.BAD_REQUEST, message);
  }

  static LocationRejectedException conflict(String message) {
    return new LocationRejectedException(HttpStatus.CONFLICT, message);
  }

  public HttpStatus getStatus() { return status; }
}
