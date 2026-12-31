package com.yourco.agro.fertilization;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.DynamicInsert;

@Entity
@Table(name = "nutrient_reference_profile")
@DynamicInsert
public class NutrientReferenceProfile {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "farm_id", nullable = false)
  private Long farmId;

  @Column(name = "name", nullable = false, length = 150)
  private String name;

  @Column(name = "crop", nullable = false, length = 100)
  private String crop;

  @Column(name = "variety", length = 100)
  private String variety;

  @Column(name = "sample_type", nullable = false, length = 20)
  private String sampleType;

  @Column(name = "version", nullable = false, length = 50)
  private String version;

  @Column(name = "source", nullable = false, length = 1000)
  private String source;

  @Column(name = "active", nullable = false)
  private Boolean active = true;

  @Column(name = "created_by", nullable = false)
  private Long createdBy;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt = Instant.now();

  @Column(name = "revision", nullable = false)
  private Long revision = 0L;

  @Column(name = "updated_by")
  private Long updatedBy;

  @Column(name = "updated_at")
  private Instant updatedAt;

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getFarmId() { return farmId; }
  public void setFarmId(Long farmId) { this.farmId = farmId; }

  public String getName() { return name; }
  public void setName(String name) { this.name = name; }

  public String getCrop() { return crop; }
  public void setCrop(String crop) { this.crop = crop; }

  public String getVariety() { return variety; }
  public void setVariety(String variety) { this.variety = variety; }

  public String getSampleType() { return sampleType; }
  public void setSampleType(String sampleType) { this.sampleType = sampleType; }

  public String getVersion() { return version; }
  public void setVersion(String version) { this.version = version; }

  public String getSource() { return source; }
  public void setSource(String source) { this.source = source; }

  public Boolean getActive() { return active; }
  public void setActive(Boolean active) { this.active = active; }

  public Long getCreatedBy() { return createdBy; }
  public void setCreatedBy(Long createdBy) { this.createdBy = createdBy; }

  public Instant getCreatedAt() { return createdAt; }
  public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

  public Long getRevision() { return revision; }
  public void setRevision(Long revision) { this.revision = revision; }

  public Long getUpdatedBy() { return updatedBy; }
  public void setUpdatedBy(Long updatedBy) { this.updatedBy = updatedBy; }

  public Instant getUpdatedAt() { return updatedAt; }
  public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
