package com.yourco.agro.planting;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

interface PlantingCalendarRepository extends JpaRepository<PlantingCalendar, Long> {
  String CALENDAR_VIEW = """
    select new com.yourco.agro.planting.PlantingCalendarRepository$CalendarView(
      p.id, p.farmId, p.region, p.cropCatalogId, p.varietyId, c.name, v.name, p.seasonName,
      p.windowFromMonth, p.windowFromDay, p.windowToMonth, p.windowToDay,
      p.perennial, p.preparationLeadDays, p.notes, p.active)
    from PlantingCalendar p
    join CropCatalog c on c.id = p.cropCatalogId
    left join CropVariety v on v.id = p.varietyId
    """;
  String RULE_SCOPE = " where p.farmId = :farmId and lower(p.region) = lower(:region) and p.cropCatalogId = :cropId";

  @Query(CALENDAR_VIEW + " where p.id = :calendarId")
  Optional<CalendarView> findRule(@Param("calendarId") Long calendarId);

  @Query(CALENDAR_VIEW + " where p.farmId = :farmId order by lower(p.region), p.seasonName, p.id")
  List<CalendarView> findFarmRules(@Param("farmId") Long farmId);

  @Query(CALENDAR_VIEW + RULE_SCOPE + " and p.varietyId is null order by p.id")
  List<CalendarView> findCropRules(@Param("farmId") Long farmId, @Param("region") String region,
                                   @Param("cropId") Long cropId);

  // Variety rules come before the general rules of the crop.
  @Query(CALENDAR_VIEW + RULE_SCOPE + """
     and (p.varietyId = :varietyId or p.varietyId is null)
    order by case when p.varietyId = :varietyId then 0 else 1 end, p.id
    """)
  List<CalendarView> findVarietyRules(@Param("farmId") Long farmId, @Param("region") String region,
                                      @Param("cropId") Long cropId, @Param("varietyId") Long varietyId);

  @Query("select p.farmId from PlantingCalendar p where p.id = :calendarId")
  Optional<Long> findFarmId(@Param("calendarId") Long calendarId);

  @Query("""
    select count(p) from PlantingCalendar p
    where p.farmId = :farmId and lower(p.region) = lower(:region) and p.cropCatalogId = :cropId
      and lower(p.seasonName) = lower(:seasonName) and p.varietyId is null
      and (:ignoredId is null or p.id <> :ignoredId)
    """)
  long countCropRules(@Param("farmId") Long farmId, @Param("region") String region, @Param("cropId") Long cropId,
                      @Param("seasonName") String seasonName, @Param("ignoredId") Long ignoredId);

  @Query("""
    select count(p) from PlantingCalendar p
    where p.farmId = :farmId and lower(p.region) = lower(:region) and p.cropCatalogId = :cropId
      and lower(p.seasonName) = lower(:seasonName) and p.varietyId = :varietyId
      and (:ignoredId is null or p.id <> :ignoredId)
    """)
  long countVarietyRules(@Param("farmId") Long farmId, @Param("region") String region, @Param("cropId") Long cropId,
                         @Param("seasonName") String seasonName, @Param("varietyId") Long varietyId,
                         @Param("ignoredId") Long ignoredId);

  // Leaves the active flag alone so a concurrent deactivation is not undone.
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update PlantingCalendar p set p.region = :region, p.cropCatalogId = :cropId, p.varietyId = :varietyId,
      p.seasonName = :seasonName, p.windowFromMonth = :windowFromMonth, p.windowFromDay = :windowFromDay,
      p.windowToMonth = :windowToMonth, p.windowToDay = :windowToDay, p.perennial = :perennial,
      p.preparationLeadDays = :preparationLeadDays, p.notes = :notes, p.updatedAt = instant
    where p.id = :calendarId
    """)
  int updateRule(@Param("calendarId") Long calendarId, @Param("region") String region, @Param("cropId") Long cropId,
                 @Param("varietyId") Long varietyId, @Param("seasonName") String seasonName,
                 @Param("windowFromMonth") Short windowFromMonth, @Param("windowFromDay") Short windowFromDay,
                 @Param("windowToMonth") Short windowToMonth, @Param("windowToDay") Short windowToDay,
                 @Param("perennial") Boolean perennial, @Param("preparationLeadDays") Integer preparationLeadDays,
                 @Param("notes") String notes);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("update PlantingCalendar p set p.active = false, p.updatedAt = instant where p.id = :calendarId")
  int deactivate(@Param("calendarId") Long calendarId);

  record CalendarView(Long id, Long farmId, String region, Long cropId, Long varietyId, String crop, String variety,
                      String seasonName, Short windowFromMonth, Short windowFromDay, Short windowToMonth,
                      Short windowToDay, Boolean perennial, Integer preparationLeadDays, String notes,
                      Boolean active) {}
}
