package com.yourco.agro.catalog;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** Who renamed, activated or deactivated a crop or one of its varieties. */
@Entity
@Table(name = "crop_catalog_change")
public class CropCatalogChange {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "crop_id", nullable = false)
  private Long cropId;

  @Column(name = "variety_id")
  private Long varietyId;

  @Column(name = "previous_name", nullable = false, length = 150)
  private String previousName;

  @Column(name = "name", nullable = false, length = 150)
  private String name;

  @Column(name = "previous_active", nullable = false)
  private Boolean previousActive;

  @Column(name = "active", nullable = false)
  private Boolean active;

  @Column(name = "changed_by_user_id", nullable = false)
  private Long changedByUserId;

  @Column(name = "changed_at", nullable = false)
  private Instant changedAt = Instant.now();

  protected CropCatalogChange() {}

  CropCatalogChange(Long cropId, Long varietyId, String previousName, String name, Boolean previousActive, Boolean active,
                    Long changedByUserId) {
    this.cropId = cropId;
    this.varietyId = varietyId;
    this.previousName = previousName;
    this.name = name;
    this.previousActive = previousActive;
    this.active = active;
    this.changedByUserId = changedByUserId;
  }
}
