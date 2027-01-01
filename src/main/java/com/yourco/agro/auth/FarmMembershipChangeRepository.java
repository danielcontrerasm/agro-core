package com.yourco.agro.auth;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface FarmMembershipChangeRepository extends JpaRepository<FarmMembershipChange, Long> {
  @Query("""
    select new com.yourco.agro.auth.FarmMembershipChangeRepository$ChangeRow(
      c.id, c.userId, u.name, c.action, c.previousRole, c.role, a.name, c.changedAt)
    from FarmMembershipChange c join AppUser u on u.id = c.userId join AppUser a on a.id = c.changedByUserId
    where c.farmId = :farmId and c.id < :beforeId order by c.id desc
    """)
  List<ChangeRow> findBefore(@Param("farmId") Long farmId, @Param("beforeId") Long beforeId, Limit limit);

  record ChangeRow(Long id, Long userId, String userName, String action, String previousRole, String role,
                   String changedByName, Instant changedAt) {
  }
}
