package com.yourco.agro.auth;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.util.Objects;
import org.hibernate.annotations.DynamicInsert;

@Entity
@Table(name = "farm_membership")
@DynamicInsert
@IdClass(FarmMembership.Key.class)
public class FarmMembership {
  @Id
  @Column(name = "farm_id", nullable = false)
  private Long farmId;

  @Id
  @Column(name = "user_id", nullable = false)
  private Long userId;

  @Column(name = "role", nullable = false, length = 20)
  private String role;

  @Column(name = "status", nullable = false, length = 10)
  private String status = "ACTIVE";

  public Long getFarmId() { return farmId; }
  public void setFarmId(Long farmId) { this.farmId = farmId; }

  public Long getUserId() { return userId; }
  public void setUserId(Long userId) { this.userId = userId; }

  public String getRole() { return role; }
  public void setRole(String role) { this.role = role; }

  public String getStatus() { return status; }
  public void setStatus(String status) { this.status = status; }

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
