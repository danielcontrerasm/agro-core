package com.yourco.agro.monitoring;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import org.hibernate.annotations.DynamicInsert;

@Entity
@Table(name = "harvest_forecast")
@DynamicInsert
public class HarvestForecast {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "farm_id", nullable = false)
  private Long farmId;

  @Column(name = "crop", nullable = false, length = 20)
  private String crop;

  @Column(name = "yield_unit", nullable = false, length = 20)
  private String yieldUnit;

  @Column(name = "history_through", nullable = false)
  private LocalDate historyThrough;

  @Column(name = "horizon", nullable = false)
  private Integer horizon;

  @Column(name = "quantity", nullable = false)
  private Double quantity;

  @Column(name = "method", nullable = false, length = 20)
  private String method;

  @Column(name = "selection_mae")
  private Double selectionMae;

  @Column(name = "validation_weeks", nullable = false)
  private Integer validationWeeks;

  @Column(name = "consecutive_weeks", nullable = false)
  private Integer consecutiveWeeks;

  @Column(name = "forecaster_version", nullable = false, length = 40)
  private String forecasterVersion;

  @Column(name = "issued_at", nullable = false)
  private Instant issuedAt = Instant.now();

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getFarmId() { return farmId; }
  public void setFarmId(Long farmId) { this.farmId = farmId; }

  public String getCrop() { return crop; }
  public void setCrop(String crop) { this.crop = crop; }

  public String getYieldUnit() { return yieldUnit; }
  public void setYieldUnit(String yieldUnit) { this.yieldUnit = yieldUnit; }

  public LocalDate getHistoryThrough() { return historyThrough; }
  public void setHistoryThrough(LocalDate historyThrough) { this.historyThrough = historyThrough; }

  public Integer getHorizon() { return horizon; }
  public void setHorizon(Integer horizon) { this.horizon = horizon; }

  public Double getQuantity() { return quantity; }
  public void setQuantity(Double quantity) { this.quantity = quantity; }

  public String getMethod() { return method; }
  public void setMethod(String method) { this.method = method; }

  public Double getSelectionMae() { return selectionMae; }
  public void setSelectionMae(Double selectionMae) { this.selectionMae = selectionMae; }

  public Integer getValidationWeeks() { return validationWeeks; }
  public void setValidationWeeks(Integer validationWeeks) { this.validationWeeks = validationWeeks; }

  public Integer getConsecutiveWeeks() { return consecutiveWeeks; }
  public void setConsecutiveWeeks(Integer consecutiveWeeks) { this.consecutiveWeeks = consecutiveWeeks; }

  public String getForecasterVersion() { return forecasterVersion; }
  public void setForecasterVersion(String forecasterVersion) { this.forecasterVersion = forecasterVersion; }

  public Instant getIssuedAt() { return issuedAt; }
  public void setIssuedAt(Instant issuedAt) { this.issuedAt = issuedAt; }
}
