package com.yourco.agro.farm.repo;

import com.yourco.agro.farm.entity.RowLine;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface RowRepository extends JpaRepository<RowLine, Long> {
  List<RowLine> findByBlock_Id(Long blockId);
  List<RowLine> findByBlock_Field_Farm_IdInOrderByIdAsc(Collection<Long> farmIds);
}
