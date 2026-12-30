package com.yourco.agro.fertilization;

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
@Table(name = "fertilization_plan_task")
@DynamicInsert
public class FertilizationPlanTask {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "plan_id", nullable = false)
  private Long planId;

  @Column(name = "task_id", nullable = false)
  private Long taskId;

  @Column(name = "occurrence_on", nullable = false)
  private LocalDate occurrenceOn;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt = Instant.now();

  @Column(name = "canceled_quantity", nullable = false, precision = 16, scale = 6)
  private BigDecimal canceledQuantity = new BigDecimal("0");

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getPlanId() { return planId; }
  public void setPlanId(Long planId) { this.planId = planId; }

  public Long getTaskId() { return taskId; }
  public void setTaskId(Long taskId) { this.taskId = taskId; }

  public LocalDate getOccurrenceOn() { return occurrenceOn; }
  public void setOccurrenceOn(LocalDate occurrenceOn) { this.occurrenceOn = occurrenceOn; }

  public Instant getCreatedAt() { return createdAt; }
  public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

  public BigDecimal getCanceledQuantity() { return canceledQuantity; }
  public void setCanceledQuantity(BigDecimal canceledQuantity) { this.canceledQuantity = canceledQuantity; }
}
