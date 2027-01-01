package com.yourco.agro.farm;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

public final class FarmBusinessDate {
  private static final ZoneId COLOMBIA = ZoneId.of("America/Bogota");

  private FarmBusinessDate() {}

  public static Clock clock() {
    return Clock.system(COLOMBIA);
  }

  public static LocalDate from(Instant instant) {
    return instant.atZone(COLOMBIA).toLocalDate();
  }

  public static LocalDate today() {
    return LocalDate.now(COLOMBIA);
  }

  /** The instant at which a business day begins, for ranges over stored instants. */
  public static Instant startOf(LocalDate date) {
    return date.atStartOfDay(COLOMBIA).toInstant();
  }

  public static LocalDateTime now() {
    return LocalDateTime.now(COLOMBIA);
  }
}
