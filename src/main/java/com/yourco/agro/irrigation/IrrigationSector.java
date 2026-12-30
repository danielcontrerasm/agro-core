package com.yourco.agro.irrigation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.DynamicInsert;

@Entity
@Table(name = "irrigation_sector")
@DynamicInsert
public class IrrigationSector {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "block_id", nullable = false)
  private Long blockId;

  @Column(name = "sensor_device_id")
  private Long sensorDeviceId;

  @Column(name = "details", nullable = false)
  private String details;

  @Column(name = "version", nullable = false)
  private Long version = 0L;

  @Column(name = "created_by", nullable = false)
  private Long createdBy;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt = Instant.now();

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getBlockId() { return blockId; }
  public void setBlockId(Long blockId) { this.blockId = blockId; }

  public Long getSensorDeviceId() { return sensorDeviceId; }
  public void setSensorDeviceId(Long sensorDeviceId) { this.sensorDeviceId = sensorDeviceId; }

  public String getDetails() { return details; }
  public void setDetails(String details) { this.details = details; }

  public Long getVersion() { return version; }
  public void setVersion(Long version) { this.version = version; }

  public Long getCreatedBy() { return createdBy; }
  public void setCreatedBy(Long createdBy) { this.createdBy = createdBy; }

  public Instant getCreatedAt() { return createdAt; }
  public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
