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
@Table(name = "irrigation_maintenance")
@DynamicInsert
public class IrrigationMaintenance {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "sector_id")
  private Long sectorId;

  @Column(name = "infrastructure_id")
  private Long infrastructureId;

  @Column(name = "maintenance_type", nullable = false, length = 50)
  private String maintenanceType;

  @Column(name = "scheduled_on", nullable = false)
  private LocalDate scheduledOn;

  @Column(name = "completed_on")
  private LocalDate completedOn;

  @Column(name = "status", nullable = false, length = 20)
  private String status = "PLANNED";

  @Column(name = "pressure_kpa", precision = 12, scale = 3)
  private BigDecimal pressureKpa;

  @Column(name = "flow_m3h", precision = 12, scale = 3)
  private BigDecimal flowM3h;

  @Column(name = "notes", length = 2000)
  private String notes;

  @Column(name = "task_id")
  private Long taskId;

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

  public Long getInfrastructureId() { return infrastructureId; }
  public void setInfrastructureId(Long infrastructureId) { this.infrastructureId = infrastructureId; }

  public String getMaintenanceType() { return maintenanceType; }
  public void setMaintenanceType(String maintenanceType) { this.maintenanceType = maintenanceType; }

  public LocalDate getScheduledOn() { return scheduledOn; }
  public void setScheduledOn(LocalDate scheduledOn) { this.scheduledOn = scheduledOn; }

  public LocalDate getCompletedOn() { return completedOn; }
  public void setCompletedOn(LocalDate completedOn) { this.completedOn = completedOn; }

  public String getStatus() { return status; }
  public void setStatus(String status) { this.status = status; }

  public BigDecimal getPressureKpa() { return pressureKpa; }
  public void setPressureKpa(BigDecimal pressureKpa) { this.pressureKpa = pressureKpa; }

  public BigDecimal getFlowM3h() { return flowM3h; }
  public void setFlowM3h(BigDecimal flowM3h) { this.flowM3h = flowM3h; }

  public String getNotes() { return notes; }
  public void setNotes(String notes) { this.notes = notes; }

  public Long getTaskId() { return taskId; }
  public void setTaskId(Long taskId) { this.taskId = taskId; }

  public Long getCreatedBy() { return createdBy; }
  public void setCreatedBy(Long createdBy) { this.createdBy = createdBy; }

  public Instant getCreatedAt() { return createdAt; }
  public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

  public Long getVersion() { return version; }
  public void setVersion(Long version) { this.version = version; }
}
