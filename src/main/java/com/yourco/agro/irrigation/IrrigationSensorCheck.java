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
@Table(name = "irrigation_sensor_check")
@DynamicInsert
public class IrrigationSensorCheck {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "sector_id", nullable = false)
  private Long sectorId;

  @Column(name = "sensor_device_id", nullable = false)
  private Long sensorDeviceId;

  @Column(name = "checked_on", nullable = false)
  private LocalDate checkedOn;

  @Column(name = "calibration_status", nullable = false, length = 20)
  private String calibrationStatus;

  @Column(name = "reference_value", precision = 16, scale = 6)
  private BigDecimal referenceValue;

  @Column(name = "observed_value", precision = 16, scale = 6)
  private BigDecimal observedValue;

  @Column(name = "technician", length = 150)
  private String technician;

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

  public Long getSensorDeviceId() { return sensorDeviceId; }
  public void setSensorDeviceId(Long sensorDeviceId) { this.sensorDeviceId = sensorDeviceId; }

  public LocalDate getCheckedOn() { return checkedOn; }
  public void setCheckedOn(LocalDate checkedOn) { this.checkedOn = checkedOn; }

  public String getCalibrationStatus() { return calibrationStatus; }
  public void setCalibrationStatus(String calibrationStatus) { this.calibrationStatus = calibrationStatus; }

  public BigDecimal getReferenceValue() { return referenceValue; }
  public void setReferenceValue(BigDecimal referenceValue) { this.referenceValue = referenceValue; }

  public BigDecimal getObservedValue() { return observedValue; }
  public void setObservedValue(BigDecimal observedValue) { this.observedValue = observedValue; }

  public String getTechnician() { return technician; }
  public void setTechnician(String technician) { this.technician = technician; }

  public String getNotes() { return notes; }
  public void setNotes(String notes) { this.notes = notes; }

  public Long getCreatedBy() { return createdBy; }
  public void setCreatedBy(Long createdBy) { this.createdBy = createdBy; }

  public Instant getCreatedAt() { return createdAt; }
  public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

  public Long getVersion() { return version; }
  public void setVersion(Long version) { this.version = version; }
}
