package com.yourco.agro.farm.repo;

import com.yourco.agro.farm.entity.Field;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface FieldRepository extends JpaRepository<Field, Long> {
  List<Field> findByFarm_Id(Long farmId);
  List<Field> findByFarm_IdInOrderByIdAsc(Collection<Long> farmIds);

  // Creating and reshaping blocks takes this lock, so two requests cannot claim the same area or code.
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select f from Field f where f.id = :fieldId")
  Optional<Field> lockById(@Param("fieldId") Long fieldId);

  // Records can point at the field itself, without a block.
  @Query("""
    select count(f) > 0 from Field f where f.id = :fieldId
      and (exists (select 1 from CropMonitoringRecord m where m.field.id = f.id)
        or exists (select 1 from FarmTask t where t.fieldId = f.id)
        or exists (select 1 from FarmFinancialEntry x where x.fieldId = f.id))
    """)
  boolean hasOwnHistory(@Param("fieldId") Long fieldId);
}
