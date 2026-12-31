package com.yourco.agro.farm;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** An inclusive range of business days. */
public record ReportPeriod(LocalDate from, LocalDate until) {
  private static final int DEFAULT_DAYS = 30;
  private static final int MAX_DAYS_BETWEEN = 366;

  /** Without dates, the period covers the last 30 days. */
  public static ReportPeriod of(LocalDate from, LocalDate until) {
    LocalDate end = until == null ? FarmBusinessDate.today() : until;
    LocalDate start = from == null ? end.minusDays(DEFAULT_DAYS - 1) : from;
    if (end.isBefore(start)) throw badRequest("El final del periodo debe ser posterior al inicio");
    if (start.plusDays(MAX_DAYS_BETWEEN).isBefore(end)) throw badRequest("El periodo no puede superar 366 días");
    return new ReportPeriod(start, end);
  }

  /** The period with the same number of days that ends the day before this one. */
  public ReportPeriod previous() {
    long days = ChronoUnit.DAYS.between(from, until) + 1;
    return new ReportPeriod(from.minusDays(days), from.minusDays(1));
  }

  public boolean contains(LocalDate date) {
    return !date.isBefore(from) && !date.isAfter(until);
  }

  public Instant start() {
    return FarmBusinessDate.startOf(from);
  }

  /** The first instant after the period. */
  public Instant end() {
    return FarmBusinessDate.startOf(until.plusDays(1));
  }

  private static ResponseStatusException badRequest(String reason) {
    return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
  }
}
