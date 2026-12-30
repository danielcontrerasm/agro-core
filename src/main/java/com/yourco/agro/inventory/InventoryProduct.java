package com.yourco.agro.inventory;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import org.hibernate.annotations.DynamicInsert;

@Entity
@Table(name = "inventory_product")
@DynamicInsert
public class InventoryProduct {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "farm_id", nullable = false)
  private Long farmId;

  @Column(name = "code", nullable = false, length = 60)
  private String code;

  @Column(name = "name", nullable = false, length = 250)
  private String name;

  @Column(name = "category", nullable = false, length = 80)
  private String category;

  @Column(name = "unit", nullable = false, length = 30)
  private String unit;

  @Column(name = "minimum", nullable = false, precision = 19, scale = 6)
  private BigDecimal minimum;

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getFarmId() { return farmId; }
  public void setFarmId(Long farmId) { this.farmId = farmId; }

  public String getCode() { return code; }
  public void setCode(String code) { this.code = code; }

  public String getName() { return name; }
  public void setName(String name) { this.name = name; }

  public String getCategory() { return category; }
  public void setCategory(String category) { this.category = category; }

  public String getUnit() { return unit; }
  public void setUnit(String unit) { this.unit = unit; }

  public BigDecimal getMinimum() { return minimum; }
  public void setMinimum(BigDecimal minimum) { this.minimum = minimum; }
}
