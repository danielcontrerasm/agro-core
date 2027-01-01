package com.yourco.agro.farm.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.locationtech.jts.geom.Geometry;

import java.time.Instant;

/** Who changed the outline of a field, block or row, why, and the outline it had before. */
@Entity
@Table(name = "location_geometry_change")
public class LocationGeometryChange {
  public enum LocationType { FIELD, BLOCK, ROW }

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "farm_id", nullable = false)
  private Long farmId;

  @Enumerated(EnumType.STRING)
  @Column(name = "location_type", nullable = false, length = 10)
  private LocationType locationType;

  @Column(name = "location_id", nullable = false)
  private Long locationId;

  @Column(name = "location_name", nullable = false)
  private String locationName;

  @Column(name = "previous_geom", columnDefinition = "geometry(Geometry,4326)", nullable = false)
  private Geometry previousGeom;

  @Column(name = "geom", columnDefinition = "geometry(Geometry,4326)", nullable = false)
  private Geometry geom;

  @Column(name = "reason", nullable = false, length = 2000)
  private String reason;

  @Column(name = "changed_by_user_id", nullable = false)
  private Long changedByUserId;

  @Column(name = "changed_at", nullable = false)
  private Instant changedAt = Instant.now();

  protected LocationGeometryChange() {}

  public LocationGeometryChange(Long farmId, LocationType locationType, Long locationId, String locationName,
                                Geometry previousGeom, Geometry geom, String reason, Long changedByUserId) {
    this.farmId = farmId;
    this.locationType = locationType;
    this.locationId = locationId;
    this.locationName = locationName;
    this.previousGeom = previousGeom;
    this.geom = geom;
    this.reason = reason;
    this.changedByUserId = changedByUserId;
  }
}
