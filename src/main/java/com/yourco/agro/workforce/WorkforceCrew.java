package com.yourco.agro.workforce;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.DynamicInsert;

@Entity
@Table(name = "workforce_crew")
@DynamicInsert
public class WorkforceCrew {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "farm_id", nullable = false)
  private Long farmId;

  @Column(name = "name", nullable = false, length = 120)
  private String name;

  @Column(name = "name_key", nullable = false)
  private String nameKey;

  @Column(name = "version", nullable = false)
  private Integer version = 0;

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getFarmId() { return farmId; }
  public void setFarmId(Long farmId) { this.farmId = farmId; }

  public String getName() { return name; }
  public void setName(String name) { this.name = name; }

  public String getNameKey() { return nameKey; }
  public void setNameKey(String nameKey) { this.nameKey = nameKey; }

  public Integer getVersion() { return version; }
  public void setVersion(Integer version) { this.version = version; }
}
