package com.yourco.agro.irrigation;

/** A collection of the irrigation listing. The order is the order of the fields in the response. */
public enum IrrigationSection {
  SECTORS("sectors"),
  MEASUREMENTS("measurements"),
  PLANS("plans"),
  EXECUTIONS("executions"),
  RECURRING_SCHEDULES("recurringSchedules"),
  WATER_SOURCES("waterSources"),
  WATER_QUALITY("waterQuality"),
  INFRASTRUCTURE("infrastructure"),
  WATER_BALANCES("waterBalances"),
  MAINTENANCE("maintenance"),
  SENSOR_CHECKS("sensorChecks");

  private final String field;

  IrrigationSection(String field) {
    this.field = field;
  }

  public String field() {
    return field;
  }
}
