package com.yourco.agro.planting;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.DynamicInsert;

@Entity
@Table(name = "crop_cycle_site_assessment")
@DynamicInsert
public class CropCycleSiteAssessment {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "cycle_id", nullable = false)
  private Long cycleId;

  @Column(name = "previous_use", nullable = false, length = 2000)
  private String previousUse;

  @Column(name = "neighboring_uses", length = 2000)
  private String neighboringUses;

  @Column(name = "soil_analysis_id")
  private Long soilAnalysisId;

  @Column(name = "slope", length = 100)
  private String slope;

  @Column(name = "drainage", nullable = false, length = 2000)
  private String drainage;

  @Column(name = "flooding_risk", nullable = false, length = 100)
  private String floodingRisk;

  @Column(name = "wind_risk", length = 100)
  private String windRisk;

  @Column(name = "contamination_risk", length = 2000)
  private String contaminationRisk;

  @Column(name = "phytosanitary_risk", length = 2000)
  private String phytosanitaryRisk;

  @Column(name = "environmental_restrictions", length = 2000)
  private String environmentalRestrictions;

  @Column(name = "evidence_notes", length = 4000)
  private String evidenceNotes;

  @Column(name = "status", nullable = false, length = 20)
  private String status = "DRAFT";

  @Column(name = "version", nullable = false)
  private Long version = 0L;

  @Column(name = "created_by", nullable = false)
  private Long createdBy;

  @Column(name = "approved_by")
  private Long approvedBy;

  @Column(name = "approved_at")
  private Instant approvedAt;

  @Column(name = "decision_reason", length = 4000)
  private String decisionReason;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt = Instant.now();

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getCycleId() { return cycleId; }
  public void setCycleId(Long cycleId) { this.cycleId = cycleId; }

  public String getPreviousUse() { return previousUse; }
  public void setPreviousUse(String previousUse) { this.previousUse = previousUse; }

  public String getNeighboringUses() { return neighboringUses; }
  public void setNeighboringUses(String neighboringUses) { this.neighboringUses = neighboringUses; }

  public Long getSoilAnalysisId() { return soilAnalysisId; }
  public void setSoilAnalysisId(Long soilAnalysisId) { this.soilAnalysisId = soilAnalysisId; }

  public String getSlope() { return slope; }
  public void setSlope(String slope) { this.slope = slope; }

  public String getDrainage() { return drainage; }
  public void setDrainage(String drainage) { this.drainage = drainage; }

  public String getFloodingRisk() { return floodingRisk; }
  public void setFloodingRisk(String floodingRisk) { this.floodingRisk = floodingRisk; }

  public String getWindRisk() { return windRisk; }
  public void setWindRisk(String windRisk) { this.windRisk = windRisk; }

  public String getContaminationRisk() { return contaminationRisk; }
  public void setContaminationRisk(String contaminationRisk) { this.contaminationRisk = contaminationRisk; }

  public String getPhytosanitaryRisk() { return phytosanitaryRisk; }
  public void setPhytosanitaryRisk(String phytosanitaryRisk) { this.phytosanitaryRisk = phytosanitaryRisk; }

  public String getEnvironmentalRestrictions() { return environmentalRestrictions; }
  public void setEnvironmentalRestrictions(String environmentalRestrictions) { this.environmentalRestrictions = environmentalRestrictions; }

  public String getEvidenceNotes() { return evidenceNotes; }
  public void setEvidenceNotes(String evidenceNotes) { this.evidenceNotes = evidenceNotes; }

  public String getStatus() { return status; }
  public void setStatus(String status) { this.status = status; }

  public Long getVersion() { return version; }
  public void setVersion(Long version) { this.version = version; }

  public Long getCreatedBy() { return createdBy; }
  public void setCreatedBy(Long createdBy) { this.createdBy = createdBy; }

  public Long getApprovedBy() { return approvedBy; }
  public void setApprovedBy(Long approvedBy) { this.approvedBy = approvedBy; }

  public Instant getApprovedAt() { return approvedAt; }
  public void setApprovedAt(Instant approvedAt) { this.approvedAt = approvedAt; }

  public String getDecisionReason() { return decisionReason; }
  public void setDecisionReason(String decisionReason) { this.decisionReason = decisionReason; }

  public Instant getCreatedAt() { return createdAt; }
  public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
