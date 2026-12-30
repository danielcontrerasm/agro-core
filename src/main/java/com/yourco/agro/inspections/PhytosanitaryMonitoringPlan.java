package com.yourco.agro.inspections;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import org.hibernate.annotations.DynamicInsert;

@Entity
@Table(name = "phytosanitary_monitoring_plan")
@DynamicInsert
public class PhytosanitaryMonitoringPlan {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "block_id", nullable = false)
  private Long blockId;

  @Column(name = "problem_code", nullable = false, length = 40)
  private String problemCode;

  @Column(name = "start_date", nullable = false)
  private LocalDate startDate;

  @Column(name = "interval_days", nullable = false)
  private Integer intervalDays;

  @Column(name = "incidence_threshold_percent")
  private Double incidenceThresholdPercent;

  @Column(name = "active", nullable = false)
  private Boolean active = true;

  @Column(name = "version", nullable = false)
  private Long version = 0L;

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getBlockId() { return blockId; }
  public void setBlockId(Long blockId) { this.blockId = blockId; }

  public String getProblemCode() { return problemCode; }
  public void setProblemCode(String problemCode) { this.problemCode = problemCode; }

  public LocalDate getStartDate() { return startDate; }
  public void setStartDate(LocalDate startDate) { this.startDate = startDate; }

  public Integer getIntervalDays() { return intervalDays; }
  public void setIntervalDays(Integer intervalDays) { this.intervalDays = intervalDays; }

  public Double getIncidenceThresholdPercent() { return incidenceThresholdPercent; }
  public void setIncidenceThresholdPercent(Double incidenceThresholdPercent) { this.incidenceThresholdPercent = incidenceThresholdPercent; }

  public Boolean getActive() { return active; }
  public void setActive(Boolean active) { this.active = active; }

  public Long getVersion() { return version; }
  public void setVersion(Long version) { this.version = version; }
}
