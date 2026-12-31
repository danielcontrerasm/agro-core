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
@Table(name = "fertilizer_product")
@DynamicInsert
public class FertilizerProduct {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "farm_id", nullable = false)
  private Long farmId;

  @Column(name = "code", nullable = false, length = 80)
  private String code;

  @Column(name = "name", nullable = false, length = 200)
  private String name;

  @Column(name = "composition", nullable = false, length = 1000)
  private String composition;

  @Column(name = "default_dose_unit", nullable = false, length = 20)
  private String defaultDoseUnit;

  @Column(name = "notes", length = 4000)
  private String notes;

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

  public String getCode() { return code; }
  public void setCode(String code) { this.code = code; }

  public String getName() { return name; }
  public void setName(String name) { this.name = name; }

  public String getComposition() { return composition; }
  public void setComposition(String composition) { this.composition = composition; }

  public String getDefaultDoseUnit() { return defaultDoseUnit; }
  public void setDefaultDoseUnit(String defaultDoseUnit) { this.defaultDoseUnit = defaultDoseUnit; }

  public String getNotes() { return notes; }
  public void setNotes(String notes) { this.notes = notes; }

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
