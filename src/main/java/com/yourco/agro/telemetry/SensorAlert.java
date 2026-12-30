package com.yourco.agro.telemetry;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.DynamicInsert;

@Entity
@Table(name = "sensor_alert")
@DynamicInsert
public class SensorAlert {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "rule_id", nullable = false)
  private Long ruleId;

  @Column(name = "reading_id", nullable = false)
  private Long readingId;

  @Column(name = "farm_id", nullable = false)
  private Long farmId;

  @Column(name = "block_id")
  private Long blockId;

  @Column(name = "metric", nullable = false)
  private String metric;

  @Column(name = "value", nullable = false)
  private Double value;

  @Column(name = "severity", nullable = false)
  private String severity;

  @Column(name = "message", nullable = false)
  private String message;

  @Column(name = "status", nullable = false)
  private String status = "OPEN";

  @Column(name = "created_at", nullable = false)
  private Instant createdAt = Instant.now();

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getRuleId() { return ruleId; }
  public void setRuleId(Long ruleId) { this.ruleId = ruleId; }

  public Long getReadingId() { return readingId; }
  public void setReadingId(Long readingId) { this.readingId = readingId; }

  public Long getFarmId() { return farmId; }
  public void setFarmId(Long farmId) { this.farmId = farmId; }

  public Long getBlockId() { return blockId; }
  public void setBlockId(Long blockId) { this.blockId = blockId; }

  public String getMetric() { return metric; }
  public void setMetric(String metric) { this.metric = metric; }

  public Double getValue() { return value; }
  public void setValue(Double value) { this.value = value; }

  public String getSeverity() { return severity; }
  public void setSeverity(String severity) { this.severity = severity; }

  public String getMessage() { return message; }
  public void setMessage(String message) { this.message = message; }

  public String getStatus() { return status; }
  public void setStatus(String status) { this.status = status; }

  public Instant getCreatedAt() { return createdAt; }
  public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
