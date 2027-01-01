package com.yourco.agro.monitoring;

import com.yourco.agro.auth.FarmAccess;
import com.yourco.agro.catalog.CropCatalogChangeRepository;
import com.yourco.agro.config.SecurityConfig;
import com.yourco.agro.farm.FarmBusinessDate;
import com.yourco.agro.monitoring.CropMonitoringRecordRepository.DailyHarvest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(HarvestForecastController.class)
@Import({SecurityConfig.class, HarvestForecastService.class})
class HarvestForecastApiTest {
  private static final String PATH = "/api/v1/analytics/harvest-forecasts";

  @Autowired MockMvc mvc;
  @MockBean FarmAccess access;
  @MockBean CropMonitoringRecordRepository records;
  @MockBean HarvestForecastRepository forecasts;
  @MockBean CropCatalogChangeRepository cropChanges;

  @Test
  @WithMockUser
  void forecastGroupsMondayAndSundayInTheSameCompletedWeek() throws Exception {
    var monday = LocalDate.of(2026, 1, 5);
    var history = new ArrayList<DailyHarvest>();
    for (int week = 1; week <= 20; week++) {
      var start = monday.minusWeeks(week);
      history.add(new Day(start, 100.0));
      history.add(new Day(start.plusDays(6), 20.0));
    }
    when(records.findDailyHarvest(1L, List.of("banano", "banana"), "kg", monday.minusWeeks(104),
      monday.minusDays(1))).thenReturn(history);
    try (var calendar = mockStatic(FarmBusinessDate.class)) {
      calendar.when(FarmBusinessDate::today).thenReturn(monday.plusDays(6));
      mvc.perform(get(PATH).param("farmId", "1").param("crop", " banana ").param("yieldUnit", "KG"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.farmId").value(1))
        .andExpect(jsonPath("$.crop").value("Banano"))
        .andExpect(jsonPath("$.yieldUnit").value("kg"))
        .andExpect(jsonPath("$.historyThrough").value("2026-01-04"))
        .andExpect(jsonPath("$.consecutiveWeeks").value(20))
        .andExpect(jsonPath("$.requiredWeeks").value(4))
        .andExpect(jsonPath("$.weeks.length()").value(7))
        .andExpect(jsonPath("$.weeks[0].weekStart").value("2026-01-05"))
        .andExpect(jsonPath("$.weeks[0].weekEnd").value("2026-01-11"))
        .andExpect(jsonPath("$.weeks[0].method").value("MOVING_AVERAGE"))
        .andExpect(jsonPath("$.weeks[0].mae").value(0.0))
        .andExpect(jsonPath("$.weeks[0].validationWeeks").value(8))
        .andExpect(jsonPath("$.weeks[0].quantity").value(120.0));
    }
    verifyNoInteractions(forecasts);
  }

  @Test
  @WithMockUser
  void forecastCountsExplicitZeroAndStopsAtMissingPlantainWeek() throws Exception {
    var monday = LocalDate.of(2026, 1, 5);
    when(records.findDailyHarvest(1L, List.of("plátano", "platano", "plantain"), "cajas", monday.minusWeeks(104),
      monday.minusDays(1))).thenReturn(List.of(
        new Day(monday.minusWeeks(3), 100.0), new Day(monday.minusWeeks(1), 0.0)));
    try (var calendar = mockStatic(FarmBusinessDate.class)) {
      calendar.when(FarmBusinessDate::today).thenReturn(monday);
      mvc.perform(get(PATH).param("farmId", "1").param("crop", "PLATANO").param("yieldUnit", "cajas"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.crop").value("Plátano"))
        .andExpect(jsonPath("$.consecutiveWeeks").value(1))
        .andExpect(jsonPath("$.weeks").isEmpty());
    }
  }

  @Test
  void forecastRequiresAuthentication() throws Exception {
    mvc.perform(get(PATH).param("farmId", "1").param("crop", "Banano").param("yieldUnit", "kg"))
      .andExpect(status().isUnauthorized());
    verifyNoInteractions(records);
  }

  @Test
  @WithMockUser
  void forecastRejectsForeignFarmBeforeReadingHarvests() throws Exception {
    doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN)).when(access).require(2L, false);
    mvc.perform(get(PATH).param("farmId", "2").param("crop", "Banano").param("yieldUnit", "kg"))
      .andExpect(status().isForbidden());
    verifyNoInteractions(records);
  }

  @Test
  @WithMockUser
  void forecastRejectsMissingOrUnsupportedFilters() throws Exception {
    mvc.perform(get(PATH).param("farmId", "1").param("crop", "Banano"))
      .andExpect(status().isBadRequest());
    mvc.perform(get(PATH).param("farmId", "0").param("crop", "Banano").param("yieldUnit", "kg"))
      .andExpect(status().isBadRequest());
    mvc.perform(get(PATH).param("farmId", "1").param("crop", "Piña").param("yieldUnit", "kg"))
      .andExpect(status().isBadRequest());
    mvc.perform(get(PATH).param("farmId", "1").param("crop", "Banano").param("yieldUnit", "t/ha"))
      .andExpect(status().isBadRequest());
    verifyNoInteractions(records);
  }

  private record Day(LocalDate harvestDate, Double quantity) implements DailyHarvest {
    public LocalDate getHarvestDate() {
      return harvestDate;
    }

    public Double getQuantity() {
      return quantity;
    }
  }
}
