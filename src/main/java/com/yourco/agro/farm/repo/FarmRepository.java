package com.yourco.agro.farm.repo;

import com.yourco.agro.farm.entity.Farm;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface FarmRepository extends JpaRepository<Farm, Long> {
  // Hibernate uses NO KEY UPDATE on PostgreSQL so task foreign key checks can proceed.
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select f.id from Farm f where f.id = :farmId")
  Optional<Long> lockIdForUpdate(@Param("farmId") Long farmId);
}
