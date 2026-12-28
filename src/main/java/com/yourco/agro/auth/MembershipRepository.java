package com.yourco.agro.auth;

import com.yourco.agro.persistence.JpaSql;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class MembershipRepository {
  private final JpaSql queries;

  public MembershipRepository(JpaSql queries) {
    this.queries = queries;
  }

  public List<AuthDtos.Member> findMembers(Long farmId) {
    return queries.select("""
      SELECT u.id, u.name, u.email, m.role FROM farm_membership m
      JOIN app_user u ON u.id = m.user_id WHERE m.farm_id = ? ORDER BY u.name, u.id
      """, result -> new AuthDtos.Member(result.longValue("id"), result.text("name"),
        result.text("email"), AuthDtos.Role.valueOf(result.text("role"))), farmId);
  }

  public void assignRole(Long farmId, Long userId, AuthDtos.Role role) {
    queries.execute("""
      INSERT INTO farm_membership (farm_id, user_id, role) VALUES (?, ?, ?)
      ON CONFLICT (farm_id, user_id) DO UPDATE SET role = EXCLUDED.role
      """, farmId, userId, role.name());
  }
}
