package com.yourco.agro.farm.repo;

import com.yourco.agro.farm.entity.Field;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface FieldRepository extends JpaRepository<Field, Long> {
  List<Field> findByFarm_Id(Long farmId);
  List<Field> findByFarm_IdInOrderByIdAsc(Collection<Long> farmIds);

  // Records can point at the field itself, without a block.
  @Query("""
    select count(f) > 0 from Field f where f.id = :fieldId
      and (exists (select 1 from CropMonitoringRecord m where m.field.id = f.id)
        or exists (select 1 from FarmTask t where t.fieldId = f.id)
        or exists (select 1 from FarmFinancialEntry x where x.fieldId = f.id))
    """)
  boolean hasOwnHistory(@Param("fieldId") Long fieldId);
}
