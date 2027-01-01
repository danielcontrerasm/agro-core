package com.yourco.agro.auth;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface FarmMembershipRepository extends JpaRepository<FarmMembership, FarmMembership.Key> {
  // Only an active membership gives access. Everything that decides a permission reads it through this condition.
  // Scalar reads bypass the persistence context, so a role changed by another transaction is visible.
  @Query("select m.role from FarmMembership m where m.farmId = :farmId and m.userId = :userId and m.status = 'ACTIVE'")
  Optional<String> findRole(@Param("farmId") Long farmId, @Param("userId") Long userId);

  // Holds the membership until commit so the member cannot be removed or changed meanwhile.
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select m.userId from FarmMembership m where m.farmId = :farmId and m.userId = :userId and m.status = 'ACTIVE'")
  Optional<Long> lockMember(@Param("farmId") Long farmId, @Param("userId") Long userId);

  @Query("select m.farmId from FarmMembership m where m.userId = :userId and m.status = 'ACTIVE'")
  List<Long> findFarmIds(@Param("userId") Long userId);

  @Query("""
    select new com.yourco.agro.auth.FarmMembershipRepository$MemberRow(u.id, u.name, u.email, m.role, m.status)
    from FarmMembership m join AppUser u on u.id = m.userId
    where m.farmId = :farmId and m.status in :statuses order by u.name, u.id
    """)
  List<MemberRow> findMembers(@Param("farmId") Long farmId, @Param("statuses") Collection<String> statuses);

  @Query("""
    select new com.yourco.agro.auth.FarmMembershipRepository$MemberRow(u.id, u.name, u.email, m.role, m.status)
    from FarmMembership m join AppUser u on u.id = m.userId
    where m.farmId = :farmId and m.userId = :userId
    """)
  Optional<MemberRow> findMember(@Param("farmId") Long farmId, @Param("userId") Long userId);

  @Query("""
    select new com.yourco.agro.auth.FarmMembershipRepository$FarmRoleRow(m.farmId, f.name, m.role)
    from FarmMembership m join Farm f on f.id = m.farmId
    where m.userId = :userId and m.status = 'ACTIVE' order by f.name, f.id
    """)
  List<FarmRoleRow> findFarmRoles(@Param("userId") Long userId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    insert into FarmMembership (farmId, userId, role) values (:farmId, :userId, :role)
    on conflict (farmId, userId) do update set role = excluded.role
    """)
  int upsertRole(@Param("farmId") Long farmId, @Param("userId") Long userId, @Param("role") String role);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("update FarmMembership m set m.status = :status where m.farmId = :farmId and m.userId = :userId")
  int updateStatus(@Param("farmId") Long farmId, @Param("userId") Long userId, @Param("status") String status);

  record MemberRow(Long id, String name, String email, String role, String status) {
  }

  record FarmRoleRow(Long farmId, String farmName, String role) {
  }
}
