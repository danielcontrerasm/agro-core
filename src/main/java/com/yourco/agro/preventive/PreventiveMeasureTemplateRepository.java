package com.yourco.agro.preventive;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

interface PreventiveMeasureTemplateRepository extends JpaRepository<PreventiveMeasureTemplate, Long> {
  @Query("""
    select new com.yourco.agro.preventive.PreventiveMeasureTemplateRepository$TemplateView(
      t.id, t.farmId, t.code, t.name, t.category, t.instructions, t.active,
      t.createdByUserId, u.name, t.createdAt)
    from PreventiveMeasureTemplate t
    join AppUser u on u.id = t.createdByUserId
    where t.farmId = :farmId
    order by t.active desc, lower(t.name), t.id
    """)
  List<TemplateView> findFarmTemplates(@Param("farmId") Long farmId);

  @Query("select count(*) from PreventiveMeasureTemplate t where t.farmId = :farmId and lower(t.code) = :code")
  long countFarmCode(@Param("farmId") Long farmId, @Param("code") String code);

  @Modifying(flushAutomatically = true)
  @Query("update PreventiveMeasureTemplate t set t.active = false, t.updatedAt = instant where t.id = :templateId")
  int deactivate(@Param("templateId") Long templateId);

  record TemplateView(Long id, Long farmId, String code, String name, String category, String instructions,
                      Boolean active, Long createdByUserId, String creatorName, Instant createdAt) {}
}
