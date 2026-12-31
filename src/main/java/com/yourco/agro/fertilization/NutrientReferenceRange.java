package com.yourco.agro.fertilization;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import org.hibernate.annotations.DynamicInsert;

@Entity
@Table(name = "nutrient_reference_range")
@DynamicInsert
public class NutrientReferenceRange {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "profile_id", nullable = false)
  private Long profileId;

  @Column(name = "nutrient", nullable = false, length = 10)
  private String nutrient;

  @Column(name = "unit", nullable = false, length = 20)
  private String unit;

  @Column(name = "lower_bound", nullable = false, precision = 16, scale = 6)
  private BigDecimal lowerBound;

  @Column(name = "upper_bound", nullable = false, precision = 16, scale = 6)
  private BigDecimal upperBound;

  @Column(name = "method", length = 150)
  private String method;

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getProfileId() { return profileId; }
  public void setProfileId(Long profileId) { this.profileId = profileId; }

  public String getNutrient() { return nutrient; }
  public void setNutrient(String nutrient) { this.nutrient = nutrient; }

  public String getUnit() { return unit; }
  public void setUnit(String unit) { this.unit = unit; }

  public String getMethod() { return method; }
  public void setMethod(String method) { this.method = method; }

  public BigDecimal getLowerBound() { return lowerBound; }
  public void setLowerBound(BigDecimal lowerBound) { this.lowerBound = lowerBound; }

  public BigDecimal getUpperBound() { return upperBound; }
  public void setUpperBound(BigDecimal upperBound) { this.upperBound = upperBound; }
}
