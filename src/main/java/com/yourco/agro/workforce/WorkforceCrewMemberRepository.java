package com.yourco.agro.workforce;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

interface WorkforceCrewMemberRepository extends JpaRepository<WorkforceCrewMember, WorkforceCrewMember.Key> {
  String MEMBER_ROW = """
    select new com.yourco.agro.workforce.WorkforceCrewMemberRepository$MemberRow(m.crewId, m.userId)
    from WorkforceCrewMember m
    join FarmMembership f on f.farmId = m.farmId and f.userId = m.userId and f.status = 'ACTIVE'
    where m.farmId = :farmId
    """;

  @Query(MEMBER_ROW + " order by m.userId")
  List<MemberRow> findMembers(@Param("farmId") Long farmId);

  @Query(MEMBER_ROW + " and m.userId = :userId order by m.userId")
  List<MemberRow> findMemberships(@Param("farmId") Long farmId, @Param("userId") Long userId);

  @Query("select m.userId from WorkforceCrewMember m where m.farmId = :farmId and m.crewId <> :crewId")
  List<Long> findUserIdsInOtherCrews(@Param("farmId") Long farmId, @Param("crewId") Long crewId);

  @Query("select m.userId from FarmMembership m where m.farmId = :farmId and m.status = 'ACTIVE'")
  List<Long> findFarmMemberIds(@Param("farmId") Long farmId);

  // Members without active access are not shown, so an edit of the crew must not remove them.
  @Modifying(flushAutomatically = true)
  @Query("""
    delete from WorkforceCrewMember m where m.farmId = :farmId and m.crewId = :crewId
      and m.userId in (select f.userId from FarmMembership f where f.farmId = :farmId and f.status = 'ACTIVE')
    """)
  int deleteActiveCrewMembers(@Param("farmId") Long farmId, @Param("crewId") Long crewId);

  // Inserts immediately, so a member assigned meanwhile to another crew fails inside the use case.
  @Modifying(flushAutomatically = true)
  @Query("insert into WorkforceCrewMember (farmId, crewId, userId) values (:farmId, :crewId, :userId)")
  int insertCrewMember(@Param("farmId") Long farmId, @Param("crewId") Long crewId, @Param("userId") Long userId);

  record MemberRow(Long crewId, Long userId) {
  }
}
