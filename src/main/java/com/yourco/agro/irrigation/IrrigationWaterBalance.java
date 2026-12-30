package com.yourco.agro.irrigation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import org.hibernate.annotations.DynamicInsert;

@Entity
@Table(name = "irrigation_water_balance")
@DynamicInsert
public class IrrigationWaterBalance {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "sector_id", nullable = false)
  private Long sectorId;

  @Column(name = "balance_date", nullable = false)
  private LocalDate balanceDate;

  @Column(name = "rainfall_mm", nullable = false, precision = 12, scale = 3)
  private BigDecimal rainfallMm = new BigDecimal("0");

  @Column(name = "et0_mm", precision = 12, scale = 3)
  private BigDecimal et0Mm;

  @Column(name = "crop_coefficient", precision = 8, scale = 4)
  private BigDecimal cropCoefficient;

  @Column(name = "root_depth_cm", precision = 8, scale = 2)
  private BigDecimal rootDepthCm;

  @Column(name = "available_water_mm", precision = 12, scale = 3)
  private BigDecimal availableWaterMm;

  @Column(name = "required_volume_m3", precision = 16, scale = 6)
  private BigDecimal requiredVolumeM3;

  @Column(name = "applied_volume_m3", precision = 16, scale = 6)
  private BigDecimal appliedVolumeM3;

  @Column(name = "deficit_mm", precision = 12, scale = 3)
  private BigDecimal deficitMm;

  @Column(name = "notes", length = 2000)
  private String notes;

  @Column(name = "created_by", nullable = false)
  private Long createdBy;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt = Instant.now();

  @Column(name = "version", nullable = false)
  private Long version = 0L;

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getSectorId() { return sectorId; }
  public void setSectorId(Long sectorId) { this.sectorId = sectorId; }

  public LocalDate getBalanceDate() { return balanceDate; }
  public void setBalanceDate(LocalDate balanceDate) { this.balanceDate = balanceDate; }

  public BigDecimal getRainfallMm() { return rainfallMm; }
  public void setRainfallMm(BigDecimal rainfallMm) { this.rainfallMm = rainfallMm; }

  public BigDecimal getEt0Mm() { return et0Mm; }
  public void setEt0Mm(BigDecimal et0Mm) { this.et0Mm = et0Mm; }

  public BigDecimal getCropCoefficient() { return cropCoefficient; }
  public void setCropCoefficient(BigDecimal cropCoefficient) { this.cropCoefficient = cropCoefficient; }

  public BigDecimal getRootDepthCm() { return rootDepthCm; }
  public void setRootDepthCm(BigDecimal rootDepthCm) { this.rootDepthCm = rootDepthCm; }

  public BigDecimal getAvailableWaterMm() { return availableWaterMm; }
  public void setAvailableWaterMm(BigDecimal availableWaterMm) { this.availableWaterMm = availableWaterMm; }

  public BigDecimal getRequiredVolumeM3() { return requiredVolumeM3; }
  public void setRequiredVolumeM3(BigDecimal requiredVolumeM3) { this.requiredVolumeM3 = requiredVolumeM3; }

  public BigDecimal getAppliedVolumeM3() { return appliedVolumeM3; }
  public void setAppliedVolumeM3(BigDecimal appliedVolumeM3) { this.appliedVolumeM3 = appliedVolumeM3; }

  public BigDecimal getDeficitMm() { return deficitMm; }
  public void setDeficitMm(BigDecimal deficitMm) { this.deficitMm = deficitMm; }

  public String getNotes() { return notes; }
  public void setNotes(String notes) { this.notes = notes; }

  public Long getCreatedBy() { return createdBy; }
  public void setCreatedBy(Long createdBy) { this.createdBy = createdBy; }

  public Instant getCreatedAt() { return createdAt; }
  public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

  public Long getVersion() { return version; }
  public void setVersion(Long version) { this.version = version; }
}
