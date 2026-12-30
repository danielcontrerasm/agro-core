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
@Table(name = "planting_calendar")
@DynamicInsert
public class PlantingCalendar {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "farm_id", nullable = false)
  private Long farmId;

  @Column(name = "region", nullable = false, length = 200)
  private String region;

  @Column(name = "crop_catalog_id", nullable = false)
  private Long cropCatalogId;

  @Column(name = "variety_id")
  private Long varietyId;

  @Column(name = "season_name", nullable = false, length = 150)
  private String seasonName;

  @Column(name = "window_from_month")
  private Short windowFromMonth;

  @Column(name = "window_from_day")
  private Short windowFromDay;

  @Column(name = "window_to_month")
  private Short windowToMonth;

  @Column(name = "window_to_day")
  private Short windowToDay;

  @Column(name = "perennial", nullable = false)
  private Boolean perennial = false;

  @Column(name = "preparation_lead_days", nullable = false)
  private Integer preparationLeadDays = 0;

  @Column(name = "notes", length = 4000)
  private String notes;

  @Column(name = "active", nullable = false)
  private Boolean active = true;

  @Column(name = "created_by", nullable = false)
  private Long createdBy;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt = Instant.now();

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt = Instant.now();

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getFarmId() { return farmId; }
  public void setFarmId(Long farmId) { this.farmId = farmId; }

  public String getRegion() { return region; }
  public void setRegion(String region) { this.region = region; }

  public Long getCropCatalogId() { return cropCatalogId; }
  public void setCropCatalogId(Long cropCatalogId) { this.cropCatalogId = cropCatalogId; }

  public Long getVarietyId() { return varietyId; }
  public void setVarietyId(Long varietyId) { this.varietyId = varietyId; }

  public String getSeasonName() { return seasonName; }
  public void setSeasonName(String seasonName) { this.seasonName = seasonName; }

  public Short getWindowFromMonth() { return windowFromMonth; }
  public void setWindowFromMonth(Short windowFromMonth) { this.windowFromMonth = windowFromMonth; }

  public Short getWindowFromDay() { return windowFromDay; }
  public void setWindowFromDay(Short windowFromDay) { this.windowFromDay = windowFromDay; }

  public Short getWindowToMonth() { return windowToMonth; }
  public void setWindowToMonth(Short windowToMonth) { this.windowToMonth = windowToMonth; }

  public Short getWindowToDay() { return windowToDay; }
  public void setWindowToDay(Short windowToDay) { this.windowToDay = windowToDay; }

  public Boolean getPerennial() { return perennial; }
  public void setPerennial(Boolean perennial) { this.perennial = perennial; }

  public Integer getPreparationLeadDays() { return preparationLeadDays; }
  public void setPreparationLeadDays(Integer preparationLeadDays) { this.preparationLeadDays = preparationLeadDays; }

  public String getNotes() { return notes; }
  public void setNotes(String notes) { this.notes = notes; }

  public Boolean getActive() { return active; }
  public void setActive(Boolean active) { this.active = active; }

  public Long getCreatedBy() { return createdBy; }
  public void setCreatedBy(Long createdBy) { this.createdBy = createdBy; }

  public Instant getCreatedAt() { return createdAt; }
  public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

  public Instant getUpdatedAt() { return updatedAt; }
  public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
