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
@Table(name = "irrigation_water_quality")
@DynamicInsert
public class IrrigationWaterQuality {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "source_id", nullable = false)
  private Long sourceId;

  @Column(name = "sampled_on", nullable = false)
  private LocalDate sampledOn;

  @Column(name = "ph", precision = 8, scale = 3)
  private BigDecimal ph;

  @Column(name = "conductivity_ds_m", precision = 12, scale = 4)
  private BigDecimal conductivityDsM;

  @Column(name = "salinity_ppm", precision = 12, scale = 3)
  private BigDecimal salinityPpm;

  @Column(name = "suspended_solids_mg_l", precision = 12, scale = 3)
  private BigDecimal suspendedSolidsMgL;

  @Column(name = "laboratory_reference", length = 300)
  private String laboratoryReference;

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

  public Long getSourceId() { return sourceId; }
  public void setSourceId(Long sourceId) { this.sourceId = sourceId; }

  public LocalDate getSampledOn() { return sampledOn; }
  public void setSampledOn(LocalDate sampledOn) { this.sampledOn = sampledOn; }

  public BigDecimal getPh() { return ph; }
  public void setPh(BigDecimal ph) { this.ph = ph; }

  public BigDecimal getConductivityDsM() { return conductivityDsM; }
  public void setConductivityDsM(BigDecimal conductivityDsM) { this.conductivityDsM = conductivityDsM; }

  public BigDecimal getSalinityPpm() { return salinityPpm; }
  public void setSalinityPpm(BigDecimal salinityPpm) { this.salinityPpm = salinityPpm; }

  public BigDecimal getSuspendedSolidsMgL() { return suspendedSolidsMgL; }
  public void setSuspendedSolidsMgL(BigDecimal suspendedSolidsMgL) { this.suspendedSolidsMgL = suspendedSolidsMgL; }

  public String getLaboratoryReference() { return laboratoryReference; }
  public void setLaboratoryReference(String laboratoryReference) { this.laboratoryReference = laboratoryReference; }

  public String getNotes() { return notes; }
  public void setNotes(String notes) { this.notes = notes; }

  public Long getCreatedBy() { return createdBy; }
  public void setCreatedBy(Long createdBy) { this.createdBy = createdBy; }

  public Instant getCreatedAt() { return createdAt; }
  public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

  public Long getVersion() { return version; }
  public void setVersion(Long version) { this.version = version; }
}
