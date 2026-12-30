package com.yourco.agro.planting;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.DynamicInsert;

@Entity
@Table(name = "planting_execution")
@DynamicInsert
public class PlantingExecution {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "plan_id", nullable = false)
  private Long planId;

  @Column(name = "event_id", nullable = false)
  private Long eventId;

  @Column(name = "executed_on", nullable = false)
  private LocalDate executedOn;

  @Column(name = "area_ha", nullable = false, precision = 16, scale = 6)
  private BigDecimal areaHa;

  @Column(name = "material_lot_id", nullable = false)
  private Long materialLotId;

  @Column(name = "plants_planted", nullable = false)
  private Integer plantsPlanted;

  @Column(name = "plants_rejected", nullable = false)
  private Integer plantsRejected = 0;

  @Column(name = "location_details", length = 2000)
  private String locationDetails;

  @Column(name = "operator_notes", length = 4000)
  private String operatorNotes;

  @Column(name = "created_by", nullable = false)
  private Long createdBy;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt = Instant.now();

  @Column(name = "request_id")
  private UUID requestId;

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getPlanId() { return planId; }
  public void setPlanId(Long planId) { this.planId = planId; }

  public Long getEventId() { return eventId; }
  public void setEventId(Long eventId) { this.eventId = eventId; }

  public LocalDate getExecutedOn() { return executedOn; }
  public void setExecutedOn(LocalDate executedOn) { this.executedOn = executedOn; }

  public BigDecimal getAreaHa() { return areaHa; }
  public void setAreaHa(BigDecimal areaHa) { this.areaHa = areaHa; }

  public Long getMaterialLotId() { return materialLotId; }
  public void setMaterialLotId(Long materialLotId) { this.materialLotId = materialLotId; }

  public Integer getPlantsPlanted() { return plantsPlanted; }
  public void setPlantsPlanted(Integer plantsPlanted) { this.plantsPlanted = plantsPlanted; }

  public Integer getPlantsRejected() { return plantsRejected; }
  public void setPlantsRejected(Integer plantsRejected) { this.plantsRejected = plantsRejected; }

  public String getLocationDetails() { return locationDetails; }
  public void setLocationDetails(String locationDetails) { this.locationDetails = locationDetails; }

  public String getOperatorNotes() { return operatorNotes; }
  public void setOperatorNotes(String operatorNotes) { this.operatorNotes = operatorNotes; }

  public Long getCreatedBy() { return createdBy; }
  public void setCreatedBy(Long createdBy) { this.createdBy = createdBy; }

  public Instant getCreatedAt() { return createdAt; }
  public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

  public UUID getRequestId() { return requestId; }
  public void setRequestId(UUID requestId) { this.requestId = requestId; }
}
