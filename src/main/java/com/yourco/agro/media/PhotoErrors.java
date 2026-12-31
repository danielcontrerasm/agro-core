package com.yourco.agro.media;

import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice(assignableTypes = PhotoController.class)
public class PhotoErrors {
  @ExceptionHandler(ResponseStatusException.class)
  public ProblemDetail invalidPhoto(ResponseStatusException exception) {
    return ProblemDetail.forStatusAndDetail(exception.getStatusCode(), exception.getReason());
  }
}
