package com.yourco.agro.fertilization;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface NutrientReferenceRangeRepository extends JpaRepository<NutrientReferenceRange, Long> {
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("delete from NutrientReferenceRange r where r.profileId = :profileId")
  int deleteProfileRanges(@Param("profileId") long profileId);
}
