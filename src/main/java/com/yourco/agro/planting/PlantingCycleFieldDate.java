package com.yourco.agro.planting;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.LocalDate;
import java.util.Objects;
import org.hibernate.annotations.Immutable;

/**
 * Read-only mapping of the {@code planting_cycle_field_dates} view: days with planting or resowing work.
 * The view has no key and may repeat a day, so it is only used in existence checks.
 */
@Entity
@Immutable
@Table(name = "planting_cycle_field_dates")
@IdClass(PlantingCycleFieldDate.Key.class)
public class PlantingCycleFieldDate {
  @Id
  @Column(name = "cycle_id")
  private Long cycleId;

  @Id
  @Column(name = "executed_on")
  private LocalDate executedOn;

  protected PlantingCycleFieldDate() {}

  public Long getCycleId() { return cycleId; }

  public LocalDate getExecutedOn() { return executedOn; }

  public static class Key implements Serializable {
    private Long cycleId;
    private LocalDate executedOn;

    public Key() {}

    @Override
    public boolean equals(Object other) {
      return other instanceof Key key && Objects.equals(cycleId, key.cycleId) && Objects.equals(executedOn, key.executedOn);
    }

    @Override
    public int hashCode() {
      return Objects.hash(cycleId, executedOn);
    }
  }
}
