package com.yourco.agro.auth;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/** Who changed the access of a person to a farm, when, and the role the person had before. */
@Entity
@Table(name = "farm_membership_change")
public class FarmMembershipChange {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "farm_id", nullable = false)
  private Long farmId;

  @Column(name = "user_id", nullable = false)
  private Long userId;

  @Column(name = "action", nullable = false, length = 10)
  private String action;

  @Column(name = "previous_role", length = 20)
  private String previousRole;

  @Column(name = "role", nullable = false, length = 20)
  private String role;

  @Column(name = "changed_by_user_id", nullable = false)
  private Long changedByUserId;

  @Column(name = "changed_at", nullable = false)
  private Instant changedAt = Instant.now();

  protected FarmMembershipChange() {
  }

  FarmMembershipChange(Long farmId, Long userId, String action, String previousRole, String role, Long changedByUserId) {
    this.farmId = farmId;
    this.userId = userId;
    this.action = action;
    this.previousRole = previousRole;
    this.role = role;
    this.changedByUserId = changedByUserId;
  }

  public Long getId() { return id; }

  public Long getFarmId() { return farmId; }

  public Long getUserId() { return userId; }

  public String getAction() { return action; }

  public String getPreviousRole() { return previousRole; }

  public String getRole() { return role; }

  public Long getChangedByUserId() { return changedByUserId; }

  public Instant getChangedAt() { return changedAt; }
}
