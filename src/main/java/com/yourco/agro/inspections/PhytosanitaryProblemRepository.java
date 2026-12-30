package com.yourco.agro.inspections;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface PhytosanitaryProblemRepository extends JpaRepository<PhytosanitaryProblem, String> {
  List<PhytosanitaryProblem> findAllByOrderByActiveDescNameAscCodeAsc();

  List<PhytosanitaryProblem> findByActiveTrueOrderByNameAscCodeAsc();

  boolean existsByCodeAndActiveTrue(String code);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("update PhytosanitaryProblem p set p.name = :name, p.category = :category, p.active = :active where p.code = :code")
  int update(@Param("code") String code, @Param("name") String name, @Param("category") String category,
             @Param("active") Boolean active);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("update PhytosanitaryProblem p set p.active = false where p.code = :code")
  int deactivate(@Param("code") String code);
}
