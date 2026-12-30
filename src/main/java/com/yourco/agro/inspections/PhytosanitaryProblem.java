package com.yourco.agro.inspections;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.DynamicInsert;

@Entity
@Table(name = "phytosanitary_problem")
@DynamicInsert
public class PhytosanitaryProblem {
  @Id
  @Column(name = "code", nullable = false, length = 40)
  private String code;

  @Column(name = "name", nullable = false, length = 120)
  private String name;

  @Column(name = "category", nullable = false, length = 20)
  private String category;

  @Column(name = "active", nullable = false)
  private Boolean active = true;

  public String getCode() { return code; }
  public void setCode(String code) { this.code = code; }

  public String getName() { return name; }
  public void setName(String name) { this.name = name; }

  public String getCategory() { return category; }
  public void setCategory(String category) { this.category = category; }

  public Boolean getActive() { return active; }
  public void setActive(Boolean active) { this.active = active; }
}
