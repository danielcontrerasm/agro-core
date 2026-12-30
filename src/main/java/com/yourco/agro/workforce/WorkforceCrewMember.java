package com.yourco.agro.workforce;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.util.Objects;
import org.hibernate.annotations.DynamicInsert;

@Entity
@Table(name = "workforce_crew_member")
@DynamicInsert
@IdClass(WorkforceCrewMember.Key.class)
public class WorkforceCrewMember {
  @Id
  @Column(name = "farm_id", nullable = false)
  private Long farmId;

  @Column(name = "crew_id", nullable = false)
  private Long crewId;

  @Id
  @Column(name = "user_id", nullable = false)
  private Long userId;

  public Long getFarmId() { return farmId; }
  public void setFarmId(Long farmId) { this.farmId = farmId; }

  public Long getCrewId() { return crewId; }
  public void setCrewId(Long crewId) { this.crewId = crewId; }

  public Long getUserId() { return userId; }
  public void setUserId(Long userId) { this.userId = userId; }

  public static class Key implements Serializable {
    private Long farmId;
    private Long userId;

    protected Key() {
    }

    public Key(Long farmId, Long userId) {
      this.farmId = farmId;
      this.userId = userId;
    }

    public Long getFarmId() { return farmId; }
    public Long getUserId() { return userId; }

    @Override
    public boolean equals(Object other) {
      return other instanceof Key key && Objects.equals(farmId, key.farmId) && Objects.equals(userId, key.userId);
    }

    @Override
    public int hashCode() {
      return Objects.hash(farmId, userId);
    }
  }
}
