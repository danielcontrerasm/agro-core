package com.yourco.agro.finances;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import org.hibernate.annotations.DynamicInsert;

@Entity
@Table(name = "farm_monthly_budget")
@DynamicInsert
@IdClass(FarmMonthlyBudget.Key.class)
public class FarmMonthlyBudget {
  @Id
  @Column(name = "farm_id", nullable = false)
  private Long farmId;

  @Id
  @Column(name = "period_start", nullable = false)
  private LocalDate periodStart;

  @Column(name = "amount", nullable = false, precision = 14, scale = 2)
  private BigDecimal amount;

  @Column(name = "updated_by", nullable = false)
  private Long updatedBy;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt = Instant.now();

  public Long getFarmId() { return farmId; }
  public void setFarmId(Long farmId) { this.farmId = farmId; }

  public LocalDate getPeriodStart() { return periodStart; }
  public void setPeriodStart(LocalDate periodStart) { this.periodStart = periodStart; }

  public BigDecimal getAmount() { return amount; }
  public void setAmount(BigDecimal amount) { this.amount = amount; }

  public Long getUpdatedBy() { return updatedBy; }
  public void setUpdatedBy(Long updatedBy) { this.updatedBy = updatedBy; }

  public Instant getUpdatedAt() { return updatedAt; }
  public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }

  public static class Key implements Serializable {
    private Long farmId;
    private LocalDate periodStart;

    protected Key() {
    }

    public Key(Long farmId, LocalDate periodStart) {
      this.farmId = farmId;
      this.periodStart = periodStart;
    }

    public Long getFarmId() { return farmId; }
    public LocalDate getPeriodStart() { return periodStart; }

    @Override
    public boolean equals(Object other) {
      return other instanceof Key key && Objects.equals(farmId, key.farmId) && Objects.equals(periodStart, key.periodStart);
    }

    @Override
    public int hashCode() {
      return Objects.hash(farmId, periodStart);
    }
  }
}
